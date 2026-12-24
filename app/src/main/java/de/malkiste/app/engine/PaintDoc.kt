package de.malkiste.app.engine

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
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
    private class Entry(val undo: Undo, val op: Op)

    val layers = mutableStateListOf<Layer>()
    var active by mutableIntStateOf(0)
    var paper by mutableStateOf(Paper.WHITE)
        private set
    /** Blasses Foto zum Abpausen. Es gehört nicht zum fertigen Bild. */
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    var photoVisible by mutableStateOf(true)
        private set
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

    val isBlank get() = ops.isEmpty() && photo == null && base == null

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
        live = null
        if (r.isEmpty || !r.intersect(0, 0, w, h)) return
        change(layers[s.op.layer], r, s.op) { c -> s.composite(c, strokeBmp, r) }
        wipe(r)
        onDirty(r)
    }

    fun cancel() {
        val s = live ?: return
        live = null
        val r = Rect(s.dirty)
        if (r.isEmpty) return
        wipe(r); onDirty(r)
    }

    /** Ersetzt den laufenden Strich durch eine glatte Form. */
    fun snap(): Boolean {
        val s = live ?: return false
        val pts = ShapeSnap.snap(s.op.pts) ?: return false
        cancel()
        begin(Op.Stroke(s.op.layer, s.op.tool, s.op.color, s.op.size, s.op.symmetry, s.op.seed))
        for (i in 0 until pts.count) add(pts.x(i), pts.y(i), pts.p(i))
        return true
    }

    val livePoints get() = live?.op?.pts

    private fun wipe(r: Rect) {
        strokeCanvas.save(); strokeCanvas.clipRect(r); strokeCanvas.drawColor(0, PorterDuff.Mode.CLEAR); strokeCanvas.restore()
    }

    // ---------- Andere Schritte ----------

    fun stamp(op: Op.Stamp) {
        val r = box(op.x, op.y, op.size, op.size) ?: return
        layers[op.layer].visible = true
        change(layers[op.layer], r, op) { Art.sticker(op.sticker).draw(it, op.x, op.y, op.size) }
        onDirty(r)
    }

    fun text(op: Op.Text) {
        val p = textPaint(op.size, op.color)
        val r = box(op.x, op.y, p.measureText(op.text) + op.size, op.size * 1.7f) ?: return
        layers[op.layer].visible = true
        change(layers[op.layer], r, op) { drawText(it, op.text, op.x, op.y, p) }
        onDirty(r)
    }

    private fun box(x: Float, y: Float, bw: Float, bh: Float): Rect? {
        val r = Rect((x - bw / 2 - 4).toInt(), (y - bh / 2 - 4).toInt(), (x + bw / 2 + 4).toInt(), (y + bh / 2 + 4).toInt())
        return if (r.intersect(0, 0, w, h)) r else null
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
                if (layers.count { it.visible } == 1) own.copyInto(all)
                else {
                    val t = newBitmap(); val c = Canvas(t)
                    for (l in layers) if (l.visible) c.drawBitmap(l.bmp, full, full, null)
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
    fun changePaper(p: Paper) { paper = p; rev++; onDirty(full) }
    fun changePhoto(b: Bitmap?, visible: Boolean = true) { photo = b; photoVisible = visible; rev++; onDirty(full) }

    // ---------- Verlauf ----------

    private inline fun change(l: Layer, r: Rect, op: Op, draw: (Canvas) -> Unit) {
        val before = if (undoable) Bitmap.createBitmap(l.bmp, r.left, r.top, r.width(), r.height()) else null
        l.canvas.save(); l.canvas.clipRect(r); draw(l.canvas); l.canvas.restore()
        l.rev++
        if (before != null) push(Undo.Patch(l, r, before), op)
    }

    private fun push(u: Undo, op: Op) {
        if (!undoable) return
        undoStack.addLast(Entry(u, op)); redoStack.clear(); ops.add(op)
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

    fun compose(c: Canvas, r: Rect, withPhoto: Boolean = true) {
        paper.draw(c, r)
        if (withPhoto && photoVisible) photo?.let { c.drawBitmap(it, null, fit(it), photoPaint) }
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
