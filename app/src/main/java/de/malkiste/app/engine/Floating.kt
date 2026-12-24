package de.malkiste.app.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/** Ein Sticker, Text oder ausgeschnittenes Stück, das noch über dem Blatt schwebt. */
class Floating(val kind: Kind, val name: String, val clip: Bitmap?, var x: Float, var y: Float, var size: Float, var rot: Float = 0f, val lifted: Boolean = false) {
    enum class Kind { STICKER, TEXT, CLIP }

    private val textPaint = PaintDoc.textPaint(100f, 0)
    private val textWidth = if (kind == Kind.TEXT) textPaint.measureText(name) / 100f else 0f
    /** Wie viele Kopien schon eingesetzt wurden. */
    var copies = 0

    val halfW get() = when (kind) { Kind.STICKER -> size / 2; Kind.TEXT -> textWidth * size / 2 + size * .2f; Kind.CLIP -> clip!!.width * size / 2 }
    val halfH get() = when (kind) { Kind.STICKER -> size / 2; Kind.TEXT -> size * .7f; Kind.CLIP -> clip!!.height * size / 2 }

    fun limit(v: Float) = when (kind) {
        Kind.STICKER -> v.coerceIn(40f, 1400f)
        Kind.TEXT -> v.coerceIn(24f, 700f)
        Kind.CLIP -> { val big = maxOf(clip!!.width, clip.height); v.coerceIn(24f / big, 3000f / big) }
    }

    /** Zeichnet mittig um den Nullpunkt, noch ohne Drehung. */
    fun draw(c: Canvas, color: Int) {
        when (kind) {
            Kind.STICKER -> Art.sticker(name).draw(c, 0f, 0f, size)
            Kind.TEXT -> PaintDoc.drawText(c, name, 0f, 0f, textPaint.apply { textSize = size; this.color = color })
            Kind.CLIP -> { c.save(); c.scale(size, size); c.drawBitmap(clip!!, -clip.width / 2f, -clip.height / 2f, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore() }
        }
    }

    /** Blattpunkt in die gedrehten eigenen Koordinaten. */
    fun local(px: Float, py: Float): Pair<Float, Float> {
        val a = Math.toRadians(-rot.toDouble()); val dx = px - x; val dy = py - y
        return (dx * cos(a) - dy * sin(a)).toFloat() to (dx * sin(a) + dy * cos(a)).toFloat()
    }
}

/** Lineal auf dem Blatt. Alle Maße in Blattpunkten. */
class Ruler(var x: Float, var y: Float, var angle: Float, val halfL: Float, val halfT: Float) {
    fun local(px: Float, py: Float): Pair<Float, Float> {
        val a = Math.toRadians(-angle.toDouble()); val dx = px - x; val dy = py - y
        return (dx * cos(a) - dy * sin(a)).toFloat() to (dx * sin(a) + dy * cos(a)).toFloat()
    }

    fun world(u: Float, v: Float): Pair<Float, Float> {
        val a = Math.toRadians(angle.toDouble())
        return (x + u * cos(a) - v * sin(a)).toFloat() to (y + u * sin(a) + v * cos(a)).toFloat()
    }

    /** Welche Kante gemeint ist: 1 oben, -1 unten, 0 keine. [reach] ist der Fangbereich neben der Kante. */
    fun edge(px: Float, py: Float, reach: Float): Int {
        val (u, v) = local(px, py)
        return if (abs(u) > halfL || abs(v) < halfT || abs(v) > halfT + reach) 0 else if (v > 0) 1 else -1
    }

    /** Punkt auf der Kante, um [off] nach außen versetzt. */
    fun along(px: Float, py: Float, side: Int, off: Float): Pair<Float, Float> = world(local(px, py).first.coerceIn(-halfL, halfL), side * (halfT + off))
}

/** Rastet nahe an Vielfachen von [step] ein. */
fun settle(a: Float, step: Float, within: Float): Float { val g = round(a / step) * step; return if (abs(a - g) < within) g else a }

fun distance(ax: Float, ay: Float, bx: Float, by: Float) = hypot(ax - bx, ay - by)
