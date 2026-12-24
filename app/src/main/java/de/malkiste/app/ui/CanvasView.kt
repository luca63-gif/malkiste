package de.malkiste.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Schwebender Text, der noch verschoben werden kann. */
class Placing(val text: String, var x: Float, var y: Float)

/**
 * Zeigt ein [PaintDoc] und nimmt Stift und Finger entgegen. Das Bild ist in Kacheln zerlegt, damit beim Malen
 * nur die kleine veränderte Stelle neu an die Grafikkarte geht.
 */
class CanvasView(ctx: Context) : View(ctx) {
    interface Host {
        val tool: Tool
        val color: Int
        val toolSize: Float
        val symmetry: Symmetry
        val snapping: Boolean
        val stylusOnly: Boolean
        val placing: Placing?
        fun stylusSeen()
        fun fingerIgnored()
        fun tap(tool: Tool, x: Float, y: Float)
        fun pen(x: Float, y: Float, down: Boolean)
        fun zoomed(on: Boolean)
    }

    private class Tile(val x: Int, val y: Int, w: Int, h: Int) {
        val bmp: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val dirty = Rect(x, y, x + w, y + h)
        val area = Rect(dirty)
    }

    var host: Host? = null
    var doc: PaintDoc? = null
        set(d) {
            field?.onDirty = {}
            field = d
            tiles = if (d == null) emptyList() else buildList {
                for (y in 0 until d.h step TILE) for (x in 0 until d.w step TILE) add(Tile(x, y, min(TILE, d.w - x), min(TILE, d.h - y)))
            }
            d?.onDirty = ::mark
            fit()
            invalidate()
        }
    var backdrop = 0
        set(v) { field = v; invalidate() }

    private var tiles = emptyList<Tile>()
    private val dp = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    // Ansicht: Bildschirm = Bild * s + (tx, ty)
    private var s = 1f
    private var tx = 0f
    private var ty = 0f
    private var home = 1f

    private enum class Mode { IDLE, DRAW, SNAPPED, TAP, PLACE, PINCH, IGNORE }
    private var mode = Mode.IDLE
    private var pointer = -1
    private var stylus = false
    private var downAt = 0L
    private val down = PointF()
    private val last = PointF()
    private var lastTime = 0L
    private var travelled = 0f
    private var pressure = .3f
    private val still = PointF()
    private val hover = PointF(-1f, -1f)
    private var pinchDist = 0f
    private val pinchMid = PointF()

    init { isHapticFeedbackEnabled = true }

    private fun mark(r: Rect) {
        for (t in tiles) {
            val c = Rect(r)
            if (c.intersect(t.area)) t.dirty.union(c)
        }
        postInvalidateOnAnimation()
    }

    // ---------- Ansicht ----------

    private fun fit() {
        val d = doc ?: return
        if (width == 0) return
        val a = width / d.w.toFloat(); val b = height / d.h.toFloat()
        // Passt das Blatt (fast) genau, füllt es den ganzen Bildschirm
        home = if (max(a, b) / min(a, b) < 1.03f) max(a, b) else min(a, b)
        s = home; tx = (width - d.w * s) / 2; ty = (height - d.h * s) / 2
        host?.zoomed(false)
    }

    fun resetZoom() {
        val d = doc ?: return
        val s0 = s; val x0 = tx; val y0 = ty
        val x1 = (width - d.w * home) / 2; val y1 = (height - d.h * home) / 2
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            addUpdateListener { val t = it.animatedFraction; s = s0 + (home - s0) * t; tx = x0 + (x1 - x0) * t; ty = y0 + (y1 - y0) * t; invalidate() }
            start()
        }
        host?.zoomed(false)
    }

    private fun clampView() {
        val d = doc ?: return
        val mx = width * .3f; val my = height * .3f
        val cw = d.w * s; val ch = d.h * s
        tx = tx.coerceIn(min(width - cw - mx, mx), max(width - cw - mx, mx))
        ty = ty.coerceIn(min(height - ch - my, my), max(height - ch - my, my))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        fit()
        // Sonst fängt die Zurück-Geste Striche am Bildschirmrand ab
        systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
    }

    fun toDocX(x: Float) = (x - tx) / s
    fun toDocY(y: Float) = (y - ty) / s
    val scale get() = s

    // ---------- Zeichnen ----------

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * dp; color = 0x8800858A.toInt(); pathEffect = DashPathEffect(floatArrayOf(8 * dp, 8 * dp), 0f) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * dp }
    private val box = Paint(guide)

    override fun onDraw(c: Canvas) {
        c.drawColor(backdrop)
        val d = doc ?: return
        for (t in tiles) if (!t.dirty.isEmpty) {
            t.canvas.save()
            t.canvas.translate(-t.x.toFloat(), -t.y.toFloat())
            t.canvas.clipRect(t.dirty)
            d.compose(t.canvas, t.dirty)
            t.canvas.restore()
            t.dirty.setEmpty()
        }
        c.save()
        c.translate(tx, ty); c.scale(s, s)
        for (t in tiles) c.drawBitmap(t.bmp, null, t.area, bmpPaint)
        c.restore()

        val h = host ?: return
        val cx = d.w / 2f * s + tx; val cy = d.h / 2f * s + ty
        when (h.symmetry) {
            Symmetry.OFF -> Unit
            Symmetry.MIRROR -> c.drawLine(cx, ty, cx, ty + d.h * s, guide)
            Symmetry.FOUR -> { c.drawLine(cx, ty, cx, ty + d.h * s, guide); c.drawLine(tx, cy, tx + d.w * s, cy, guide) }
            Symmetry.MANDALA -> for (i in 0 until 6) {
                val a = i * PI / 6 + PI / 2; val l = hypot(d.w * s, d.h * s) / 2
                c.save(); c.clipRect(tx, ty, tx + d.w * s, ty + d.h * s)
                c.drawLine((cx - cos(a) * l).toFloat(), (cy - sin(a) * l).toFloat(), (cx + cos(a) * l).toFloat(), (cy + sin(a) * l).toFloat(), guide)
                c.restore()
            }
        }
        h.placing?.let { p ->
            val paint = PaintDoc.textPaint(h.toolSize * s, h.color)
            val x = p.x * s + tx; val y = p.y * s + ty
            PaintDoc.drawText(c, p.text, x, y, paint)
            val bw = paint.measureText(p.text) / 2 + 14 * dp; val bh = paint.textSize * .65f + 6 * dp
            c.drawRoundRect(RectF(x - bw, y - bh, x + bw, y + bh), 12 * dp, 12 * dp, box)
        }
        if (hover.x >= 0 && mode == Mode.IDLE && h.tool.draws) {
            val r = h.toolSize * s / 2
            ring.color = 0x99FFFFFF.toInt(); c.drawCircle(hover.x, hover.y, r + 1.5f * dp, ring)
            ring.color = 0x99000000.toInt(); c.drawCircle(hover.x, hover.y, r, ring)
        }
    }

    // ---------- Eingabe ----------

    private val holdStill = Runnable {
        if (mode == Mode.DRAW && host?.snapping == true && travelled > 60 * dp && doc?.snap() == true) {
            mode = Mode.SNAPPED
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /** Die Sprühdose sprüht weiter, solange man sie hält. */
    private val keepSpraying = object : Runnable {
        override fun run() {
            if (mode != Mode.DRAW || host?.tool != Tool.SPRAY) return
            if (SystemClock.uptimeMillis() - lastTime > 40) doc?.add(toDocX(last.x), toDocY(last.y), pressure)
            postDelayed(this, 40)
        }
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT || !e.isPen(0)) hover.set(-1f, -1f) else hover.set(e.x, e.y)
        invalidate()
        return true
    }

    private fun MotionEvent.isPen(i: Int) = getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || getToolType(i) == MotionEvent.TOOL_TYPE_ERASER

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val h = host ?: return false
        val d = doc ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(e)
                stylus = e.isPen(0)
                hover.set(-1f, -1f)
                if (stylus) h.stylusSeen()
                pointer = e.getPointerId(0)
                downAt = e.eventTime
                down.set(e.x, e.y); last.set(e.x, e.y); still.set(e.x, e.y); lastTime = e.eventTime
                travelled = 0f
                val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                val tool = if (e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) Tool.ERASER else h.tool
                mode = when {
                    h.placing != null -> Mode.PLACE
                    finger && h.stylusOnly && tool != Tool.PIPETTE -> Mode.IGNORE
                    d.busy -> Mode.IGNORE
                    tool.draws -> {
                        pressure = if (stylus) penPressure(e.pressure) else .3f
                        d.begin(Op.Stroke(d.active, tool, h.color, h.toolSize, h.symmetry, SystemClock.elapsedRealtimeNanos()))
                        d.add(toDocX(e.x), toDocY(e.y), pressure)
                        h.pen(e.x, e.y, true)
                        if (tool == Tool.SPRAY) postDelayed(keepSpraying, 60)
                        Mode.DRAW
                    }
                    else -> Mode.TAP
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> when (mode) {
                // Zweiter Finger kurz nach dem ersten: Zoomen gemeint, nicht Malen
                Mode.DRAW -> if (!stylus) {
                    if (e.eventTime - downAt < 350 || travelled < 40 * dp) { d.cancel(); stopHolding(); h.pen(0f, 0f, false); startPinch(e) }
                }
                Mode.IDLE, Mode.IGNORE, Mode.TAP -> if (!e.isPen(e.actionIndex)) startPinch(e)
                else -> Unit
            }
            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.DRAW -> {
                    val i = e.findPointerIndex(pointer)
                    if (i >= 0) {
                        for (k in 0 until e.historySize) move(e.getHistoricalX(i, k), e.getHistoricalY(i, k), e.getHistoricalPressure(i, k), e.getHistoricalEventTime(k))
                        move(e.getX(i), e.getY(i), e.getPressure(i), e.eventTime)
                        h.pen(last.x, last.y, true)
                    }
                }
                Mode.PLACE -> h.placing?.let { p ->
                    p.x += (e.x - last.x) / s; p.y += (e.y - last.y) / s
                    last.set(e.x, e.y); invalidate()
                }
                Mode.PINCH -> if (e.pointerCount >= 2) pinch(e)
                else -> Unit
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == Mode.PINCH) { if (e.pointerCount <= 2) endPinch() }
                else if (mode == Mode.DRAW && e.getPointerId(e.actionIndex) == pointer) { finish(d, cancelled(e)); mode = Mode.IGNORE }
            }
            MotionEvent.ACTION_UP -> {
                when (mode) {
                    Mode.DRAW, Mode.SNAPPED -> finish(d, cancelled(e))
                    Mode.TAP -> if (!cancelled(e)) {
                        val near = hypot(e.x - down.x, e.y - down.y) < slop * 3
                        h.tap(h.tool, toDocX(if (near) down.x else e.x), toDocY(if (near) down.y else e.y))
                    }
                    Mode.IGNORE -> if (h.stylusOnly && !stylus && e.eventTime - downAt > 60) h.fingerIgnored()
                    Mode.PINCH -> endPinch()
                    else -> Unit
                }
                mode = Mode.IDLE
            }
            MotionEvent.ACTION_CANCEL -> { stopHolding(); d.cancel(); h.pen(0f, 0f, false); mode = Mode.IDLE }
        }
        return true
    }

    private fun cancelled(e: MotionEvent) = Build.VERSION.SDK_INT >= 33 && e.flags and MotionEvent.FLAG_CANCELED != 0

    private fun stopHolding() { removeCallbacks(holdStill); removeCallbacks(keepSpraying) }

    private fun finish(d: PaintDoc, discard: Boolean) {
        stopHolding()
        if (discard) d.cancel() else d.end()
        host?.pen(0f, 0f, false)
    }

    private fun penPressure(p: Float) = p.coerceIn(0f, 1f).pow(.75f).coerceIn(.02f, 1f)

    private fun move(x: Float, y: Float, rawPressure: Float, time: Long) {
        val dist = hypot(x - last.x, y - last.y)
        if (dist < 1.2f) return
        // Ohne echten Druck (Finger) macht schnelles Malen den Strich dünner, langsames dicker
        pressure = if (stylus) penPressure(rawPressure) else {
            val speed = dist / dp / max(1L, time - lastTime)
            pressure + ((.95f - speed * .16f).coerceIn(.45f, .85f) - pressure) * .16f
        }
        travelled += dist
        last.set(x, y); lastTime = time
        doc?.add(toDocX(x), toDocY(y), pressure)
        if (hypot(x - still.x, y - still.y) > 7 * dp) {
            still.set(x, y)
            removeCallbacks(holdStill)
            if (host?.snapping == true && host?.tool != Tool.ERASER && host?.tool != Tool.SPRAY) postDelayed(holdStill, 550)
        }
    }

    private fun startPinch(e: MotionEvent) {
        mode = Mode.PINCH
        measure(e)
    }

    private fun measure(e: MotionEvent) {
        pinchMid.set((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2)
        pinchDist = max(1f, hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)))
    }

    private fun pinch(e: MotionEvent) {
        val ox = pinchMid.x; val oy = pinchMid.y; val od = pinchDist
        measure(e)
        val to = (s * pinchDist / od).coerceIn(home * .8f, home * 10f)
        val k = to / s
        tx = pinchMid.x - (ox - tx) * k
        ty = pinchMid.y - (oy - ty) * k
        s = to
        clampView()
        host?.zoomed(true)
        invalidate()
    }

    private fun endPinch() {
        mode = Mode.IGNORE
        val d = doc ?: return
        val moved = abs(tx - (width - d.w * home) / 2) > 24 * dp || abs(ty - (height - d.h * home) / 2) > 24 * dp
        if (s < home * 1.05f && (!moved || s < home * .97f)) resetZoom()
    }

    companion object { private const val TILE = 256 }
}
