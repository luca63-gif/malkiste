package de.malkiste.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color.WHITE
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.malkiste.app.AppState
import de.malkiste.app.data.Picture
import de.malkiste.app.engine.Motif
import de.malkiste.app.engine.PaintDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class NumbersState(val app: AppState, start: Picture, val motif: Motif, private var own: String? = null) {
    var picture by mutableStateOf(start)
        private set
    val filled get() = picture.filled
    val done get() = filled.size == motif.regions.size
    var number by mutableIntStateOf(nextOpen(1) ?: 1)
    var note by mutableStateOf<Note?>(null)
    var party by mutableStateOf(false)
    var ready by mutableStateOf(false)
    private var dirty = own != null // ein eigenes Foto wird sofort aufgehoben
    val prefs = app.prefs

    fun open(n: Int) = motif.regions.indices.count { motif.regions[it].n == n && it !in filled }
    private fun nextOpen(from: Int): Int? = (0 until motif.palette.size).map { (from - 1 + it) % motif.palette.size + 1 }.firstOrNull { open(it) > 0 }

    fun fill(i: Int) {
        if (i in filled || motif.regions[i].n != number) return
        picture = picture.copy(filled = filled + i, modified = System.currentTimeMillis())
        dirty = true; note = null
        if (done) party = true else if (open(number) == 0) nextOpen(number)?.let { number = it }
    }

    fun wrong(i: Int) { if (i !in filled) note = Note("Hier kommt die ${motif.regions[i].n} hin.") }

    fun reset() { picture = picture.copy(filled = emptySet(), modified = System.currentTimeMillis()); number = 1; dirty = true }

    fun save() { if (dirty) { dirty = false; val done = filled; app.store.saveNumbers(picture.copy(name = app.store.find(picture.id)?.name ?: picture.name, album = app.store.find(picture.id)?.album ?: picture.album), own) { motif.render(640, done) }; own = null } }
}

/** Zeigt das Motiv, nimmt Tippen, Wischen und Zoomen entgegen. */
class NumbersView(ctx: Context) : View(ctx) {
    var state: NumbersState? = null
    var filled: Set<Int> = emptySet()
        set(v) {
            val new = v - field
            if (field.isNotEmpty() || new.size == 1) for (i in new) wave[i] = Wave(SystemClock.uptimeMillis(), touchX, touchY)
            field = v; invalidate()
        }
    var number = 1
        set(v) { field = v; invalidate() }
    var labels = false
        set(v) { field = v; invalidate() }
    private var hint = -1
    private var hintAt = 0L

    private class Wave(val at: Long, val x: Float, val y: Float)
    private val wave = HashMap<Int, Wave>()
    private var touchX = 0f
    private var touchY = 0f

    private val dp = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lineP = Motif.linePaint()
    private val textP = PaintDoc.textPaint(20f, Motif.INK)
    private val hintP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFE5484D.toInt() }
    private val page = Path()

    private var s = 1f
    private var tx = 0f
    private var ty = 0f
    private var home = 1f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        home = min(w / Motif.W.toFloat(), h / Motif.H.toFloat())
        s = home; tx = (w - Motif.W * s) / 2; ty = (h - Motif.H * s) / 2
        systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, w, h))
    }

    fun showHint() {
        val st = state ?: return
        val l = st.motif.hit.labels.filter { it.region !in filled && st.motif.regions[it.region].n == number }
        hint = l.minByOrNull { it.r }?.region ?: return
        hintAt = SystemClock.uptimeMillis()
        // Kleine Felder heranholen
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val m = state?.motif ?: return
        val now = SystemClock.uptimeMillis()
        c.save()
        val r = 24 * dp
        page.rewind(); page.addRoundRect(max(0f, tx), max(0f, ty), min(width.toFloat(), tx + Motif.W * s), min(height.toFloat(), ty + Motif.H * s), r, r, Path.Direction.CW)
        c.clipPath(page)
        c.translate(tx, ty); c.scale(s, s)
        for (i in m.regions.indices) {
            val g = m.regions[i]
            val w = wave[i]
            val t = if (w == null) 1f else (now - w.at) / 320f
            fillP.color = if (i in filled && t >= 1f) m.palette[g.n - 1] else if (g.n == number && i !in filled) MATCH else WHITE
            c.drawPath(g.path, fillP)
            if (i in filled && t < 1f && w != null) {
                c.save(); c.clipPath(g.path)
                fillP.color = m.palette[g.n - 1]
                c.drawCircle(w.x, w.y, 1400f * t * t, fillP)
                c.restore()
                postInvalidateOnAnimation()
            } else if (w != null && t >= 1f) wave.remove(i)
            lineP.strokeWidth = 4f
            c.drawPath(g.path, lineP)
        }
        m.drawDeco(c, fillP, lineP)
        if (labels) for (l in m.hit.labels) if (l.region !in filled) {
            textP.textSize = (l.r * 1.15f).coerceIn(15f, 34f)
            PaintDoc.drawText(c, m.regions[l.region].n.toString(), l.x, l.y, textP)
        }
        if (hint >= 0) {
            val t = (now - hintAt) / 1800f
            if (t >= 1f || hint in filled) hint = -1 else {
                hintP.strokeWidth = 6f
                for (l in m.hit.labels) if (l.region == hint) { val q = (t * 3) % 1f; hintP.alpha = (255 * (1 - q)).toInt(); c.drawCircle(l.x, l.y, 16f + 70f * q, hintP) }
                postInvalidateOnAnimation()
            }
        }
        c.restore()
    }

    private var pinch = false
    private var ignore = false
    private var brushing = false
    private var downX = 0f
    private var downY = 0f
    private var px = 0f
    private var py = 0f
    private var pd = 1f

    private fun paintAt(x: Float, y: Float, tap: Boolean) {
        val st = state ?: return
        val mx = (x - tx) / s; val my = (y - ty) / s
        val i = st.motif.hit.near(mx, my, (if (tap) 16 * dp else 3 * dp) / s) { it !in st.filled && st.motif.regions[it].n == st.number }
        if (i < 0) return
        touchX = mx; touchY = my
        if (st.motif.regions[i].n == st.number) st.fill(i) else if (tap) st.wrong(i)
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val st = state ?: return false
        if (!labels) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pinch = false; brushing = false
                val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                ignore = finger && st.prefs.stylusOnly
                downX = e.x; downY = e.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (!brushing) { pinch = true; grab(e) }
            MotionEvent.ACTION_MOVE -> when {
                pinch -> if (e.pointerCount >= 2) {
                    val ox = px; val oy = py; val od = pd
                    grab(e)
                    val to = (s * pd / od).coerceIn(home, home * 7); val k = to / s
                    tx = px - (ox - tx) * k; ty = py - (oy - ty) * k; s = to
                    keepOnPage(); invalidate()
                }
                !ignore -> {
                    // Mit gedrücktem Finger über mehrere Felder streichen. Die gewählte Zahl bleibt dabei gleich.
                    if (!brushing && hypot(e.x - downX, e.y - downY) > slop * 2) { brushing = true; stroke = st.number; brush(downX, downY) }
                    if (brushing) { for (k in 0 until e.historySize) brush(e.getHistoricalX(k), e.getHistoricalY(k)); brush(e.x, e.y) }
                }
            }
            MotionEvent.ACTION_UP -> if (!pinch && !brushing) { if (ignore) st.note = Note("Gerade malt nur der Stift.", "Finger erlauben") { st.prefs.stylusOnly = false; st.note = null } else paintAt(e.x, e.y, true) }
        }
        return true
    }

    private var stroke = 0
    private fun brush(x: Float, y: Float) { if (state?.number == stroke) paintAt(x, y, false) }

    private fun grab(e: MotionEvent) {
        px = (e.getX(0) + e.getX(1)) / 2; py = (e.getY(0) + e.getY(1)) / 2
        pd = max(1f, hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)))
    }

    private fun keepOnPage() {
        val w = Motif.W * s; val h = Motif.H * s
        tx = if (w <= width) (width - w) / 2 else tx.coerceIn(width - w, 0f)
        ty = if (h <= height) (height - h) / 2 else ty.coerceIn(height - h, 0f)
    }

    companion object { private const val MATCH = 0xFFC7D6D8.toInt() }
}

@Composable
fun NumbersScreen(s: NumbersState) {
    val cs = MaterialTheme.colorScheme
    val m = s.motif
    var view by remember { mutableStateOf<NumbersView?>(null) }
    var ask by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    val name = s.app.store.find(s.picture.id)?.name ?: s.picture.name
    BackHandler { s.app.home() }
    LaunchedEffect(s) { withContext(Dispatchers.Default) { m.hit }; s.ready = true }
    LaunchedEffect(s.note) { if (s.note != null) { delay(2600); s.note = null } }
    LaunchedEffect(s.filled) { delay(3000); s.save() }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(24.dp)) {
            // Farben mit Nummern, an derselben Stelle wie sonst die Stifte
            Column(Modifier.fillMaxHeight().width(80.dp).background(cs.surfaceContainer, RoundedCornerShape(40.dp)).clip(RoundedCornerShape(40.dp)).verticalScroll(rememberScrollState()).padding(vertical = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                for (n in 1..m.palette.size) NumberDot(s, n)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) {
                Row(Modifier.height(64.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    RoundButton(Icons.back, "Zurück zum Menü", { s.app.home() }, size = 56.dp, color = cs.surfaceContainer)
                    Text(name, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.weight(1f).height(16.dp).clip(CircleShape).background(cs.surfaceVariant)) {
                        val p by animateFloatAsState(s.filled.size / m.regions.size.toFloat(), label = "progress")
                        Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(cs.primary, CircleShape))
                    }
                    Text("${s.filled.size} von ${m.regions.size}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.height(64.dp).background(cs.surfaceContainer, CircleShape).padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        RoundButton(Icons.bulb, "Tipp: Feld zeigen", { view?.showHint() }, enabled = !s.done)
                        RoundButton(Icons.replay, "Neu anfangen", { ask = true }, enabled = s.filled.isNotEmpty())
                        RoundButton(Icons.share, "Teilen", { share = true })
                    }
                }
                AndroidView({ NumbersView(it).also { v -> v.state = s; view = v } }, Modifier.weight(1f).fillMaxWidth()) { v -> v.filled = s.filled; v.number = s.number; v.labels = s.ready }
            }
        }
        NoteBar(s.note, 40.dp)
        Dialog(s.party, "Geschafft!", { s.party = false }, 560.dp) {
            Text("Alle ${m.regions.size} Felder sind ausgemalt. Super gemacht!", fontSize = 19.sp, lineHeight = 27.sp)
            ActionRow(Icons.pencil, "Mit Stiften weitermalen", { s.party = false; s.save(); s.app.newDrawing(start = m.render(2000, s.filled), name = name) })
            ActionRow(Icons.numbers, "Neues Motiv aussuchen", { s.party = false; s.save(); s.app.shelf(ShelfKind.NUMBERS) })
            ActionRow(Icons.share, "Teilen", { s.party = false; share = true })
        }
        Dialog(ask, "Neu anfangen?", { ask = false }, 480.dp) {
            Text("Alle Farben in diesem Bild verschwinden wieder.", fontSize = 18.sp, lineHeight = 26.sp)
            Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
                BigButton("Weitermalen", { ask = false }, tonal = true)
                BigButton("Neu anfangen", { s.reset(); ask = false })
            }
        }
        if (s.party) Confetti()
        val ctx = LocalContext.current
        Dialog(share, "Teilen", { share = false }, 480.dp) { ShareRows(s.app, { name }, { m.render(2400, s.filled) }, ctx, { s.note = it }) { share = false } }
    }
}

@Composable
private fun NumberDot(s: NumbersState, n: Int) {
    val cs = MaterialTheme.colorScheme
    val c = Color(s.motif.palette[n - 1]); val left = s.open(n); val on = s.number == n && left > 0
    val ink = if (c.luminance() > .3f) Color(Motif.INK) else Color.White
    Box(
        Modifier.size(56.dp).clip(CircleShape).then(if (on) Modifier.border(4.dp, cs.onSurface, CircleShape) else Modifier).clickable(enabled = left > 0) { s.number = n }.semantics { contentDescription = "Farbe $n, ${s.motif.colorNames[n - 1]}, noch $left"; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(if (on) 42.dp else 46.dp).background(c, CircleShape).border(1.dp, cs.onSurface.copy(alpha = if (LocalDark.current) .38f else .16f), CircleShape), contentAlignment = Alignment.Center) {
            if (left == 0) Icon(Icons.check, null, Modifier.size(26.dp), ink) else Text("$n", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ink)
        }
    }
}

@Composable
fun BoxScope.Confetti() {
    class Bit(val x: Float, val delay: Float, val speed: Float, val sway: Float, val spin: Float, val color: Color, val w: Float)
    val bits = remember {
        val colors = listOf(0xFFF2545B, 0xFFFFC83D, 0xFF4BB58B, 0xFF4C7DF0, 0xFF7A5AF0, 0xFFF277A8).map { Color(it) }
        List(130) { Bit(Random.nextFloat(), Random.nextFloat() * .35f, .8f + Random.nextFloat() * .7f, (Random.nextFloat() - .5f) * .12f, Random.nextFloat() * 1400, colors.random(), 8 + Random.nextFloat() * 8) }
    }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(4200, easing = LinearEasing)) }
    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
        for (b in bits) {
            val k = ((t.value - b.delay) / (1 - b.delay)).coerceIn(0f, 1f) * b.speed * 1.4f
            if (k <= 0f) continue
            val p = Offset((b.x + b.sway * kotlin.math.sin(k * 9)) * size.width, -40.dp.toPx() + k * (size.height + 80.dp.toPx()))
            rotate(b.spin * k, p) { drawRect(b.color, p, Size(b.w.dp.toPx(), b.w.dp.toPx() * .5f)) }
        }
    }
}
