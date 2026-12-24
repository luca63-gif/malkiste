package de.malkiste.app.engine

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.IntBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Ein offenes Bild: Papier, Ebenen, laufender Strich, Rückgängig-Verlauf und Filmaufnahme. */
class PaintDoc(val w: Int, val h: Int, private val undoable: Boolean = true) {
    class Layer(val bmp: Bitmap) {
        val canvas = Canvas(bmp)
        var visible by mutableStateOf(true)
        var rev by mutableIntStateOf(0)
        var savedRev = -1
    }

    private sealed class Undo {
        class Patch(val layer: Layer, val rect: Rect, var bmp: Bitmap) : Undo()
        class Added(val layer: Layer, val index: Int) : Undo()
        class Removed(val layer: Layer, val index: Int) : Undo()
        val bytes get() = when (this) { is Patch -> bmp.allocationByteCount.toLong(); is Added -> 0; is Removed -> layer.bmp.allocationByteCount.toLong() }
    }
    /** [chain]: gehört zum Schritt davor, beide werden zusammen zurückgenommen. */
    private class Entry(val undo: Undo, val op: Op, val chain: Boolean)

    val layers = mutableStateListOf<Layer>()
    var active by mutableIntStateOf(0)
    var paper by mutableStateOf(Paper.WHITE)
        private set
    /** Blasses Foto zum Abpausen. Es gehört nicht zum fertigen Bild. */
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    var photoVisible by mutableStateOf(true)
        private set
    /** Tuschelinien eines Ausmalbilds. Sie liegen über allen Ebenen und lassen sich nicht übermalen. */
    var lines by mutableStateOf<Bitmap?>(null)
        private set
    /** Blasse Hilfe, die nicht zum Bild gehört: Vorlage beim Zeichnenlernen oder das vorige Blatt im Daumenkino. */
    var ghost: Bitmap? = null
        private set
    private var paperBmp: Bitmap? = null
    /** Startbild, falls das Bild aus einem Ausmalmotiv entstanden ist. */
    var base: Bitmap? = null

    var ops = ArrayList<Op>()
    private val undoStack = ArrayDeque<Entry>()
    private val redoStack = ArrayDeque<Entry>()
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    /** Zählt jede Änderung, auch an Papier und Sichtbarkeit. */
    var rev by mutableIntStateOf(0)
        private set
    var busy by mutableStateOf(false)
        private set

    var onDirty: (Rect) -> Unit = {}
    private val full get() = Rect(0, 0, w, h)

    private val strokeBmp by lazy { newBitmap() }
    private val strokeCanvas by lazy { Canvas(strokeBmp) }
    private var live: StrokeRenderer? = null
    val drawing get() = live != null

    private fun newBitmap() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    fun start(bitmaps: List<Bitmap>) {
        layers.clear()
        if (bitmaps.isEmpty()) layers += Layer(newBitmap()) else bitmaps.forEach { layers += Layer(it) }
        active = layers.lastIndex
    }

    val isBlank get() = ops.isEmpty() && photo == null && base == null && lines == null

    // ---------- Striche ----------

    fun begin(op: Op.Stroke) {
        cancel()
        layers[op.layer].visible = true
        live = StrokeRenderer(strokeCanvas, op, w, h)
    }

    fun add(x: Float, y: Float, p: Float) {
        val s = live ?: return
        s.op.pts.add(x, y, p)
        s.add(x, y, p)?.let(onDirty)
    }

    fun end() {
        val s = live ?: return
        s.finish()?.let(onDirty)
        val r = Rect(s.dirty)
        live = null; shape = null
        if (r.isEmpty || !r.intersect(0, 0, w, h)) return
        change(layers[s.op.layer], r, s.op) { c -> s.composite(c, strokeBmp, r) }
        wipe(r)
        onDirty(r)
    }

    fun cancel() {
        shape = null
        val s = live ?: return
        live = null
        val r = Rect(s.dirty)
        if (r.isEmpty) return
        wipe(r); onDirty(r)
    }

    /** Ersetzt den laufenden Strich durch eine glatte Form. */
    fun snap(): Boolean {
        val s = live ?: return false
        val f = ShapeSnap.snap(s.op.pts) ?: return false
        shape = f
        redraw(f.points())
        return true
    }

    /** Die gerade erkannte Form, solange der Stift noch liegt. */
    var shape: ShapeSnap.Shape? = null
        private set

    /** Zeichnet den laufenden Strich mit neuen Punkten. */
    fun redraw(pts: Points) {
        val s = live ?: return
        val keep = shape
        cancel()
        begin(Op.Stroke(s.op.layer, s.op.tool, s.op.color, s.op.size, s.op.symmetry, s.op.seed))
        shape = keep
        for (i in 0 until pts.count) add(pts.x(i), pts.y(i), pts.p(i))
    }

    val livePoints get() = live?.op?.pts

    private fun wipe(r: Rect) {
        strokeCanvas.save(); strokeCanvas.clipRect(r); strokeCanvas.drawColor(0, PorterDuff.Mode.CLEAR); strokeCanvas.restore()
    }

    // ---------- Andere Schritte ----------

    private fun extent(op: Op): FloatArray? = when (op) { // Mitte, Breite, Höhe, Drehung
        is Op.Stamp -> floatArrayOf(op.x, op.y, op.size, op.size, op.rot)
        is Op.Text -> floatArrayOf(op.x, op.y, textPaint(op.size, op.color).measureText(op.text) + op.size, op.size * 1.7f, op.rot)
        else -> null
    }

    fun stamp(op: Op.Stamp, chain: Boolean = false) = place(op, op.layer, chain) { Art.sticker(op.sticker).draw(it, op.x, op.y, op.size) }

    fun text(op: Op.Text, chain: Boolean = false) = place(op, op.layer, chain) { drawText(it, op.text, op.x, op.y, textPaint(op.size, op.color)) }

    private inline fun place(op: Op, layer: Int, chain: Boolean, crossinline draw: (Canvas) -> Unit) {
        val (x, y, bw, bh, rot) = extent(op)!!
        val r = box(x, y, bw, bh, rot) ?: return
        layers[layer].visible = true
        change(layers[layer], r, op, chain) { it.save(); it.rotate(rot, x, y); draw(it); it.restore() }
        onDirty(r)
    }

    private fun box(x: Float, y: Float, bw: Float, bh: Float, rot: Float = 0f): Rect? {
        val a = Math.toRadians(rot.toDouble()); val co = abs(cos(a)).toFloat(); val si = abs(sin(a)).toFloat()
        val rw = (bw * co + bh * si) / 2 + 4; val rh = (bw * si + bh * co) / 2 + 4
        val r = Rect((x - rw).toInt(), (y - rh).toInt(), (x + rw).toInt() + 1, (y + rh).toInt() + 1)
        return if (r.intersect(0, 0, w, h)) r else null
    }

    // ---------- Ausschneiden und einsetzen ----------

    class Clip(val bmp: Bitmap, val x: Float, val y: Float)
    private var clip: Clip? = null

    /** Schneidet das umkreiste Stück aus der Ebene. null, wenn dort nichts gemalt ist. */
    fun cut(op: Op.Cut): Clip? {
        val path = Path()
        for (i in 0 until op.pts.count) if (i == 0) path.moveTo(op.pts.x(0), op.pts.y(0)) else path.lineTo(op.pts.x(i), op.pts.y(i))
        path.close()
        val f = RectF(); path.computeBounds(f, true)
        val r = Rect(f.left.toInt() - 1, f.top.toInt() - 1, f.right.toInt() + 2, f.bottom.toInt() + 2)
        if (!r.intersect(0, 0, w, h)) return null
        val l = layers[op.layer]
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val b = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        Canvas(b).run {
            translate(-r.left.toFloat(), -r.top.toFloat()); drawPath(path, ink)
            drawBitmap(l.bmp, r, r, Paint().apply { blendMode = BlendMode.SRC_IN })
        }
        // Leeren Rand abschneiden, damit der Rahmen eng am Gemalten sitzt
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        val t = Rect(b.width, b.height, 0, 0)
        for (y in 0 until b.height) for (x in 0 until b.width) if (px[y * b.width + x] ushr 24 > 6) { t.left = min(t.left, x); t.top = min(t.top, y); t.right = max(t.right, x + 1); t.bottom = max(t.bottom, y + 1) }
        if (t.left >= t.right) return null
        l.visible = true
        change(l, r, op) { it.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.DST_OUT }) }
        onDirty(r)
        return Clip(Bitmap.createBitmap(b, t.left, t.top, t.width(), t.height()), r.left + t.exactCenterX(), r.top + t.exactCenterY()).also { clip = it }
    }

    fun paste(op: Op.Paste, chain: Boolean = true) {
        val b = clip?.bmp ?: return
        val r = box(op.x, op.y, b.width * op.scale, b.height * op.scale, op.rot) ?: return
        layers[op.layer].visible = true
        change(layers[op.layer], r, op, chain) {
            it.save(); it.translate(op.x, op.y); it.rotate(op.rot); it.scale(op.scale, op.scale)
            it.drawBitmap(b, -b.width / 2f, -b.height / 2f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)); it.restore()
        }
        onDirty(r)
    }

    // ---------- Sticker und Text wieder hochnehmen ----------

    /** Sucht den obersten Sticker oder Text an dieser Stelle. */
    fun find(x: Float, y: Float): Int? {
        for (i in ops.indices.reversed()) {
            val (cx, cy, bw, bh, rot) = extent(ops[i]) ?: continue
            val a = Math.toRadians(-rot.toDouble()); val dx = x - cx; val dy = y - cy
            if (abs(dx * cos(a) - dy * sin(a)) > bw / 2 || abs(dx * sin(a) + dy * cos(a)) > bh / 2) continue
            val l = Op.layerNow(ops, i)
            if (l < 0 || l > layers.lastIndex || !layers[l].visible) continue
            // Nur wenn dort auch noch Farbe ist und nicht längst radiert wurde
            val r = Rect(x.toInt() - 12, y.toInt() - 12, x.toInt() + 13, y.toInt() + 13)
            if (!r.intersect(0, 0, w, h)) continue
            val px = IntArray(r.width() * r.height()); layers[l].bmp.getPixels(px, 0, r.width(), r.left, r.top, r.width(), r.height())
            if (px.any { it ushr 24 > 40 }) return i
        }
        return null
    }

    /** Nimmt den Sticker oder Text aus Schritt [i] vom Blatt, darunter kommt das Bild wieder zum Vorschein. */
    suspend fun lift(i: Int): Boolean {
        if (busy || live != null) return false
        val op = ops[i]; val at = Op.layerNow(ops, i)
        if (at < 0) return false
        val layer = layers[at]
        val (x, y, bw, bh, rot) = extent(op)!!
        val r = box(x, y, bw, bh, rot) ?: return false
        val k = undoStack.indexOfFirst { it.op === op }
        val patch = undoStack.getOrNull(k)?.undo as? Undo.Patch
        val free = patch != null && (k + 1 until undoStack.size).none { n -> (undoStack[n].undo as? Undo.Patch)?.let { it.layer === layer && Rect.intersects(it.rect, r) } ?: false }
        val under = if (free) patch!!.bmp else {
            // Darüber wurde schon gemalt oder das Bild neu geöffnet: ohne diesen Schritt noch einmal nachmalen
            busy = true
            try {
                val copy = PaintDoc(w, h, undoable = false)
                copy.prepare(this)
                val todo = ops.toList()
                withContext(Dispatchers.Default) { copy.replay(todo, setOf(i)) }
                val b = copy.layers.getOrNull(at)?.bmp ?: return false
                Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height())
            } finally { busy = false }
        }
        active = at
        change(layer, r, Op.Lift(i)) { it.drawBitmap(under, null, r, SRC) }
        onDirty(r)
        return true
    }

    /** Macht aus diesem leeren Dokument den Anfangszustand von [d]. */
    fun prepare(d: PaintDoc) {
        start(d.base?.let { listOf(it.copy(Bitmap.Config.ARGB_8888, true)) } ?: emptyList())
        paper = d.paper; paperBmp = d.paperBmp; lines = d.lines
    }

    private suspend fun replay(todo: List<Op>, without: Set<Int>) {
        val skip = without + lifted(todo)
        for ((i, op) in todo.withIndex()) if (i !in skip) { if (op is Op.Stroke) { begin(op.fresh()); for (k in 0 until op.pts.count) add(op.pts.x(k), op.pts.y(k), op.pts.p(k)); end() } else play(op) }
    }

    /** Führt einen aufgenommenen Schritt aus. Striche malt der Aufrufer selbst, damit sie langsam entstehen können. */
    suspend fun play(op: Op) {
        when (op) {
            is Op.Stroke, is Op.Lift -> Unit
            is Op.Fill -> fill(op)
            is Op.Stamp -> stamp(op)
            is Op.Text -> text(op)
            is Op.Clear -> { active = op.layer; clear() }
            is Op.AddLayer -> { active = op.index - 1; addLayer() }
            is Op.RemoveLayer -> removeLayer(op.index)
            is Op.Cut -> cut(op)
            is Op.Paste -> paste(op)
        }
    }

    fun clear() {
        val r = full
        change(layers[active], r, Op.Clear(active)) { it.drawColor(0, PorterDuff.Mode.CLEAR) }
        onDirty(r)
    }

    /** Füllt die Fläche unter dem Punkt. Rechnet im Hintergrund, solange ist [busy] gesetzt. */
    suspend fun fill(op: Op.Fill) {
        if (busy || live != null) return
        busy = true
        try {
            val layer = layers[op.layer]
            layer.visible = true
            val patch = withContext(Dispatchers.Default) {
                val all = IntArray(w * h)
                val own = pixels(layer.bmp)
                if (layers.count { it.visible } == 1 && lines == null) own.copyInto(all)
                else {
                    val t = newBitmap(); val c = Canvas(t)
                    for (l in layers) if (l.visible) c.drawBitmap(l.bmp, full, full, null)
                    lines?.let { c.drawBitmap(it, 0f, 0f, null) }
                    pixels(t).copyInto(all); t.recycle()
                }
                val r = FloodFill.fill(all, own, w, h, op.x, op.y, op.color, op.pattern) ?: return@withContext null
                val rw = r.right - r.left; val rh = r.bottom - r.top
                val cut = IntArray(rw * rh)
                for (y in 0 until rh) System.arraycopy(own, (r.top + y) * w + r.left, cut, y * rw, rw)
                val b = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                b.copyPixelsFromBuffer(IntBuffer.wrap(cut))
                Rect(r.left, r.top, r.right, r.bottom) to b
            } ?: return
            val (r, b) = patch
            change(layer, r, op) { it.drawBitmap(b, null, r, SRC) }
            onDirty(r)
        } finally {
            busy = false
        }
    }

    private fun pixels(b: Bitmap) = IntArray(w * h).also { b.copyPixelsToBuffer(IntBuffer.wrap(it)) }

    fun addLayer() {
        if (layers.size >= MAX_LAYERS) return
        val l = Layer(newBitmap()); val i = active + 1
        layers.add(i, l); active = i
        push(Undo.Added(l, i), Op.AddLayer(i))
        onDirty(full)
    }

    fun removeLayer(i: Int) {
        if (layers.size < 2) return
        val l = layers.removeAt(i)
        active = active.let { if (it >= i) it - 1 else it }.coerceIn(0, layers.lastIndex)
        push(Undo.Removed(l, i), Op.RemoveLayer(i))
        onDirty(full)
    }

    fun toggle(l: Layer) { l.visible = !l.visible; rev++; onDirty(full) }
    fun changePaper(p: Paper) { paper = p; paperBmp = if (p.plain) null else p.render(w, h); rev++; onDirty(full) }
    fun changeLines(b: Bitmap?) { lines = b; rev++; onDirty(full) }
    fun changeGhost(b: Bitmap?) { if (ghost !== b) { ghost = b; onDirty(full) } }
    fun changePhoto(b: Bitmap?, visible: Boolean = true) { photo = b; photoVisible = visible; rev++; onDirty(full) }

    // ---------- Verlauf ----------

    private inline fun change(l: Layer, r: Rect, op: Op, chain: Boolean = false, draw: (Canvas) -> Unit) {
        val before = if (undoable) Bitmap.createBitmap(l.bmp, r.left, r.top, r.width(), r.height()) else null
        l.canvas.save(); l.canvas.clipRect(r); draw(l.canvas); l.canvas.restore()
        l.rev++
        if (before != null) push(Undo.Patch(l, r, before), op, chain)
    }

    private fun push(u: Undo, op: Op, chain: Boolean = false) {
        if (!undoable) return
        undoStack.addLast(Entry(u, op, chain)); redoStack.clear(); ops.add(op)
        var bytes = undoStack.sumOf { it.undo.bytes }
        while (undoStack.size > 60 || (bytes > UNDO_BYTES && undoStack.size > 5)) bytes -= undoStack.removeFirst().undo.bytes
        changed()
    }

    private fun changed() { canUndo = undoStack.isNotEmpty(); canRedo = redoStack.isNotEmpty(); rev++ }

    fun undo() {
        if (busy) return
        cancel()
        val e = undoStack.removeLastOrNull() ?: return
        when (val u = e.undo) {
            is Undo.Patch -> swap(u)
            is Undo.Added -> { layers.remove(u.layer); active = (u.index - 1).coerceIn(0, layers.lastIndex); onDirty(full) }
            is Undo.Removed -> { layers.add(u.index, u.layer); active = u.index; u.layer.rev++; onDirty(full) }
        }
        ops.removeAt(ops.lastIndex); redoStack.addLast(e); changed()
        if (e.chain) undo()
    }

    fun redo() {
        if (busy) return
        cancel()
        val e = redoStack.removeLastOrNull() ?: return
        when (val u = e.undo) {
            is Undo.Patch -> swap(u)
            is Undo.Added -> { layers.add(u.index, u.layer); active = u.index; u.layer.rev++; onDirty(full) }
            is Undo.Removed -> { layers.remove(u.layer); active = active.coerceIn(0, layers.lastIndex); onDirty(full) }
        }
        ops.add(e.op); undoStack.addLast(e); changed()
        if (redoStack.lastOrNull()?.chain == true) redo()
    }

    private fun swap(u: Undo.Patch) {
        val now = Bitmap.createBitmap(u.layer.bmp, u.rect.left, u.rect.top, u.rect.width(), u.rect.height())
        u.layer.canvas.drawBitmap(u.bmp, null, u.rect, SRC)
        u.bmp = now
        u.layer.visible = true
        u.layer.rev++
        active = layers.indexOf(u.layer).coerceAtLeast(0)
        onDirty(u.rect)
    }

    // ---------- Anzeigen ----------

    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 95 }
    private val ghostPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 80 }

    fun compose(c: Canvas, r: Rect, withPhoto: Boolean = true) {
        val page = paperBmp
        if (page == null) c.drawRect(r, Paint().apply { color = paper.color }) else c.drawBitmap(page, r, r, null)
        if (withPhoto) {
            if (photoVisible) photo?.let { c.drawBitmap(it, null, fit(it), photoPaint) }
            ghost?.let { c.drawBitmap(it, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), ghostPaint) }
        }
        val s = live
        for (i in layers.indices) {
            val l = layers[i]
            if (!l.visible) continue
            if (s != null && i == s.op.layer) {
                c.saveLayer(RectF(r), null)
                c.drawBitmap(l.bmp, r, r, null)
                s.composite(c, strokeBmp, r)
                c.restore()
            } else c.drawBitmap(l.bmp, r, r, null)
        }
        lines?.let { c.drawBitmap(it, r, r, null) }
    }

    private fun fit(b: Bitmap): RectF {
        val s = minOf(w / b.width.toFloat(), h / b.height.toFloat())
        val bw = b.width * s; val bh = b.height * s
        return RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
    }

    /** Das fertige Bild ohne Pausfoto. */
    fun flatten(): Bitmap = newBitmap().also { compose(Canvas(it), full, withPhoto = false) }

    fun colorAt(x: Int, y: Int): Int? {
        if (x !in 0 until w || y !in 0 until h) return null
        val one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(one); c.translate(-x.toFloat(), -y.toFloat())
        compose(c, Rect(x, y, x + 1, y + 1))
        return one.getPixel(0, 0)
    }

    companion object {
        /** Schritte, die später wieder hochgenommen wurden. Film und Nachmalen lassen sie weg. */
        fun lifted(ops: List<Op>): Set<Int> = ops.mapNotNullTo(HashSet()) { (it as? Op.Lift)?.target }
        fun Op.Stroke.fresh() = Op.Stroke(layer, tool, color, size, symmetry, seed)

        const val MAX_LAYERS = 3
        private const val UNDO_BYTES = 180L * 1024 * 1024
        private val SRC = Paint().apply { blendMode = BlendMode.SRC }
        var typeface: Typeface = Typeface.DEFAULT_BOLD

        fun textPaint(size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; typeface = PaintDoc.typeface; fontVariationSettings = "'wght' 700"; textAlign = Paint.Align.CENTER
        }
        fun drawText(c: Canvas, s: String, x: Float, y: Float, p: Paint) = c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p)
    }
}
