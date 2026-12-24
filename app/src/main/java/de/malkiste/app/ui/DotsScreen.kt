package de.malkiste.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color.WHITE
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.malkiste.app.AppState
import de.malkiste.app.data.Picture
import de.malkiste.app.engine.Motif
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Sticker
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.min

/** Größe der Figur auf dem 1200 x 750 großen Rätselblatt. */
private const val BIG = 660f
private fun px(d: Sticker.Dot) = Motif.W / 2 + (d.x - 100) * BIG / 200
private fun py(d: Sticker.Dot) = Motif.H / 2 + (d.y - 100) * BIG / 200


/** Malt ein Rätsel in Blattkoordinaten mal [k]. [n] Punkte sind verbunden, [reveal] blendet die Auflösung ein. */
fun drawDots(c: Canvas, f: Sticker, dots: List<Sticker.Dot>, n: Int, reveal: Float, k: Float, numbers: Boolean) {
    val dotP = Paint(Paint.ANTI_ALIAS_FLAG); val linkP = Motif.linePaint().apply { strokeWidth = 6f }
    c.save(); c.scale(k, k)
    if (n > 1) {
        val p = Path(); p.moveTo(px(dots[0]), py(dots[0]))
        for (i in 1 until n) p.lineTo(px(dots[i]), py(dots[i]))
        if (n == dots.size) p.close()
        c.drawPath(p, linkP)
    }
    if (reveal > 0) { c.saveLayerAlpha(0f, 0f, Motif.W.toFloat(), Motif.H.toFloat(), (255 * reveal).toInt()); f.draw(c, Motif.W / 2f, Motif.H / 2f, BIG); c.restore() }
    if (reveal < 1f) {
        val dense = dots.size > 34; val off = if (dense) 21.8f else 25.7f
        val text = PaintDoc.textPaint(if (dense) 21f else 27f, Motif.INK)
        for ((i, d) in dots.withIndex()) {
            val a = ((if (i < n) .35f else 1f) * (1 - reveal) * 255).toInt()
            dotP.color = Motif.INK; dotP.alpha = a
            c.drawCircle(px(d), py(d), if (!numbers) 11f else if (dense) 5.5f else 7f, dotP)
            if (numbers) { text.alpha = a; PaintDoc.drawText(c, "${i + 1}", px(d) + d.nx * off, py(d) + d.ny * off, text) }
        }
    }
    c.restore()
}

class DotsState(val app: AppState, start: Picture, val figure: Sticker, val dots: List<Sticker.Dot>) {
    var picture by mutableStateOf(start)
        private set
    val n get() = picture.filled.size
    val done get() = n == dots.size
    var note by mutableStateOf<Note?>(null)
    var party by mutableStateOf(false)
    private var dirty = false
    val prefs = app.prefs

    fun connect() {
        if (done) return
        picture = picture.copy(filled = picture.filled + n, modified = System.currentTimeMillis())
        dirty = true; note = null
        if (done) party = true
    }

    fun back() { if (n > 0) { picture = picture.copy(filled = picture.filled - (n - 1)); dirty = true } }
    fun reset() { picture = picture.copy(filled = emptySet()); dirty = true }

    fun render(w: Int): Bitmap = Bitmap.createBitmap(w, w * Motif.H / Motif.W, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(WHITE); drawDots(c, figure, dots, n, if (done) 1f else 0f, w / Motif.W.toFloat(), true) }

    fun save() {
        if (!dirty) return
        dirty = false
        val b = render(640); val p = app.store.find(picture.id)
        app.store.saveNumbers(picture.copy(name = p?.name ?: picture.name, album = p?.album ?: picture.album)) { b }
    }
}

/** Zeigt die Punkte und nimmt Ziehen oder Antippen entgegen. */
class DotsView(ctx: Context) : View(ctx) {
    var state: DotsState? = null
    var n = -1
        set(v) { if (v == field) return; if (field >= 0 && v == state?.dots?.size) solvedAt = SystemClock.uptimeMillis(); field = v; invalidate() }
    private var solvedAt = 0L
    private var hintAt = 0L
    private var s = 1f
    private var tx = 0f
    private var ty = 0f
    private var x0 = 0f
    private var y0 = 0f
    private var pen = false
    private var ignore = false
    private var linked = false
    private val page = Path()
    private val linkP = Motif.linePaint().apply { strokeWidth = 6f }
    private val hintP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF00858A.toInt(); strokeWidth = 5f }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        s = min(w / Motif.W.toFloat(), h / Motif.H.toFloat()); tx = (w - Motif.W * s) / 2; ty = (h - Motif.H * s) / 2
        systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, w, h))
    }

    fun showHint() { hintAt = SystemClock.uptimeMillis(); invalidate() }

    override fun onDraw(c: Canvas) {
        val st = state ?: return; val now = SystemClock.uptimeMillis()
        val r = 24 * resources.displayMetrics.density
        c.save(); page.rewind(); page.addRoundRect(tx, ty, tx + Motif.W * s, ty + Motif.H * s, r, r, Path.Direction.CW); c.clipPath(page); c.drawColor(WHITE)
        c.translate(tx, ty)
        val t = if (st.done) ((now - solvedAt) / 900f).coerceIn(0f, 1f) else 0f
        if (st.done && t < 1f) postInvalidateOnAnimation()
        // Gummiband vom letzten Punkt zum Stift
        if (pen && st.n > 0 && !st.done) { val d = st.dots[st.n - 1]; linkP.alpha = 120; c.drawLine(px(d) * s, py(d) * s, x0, y0, linkP); linkP.alpha = 255 }
        drawDots(c, st.figure, st.dots, st.n, t, s, true)
        if (!st.done) {
            val d = st.dots[st.n]; val q = (now - hintAt) / 1800f
            // Der allererste Punkt pulsiert von selbst
            if (q < 1f || st.n == 0) { val f = if (q < 1f) (q * 3) % 1f else (now % 1400) / 1400f; c.scale(s, s); hintP.alpha = (255 * (1 - f)).toInt(); c.drawCircle(px(d), py(d), 12f + 46f * f, hintP); postInvalidateOnAnimation() }
        }
        c.restore()
    }

    /** Verbindet alle Punkte, an denen der Stift auf dem Weg nach (x, y) vorbeikommt. */
    private fun go(x: Float, y: Float, reach: Float) {
        val st = state ?: return
        while (!st.done) {
            val d = st.dots[st.n]; val qx = px(d) * s; val qy = py(d) * s
            val dx = x - x0; val dy = y - y0; val l = dx * dx + dy * dy
            val t = if (l == 0f) 0f else (((qx - x0) * dx + (qy - y0) * dy) / l).coerceIn(0f, 1f)
            if (hypot(x0 + dx * t - qx, y0 + dy * t - qy) > reach * s) break
            st.connect(); linked = true
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            x0 += dx * t; y0 += dy * t
        }
        x0 = x; y0 = y
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val st = state ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ignore = st.done || e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && st.prefs.stylusOnly
                linked = false; x0 = e.x - tx; y0 = e.y - ty
                if (!ignore) { pen = true; go(x0, y0, 32f) }
            }
            MotionEvent.ACTION_MOVE -> if (!ignore) { for (k in 0 until e.historySize) go(e.getHistoricalX(k) - tx, e.getHistoricalY(k) - ty, 20f); go(e.x - tx, e.y - ty, 20f) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!ignore && !linked) { st.note = Note("Suche die Zahl ${st.n + 1}."); showHint() }
                if (ignore && !st.done) st.note = Note("Gerade malt nur der Stift.", "Finger erlauben") { st.prefs.stylusOnly = false; st.note = null }
                pen = false
            }
        }
        invalidate()
        return true
    }
}

@Composable
fun DotsScreen(s: DotsState) {
    val cs = MaterialTheme.colorScheme
    var view by remember { mutableStateOf<DotsView?>(null) }
    var share by remember { mutableStateOf(false) }
    val name = s.app.store.find(s.picture.id)?.name ?: s.picture.name
    BackHandler { s.app.home() }
    LaunchedEffect(s.note) { if (s.note != null) { delay(2600); s.note = null } }
    LaunchedEffect(s.picture) { delay(3000); s.save() }
    // Erst das fertige Bild zeigen, dann feiern
    var party by remember { mutableStateOf(false) }
    LaunchedEffect(s.party) { if (s.party) { delay(1500); party = true } else party = false }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(16.dp)) {
            Row(Modifier.height(64.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                RoundButton(Icons.back, "Zurück zum Menü", { s.app.home() }, size = 56.dp, color = cs.surfaceContainer)
                Text(name, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.weight(1f).height(16.dp).clip(CircleShape).background(cs.surfaceVariant)) {
                    val p by animateFloatAsState(s.n / s.dots.size.toFloat(), label = "progress")
                    Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(cs.primary, CircleShape))
                }
                Text("${s.n} von ${s.dots.size}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.height(64.dp).background(cs.surfaceContainer, CircleShape).padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    RoundButton(Icons.undo, "Rückgängig", { s.back() }, enabled = s.n > 0 && !s.done)
                    RoundButton(Icons.bulb, "Tipp: nächsten Punkt zeigen", { view?.showHint() }, enabled = !s.done)
                    RoundButton(Icons.replay, "Neu anfangen", { s.reset() }, enabled = s.n > 0)
                    RoundButton(Icons.share, "Teilen", { share = true })
                }
            }
            AndroidView({ DotsView(it).also { v -> v.state = s; view = v } }, Modifier.weight(1f).fillMaxWidth()) { v -> v.n = s.n }
        }
        NoteBar(s.note, 40.dp)
        Dialog(party, "Geschafft!", { s.party = false }, 560.dp) {
            Text("Gelöst: ${s.figure.name}. Super gemacht!", fontSize = 19.sp, lineHeight = 27.sp)
            ActionRow(Icons.palette, "Jetzt selbst ausmalen", { s.party = false; s.save(); s.app.newColoring(s.figure.name) { w, h -> s.figure.lineSheet(w, h, w * .53f, h * .45f, h * .8f) } })
            ActionRow(Icons.dots, "Neues Rätsel aussuchen", { s.party = false; s.save(); s.app.shelf(ShelfKind.DOTS) })
            ActionRow(Icons.share, "Teilen", { s.party = false; share = true })
        }
        if (party) Confetti()
        val ctx = LocalContext.current
        Dialog(share, "Teilen", { share = false }, 480.dp) { ShareRows(s.app, { name }, { s.render(2400) }, ctx, { s.note = it }) { share = false } }
    }
}
