package de.malkiste.app.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Alle Werkzeuge. [min] und [max] sind Strichbreiten in Bildpunkten. Reihenfolge nicht ändern: sie wird gespeichert. */
enum class Tool(val label: String, val min: Float, val max: Float) {
    PENCIL("Bleistift", 3f, 60f),
    FINELINER("Fineliner", 2f, 40f),
    FELT("Filzstift", 5f, 180f),
    MARKER("Textmarker", 16f, 280f),
    BRUSH("Pinsel", 5f, 300f),
    WATER("Aquarell", 20f, 420f),
    CRAYON("Wachsmaler", 8f, 240f),
    CALLIGRAPHY("Kalligrafie", 8f, 220f),
    SPRAY("Sprühdose", 35f, 560f),
    RAINBOW("Regenbogen", 5f, 220f),
    ERASER("Radierer", 10f, 420f),
    BUCKET("Farbeimer", 0f, 0f),
    STICKER("Sticker", 90f, 560f),
    PIPETTE("Pipette", 0f, 0f),
    TEXT("Text", 40f, 360f),
    SELECT("Auswählen", 0f, 0f);

    val isPen get() = this <= RAINBOW
    val draws get() = this <= ERASER
    fun size(t: Float) = if (max <= 0) 0f else min * (max / min).pow(t.coerceIn(0f, 1f))
}

enum class Symmetry(val label: String) { OFF("Aus"), MIRROR("Links und rechts"), FOUR("Vierfach"), MANDALA("Mandala") }

/** Wachsende Liste aus x, y, Druck. */
class Points(var data: FloatArray = FloatArray(96), var size: Int = 0) {
    val count get() = size / 3
    fun add(x: Float, y: Float, p: Float) {
        if (size + 3 > data.size) data = data.copyOf(data.size * 2)
        data[size++] = x; data[size++] = y; data[size++] = p
    }
    fun x(i: Int) = data[i * 3]
    fun y(i: Int) = data[i * 3 + 1]
    fun p(i: Int) = data[i * 3 + 2]
}

/** Nahtlos kachelbare Körnungen. Sie werden beim Zusammensetzen über den ganzen Strich gelegt. */
private object Textures {
    private const val N = 256

    private fun noise(rnd: Random, cells: Int): (Int, Int) -> Float {
        val g = FloatArray(cells * cells) { rnd.nextFloat() }
        val step = N / cells.toFloat()
        return { x, y ->
            val fx = x / step; val fy = y / step
            val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
            fun s(t: Float) = t * t * (3 - 2 * t)
            val tx = s(fx - x0); val ty = s(fy - y0)
            fun v(i: Int, j: Int) = g[(j % cells) * cells + i % cells]
            val a = v(x0, y0) + (v(x0 + 1, y0) - v(x0, y0)) * tx
            val b = v(x0, y0 + 1) + (v(x0 + 1, y0 + 1) - v(x0, y0 + 1)) * tx
            a + (b - a) * ty
        }
    }

    private fun paint(alpha: (Int, Int) -> Float): Paint {
        val px = IntArray(N * N) { ((alpha(it % N, it / N).coerceIn(0f, 1f) * 255).toInt() shl 24) }
        val b = Bitmap.createBitmap(px, N, N, Bitmap.Config.ARGB_8888)
        return Paint().apply {
            shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            blendMode = BlendMode.DST_IN
        }
    }

    val pencil by lazy {
        val r = Random(7); val a = noise(r, 128); val b = noise(r, 256)
        paint { x, y -> ((a(x, y) * .55f + b(x, y) * .45f) - .27f) * 4.2f + .14f }
    }
    val crayon by lazy {
        val r = Random(11); val a = noise(r, 64); val b = noise(r, 128); val c = noise(r, 16)
        paint { x, y -> ((a(x, y) * .5f + b(x, y) * .35f + c(x, y) * .15f) - .27f) * 6f }
    }
    val water by lazy {
        val r = Random(23); val a = noise(r, 4); val b = noise(r, 16); val c = noise(r, 128)
        paint { x, y -> .52f + a(x, y) * .3f + b(x, y) * .16f + c(x, y) * .06f }
    }
}

/** Weicher, runder Tupfer für Aquarell. */
private val softDab: Bitmap by lazy {
    Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also { b ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(64f, 64f, 64f, intArrayOf(0x70000000, 0x66000000, 0), floatArrayOf(0f, .72f, 1f), Shader.TileMode.CLAMP)
        Canvas(b).drawCircle(64f, 64f, 64f, p)
    }
}

/**
 * Malt einen Strich Stück für Stück in eine eigene Bitmap. Erst [composite] legt ihn mit Deckkraft,
 * Körnung und Mischart auf die Ebene. So überdeckt sich ein durchsichtiger Strich nicht selbst.
 */
class StrokeRenderer(private val canvas: Canvas, val op: Op.Stroke, private val w: Int, private val h: Int) {
    private class Head(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float, val rnd: Random) {
        var n = 0
        var lx = 0f; var ly = 0f; var lp = 0f
        var mx = 0f; var my = 0f; var mp = 0f
        var dist = 0f
        var carry = 0f
    }

    private val tool = op.tool
    private val size = op.size
    private val heads = heads(op.symmetry)
    private val step = RectF()
    private val out = Rect()
    val dirty = Rect()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (tool == Tool.ERASER) Color.BLACK else op.color or (0xFF shl 24)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = if (tool == Tool.MARKER || tool == Tool.CALLIGRAPHY) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        if (tool == Tool.SPRAY) style = Paint.Style.FILL
        if (tool == Tool.WATER) { isFilterBitmap = true; colorFilter = BlendModeColorFilter(op.color or (0xFF shl 24), BlendMode.SRC_IN) }
    }
    private val nib = Path()
    private val nibAngle = if (tool == Tool.MARKER) 65 * PI / 180 else -45 * PI / 180
    private val nx = (cos(nibAngle) * size / 2).toFloat()
    private val ny = (sin(nibAngle) * size / 2).toFloat()

    private val blendPaint = Paint().apply {
        alpha = when (tool) {
            Tool.MARKER -> 115
            Tool.WATER -> 150
            Tool.PENCIL -> 235
            else -> 255
        }
        if (tool == Tool.ERASER) blendMode = BlendMode.DST_OUT
        if (tool == Tool.MARKER) blendMode = BlendMode.MULTIPLY
    }
    private val texture = when (tool) {
        Tool.PENCIL -> Textures.pencil
        Tool.CRAYON -> Textures.crayon
        Tool.WATER -> Textures.water
        else -> null
    }

    private fun heads(s: Symmetry): List<Head> {
        val cx = w / 2f; val cy = h / 2f
        var i = 0L
        fun head(rot: Double, flip: Boolean): Head {
            val co = cos(rot).toFloat(); val si = sin(rot).toFloat(); val k = if (flip) -1f else 1f
            // x' = R * (k*(x-cx), y-cy) + c
            return Head(co * k, -si, cx - co * k * cx + si * cy, si * k, co, cy - si * k * cx - co * cy, Random(op.seed + i++))
        }
        return when (s) {
            Symmetry.OFF -> listOf(head(0.0, false))
            Symmetry.MIRROR -> listOf(head(0.0, false), head(0.0, true))
            Symmetry.FOUR -> listOf(head(0.0, false), head(0.0, true), head(PI, false), head(PI, true))
            Symmetry.MANDALA -> List(6) { head(it * PI / 3, false) } + List(6) { head(it * PI / 3, true) }
        }
    }

    private fun begin() = step.setEmpty()

    private fun flush(): Rect? {
        if (step.isEmpty) return null
        out.set(floor(step.left).toInt() - 2, floor(step.top).toInt() - 2, ceil(step.right).toInt() + 2, ceil(step.bottom).toInt() + 2)
        if (!out.intersect(0, 0, w, h)) return null
        dirty.union(out)
        return out
    }

    private fun touch(x: Float, y: Float, r: Float) {
        if (step.isEmpty) step.set(x - r, y - r, x + r, y + r)
        else { step.left = minOf(step.left, x - r); step.top = minOf(step.top, y - r); step.right = max(step.right, x + r); step.bottom = max(step.bottom, y + r) }
    }

    /** Nimmt einen neuen Punkt auf und gibt den veränderten Bereich zurück. */
    fun add(x: Float, y: Float, p: Float): Rect? {
        begin()
        for (hd in heads) {
            val px = hd.a * x + hd.b * y + hd.c
            val py = hd.d * x + hd.e * y + hd.f
            if (hd.n == 0) {
                hd.mx = px; hd.my = py; hd.mp = p
                segment(hd, px, py, p, px, py, p)
            } else {
                val nx = (hd.lx + px) / 2; val ny = (hd.ly + py) / 2; val np = (hd.lp + p) / 2
                curve(hd, hd.mx, hd.my, hd.mp, hd.lx, hd.ly, hd.lp, nx, ny, np)
                hd.mx = nx; hd.my = ny; hd.mp = np
            }
            hd.lx = px; hd.ly = py; hd.lp = p
            hd.n++
        }
        return flush()
    }

    fun finish(): Rect? {
        begin()
        for (hd in heads) if (hd.n > 1) segment(hd, hd.mx, hd.my, hd.mp, hd.lx, hd.ly, hd.lp)
        return flush()
    }

    private fun curve(hd: Head, x0: Float, y0: Float, p0: Float, cx: Float, cy: Float, cp: Float, x1: Float, y1: Float, p1: Float) {
        val len = hypot(cx - x0, cy - y0) + hypot(x1 - cx, y1 - cy)
        val n = ceil(len / max(2f, size * .08f)).toInt().coerceIn(1, 48)
        var ax = x0; var ay = y0; var ap = p0
        for (i in 1..n) {
            val t = i / n.toFloat(); val u = 1 - t
            val bx = u * u * x0 + 2 * u * t * cx + t * t * x1
            val by = u * u * y0 + 2 * u * t * cy + t * t * y1
            val bp = u * u * p0 + 2 * u * t * cp + t * t * p1
            segment(hd, ax, ay, ap, bx, by, bp)
            ax = bx; ay = by; ap = bp
        }
    }

    private fun line(ax: Float, ay: Float, bx: Float, by: Float, width: Float) {
        paint.strokeWidth = width
        if (ax == bx && ay == by) canvas.drawPoint(ax, ay, paint) else canvas.drawLine(ax, ay, bx, by, paint)
        touch(ax, ay, width / 2); touch(bx, by, width / 2)
    }

    private fun segment(hd: Head, ax: Float, ay: Float, ap: Float, bx: Float, by: Float, bp: Float) {
        val p = (ap + bp) / 2
        val len = hypot(bx - ax, by - ay)
        when (tool) {
            Tool.PENCIL -> line(ax, ay, bx, by, size * (.55f + .8f * p))
            Tool.FINELINER -> line(ax, ay, bx, by, size)
            Tool.FELT -> line(ax, ay, bx, by, size * (.88f + .24f * p))
            Tool.BRUSH -> line(ax, ay, bx, by, size * (.06f + 1.1f * p.pow(1.35f)))
            Tool.CRAYON -> line(ax, ay, bx, by, size * (.8f + .4f * p))
            Tool.ERASER -> line(ax, ay, bx, by, size * (.75f + .5f * p))
            Tool.RAINBOW -> {
                paint.color = Color.HSVToColor(floatArrayOf((hd.dist * .35f) % 360f, .72f, .98f))
                line(ax, ay, bx, by, size * (.8f + .4f * p))
            }
            Tool.WATER -> {
                val gap = size * .07f
                var at = if (hd.n == 0) 0f else gap - hd.carry
                while (at <= len) {
                    val t = if (len == 0f) 0f else at / len
                    val x = ax + (bx - ax) * t; val y = ay + (by - ay) * t
                    val r = size * (.36f + .28f * p)
                    canvas.drawBitmap(softDab, null, RectF(x - r, y - r, x + r, y + r), paint)
                    touch(x, y, r)
                    at += gap
                }
                hd.carry = (len + hd.carry) % gap
            }
            Tool.SPRAY -> {
                val n = if (len == 0f) 30 else ceil(len / size * maxOf(190f, size * 1.1f)).toInt().coerceAtLeast(3)
                repeat(n) {
                    val t = hd.rnd.nextFloat()
                    val a = hd.rnd.nextFloat() * 2 * PI
                    val r = size / 2 * (hd.rnd.nextFloat().pow(.75f)) * (.7f + .3f * p)
                    val x = (ax + (bx - ax) * t + cos(a) * r).toFloat(); val y = (ay + (by - ay) * t + sin(a) * r).toFloat()
                    val dot = 1.1f + hd.rnd.nextFloat() * size * .011f
                    paint.alpha = 130 + hd.rnd.nextInt(126)
                    canvas.drawCircle(x, y, dot, paint)
                }
                touch(ax, ay, size / 2 + 6); touch(bx, by, size / 2 + 6)
            }
            Tool.MARKER, Tool.CALLIGRAPHY -> {
                val k = if (tool == Tool.CALLIGRAPHY) .55f + .7f * p else 1f
                val x = nx * k; val y = ny * k
                nib.rewind()
                nib.moveTo(ax - x, ay - y); nib.lineTo(ax + x, ay + y); nib.lineTo(bx + x, by + y); nib.lineTo(bx - x, by - y); nib.close()
                paint.strokeWidth = size * if (tool == Tool.MARKER) .2f else .1f
                canvas.drawPath(nib, paint)
                touch(ax, ay, size * .85f); touch(bx, by, size * .85f)
            }
            else -> Unit
        }
        hd.dist += len
    }

    /** Legt den bisherigen Strich im Bereich [r] auf [c]. */
    fun composite(c: Canvas, stroke: Bitmap, r: Rect) {
        if (texture == null) { c.drawBitmap(stroke, r, r, blendPaint); return }
        val rf = RectF(r)
        c.saveLayer(rf, blendPaint)
        c.drawBitmap(stroke, r, r, null)
        c.drawRect(rf, texture)
        c.restore()
    }
}
