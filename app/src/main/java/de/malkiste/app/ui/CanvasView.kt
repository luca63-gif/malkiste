package de.malkiste.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import de.malkiste.app.engine.Floating
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Points
import de.malkiste.app.engine.Ruler
import de.malkiste.app.engine.ShapeSnap
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import de.malkiste.app.engine.settle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Zeigt ein [PaintDoc] und nimmt Stift und Finger entgegen. Das Bild ist in Kacheln zerlegt, damit beim Malen
 * nur die kleine veränderte Stelle neu an die Grafikkarte geht.
 */
class CanvasView(ctx: Context) : View(ctx) {
    interface Host {
        val tool: Tool
        val color: Int
        val toolSize: Float
        val eraserSize: Float
        val symmetry: Symmetry
        val snapping: Boolean
        val stylusOnly: Boolean
        val floating: Floating?
        val ruler: Ruler?
        fun stylusSeen()
        fun fingerIgnored()
        fun tap(tool: Tool, x: Float, y: Float)
        /** Neben das schwebende Teil getippt. */
        fun outside(x: Float, y: Float)
        fun lasso(p: Points)
        fun strokeStarted(tool: Tool)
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

    private enum class Mode { IDLE, DRAW, SNAPPED, TAP, MOVE, TURN, OUTSIDE, TWIST, LASSO, RULER_MOVE, RULER_TURN, RULER_TWIST, PINCH, IGNORE }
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

    /** Lasso in Blattpunkten. */
    private var loop: Points? = null
    /** Kante des Lineals, an der gerade gemalt wird. */
    private var edge = 0
    private var edgeOff = 0f
    // Ausgangswerte beim Drehen und Ziehen
    private var size0 = 1f
    private var rot0 = 0f
    private var dist0 = 1f
    private var angle0 = 0f
    private var adjusting = false
    private var erasing = false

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
        h.ruler?.let { drawRuler(c, it) }
        h.floating?.let { f ->
            c.save()
            c.translate(f.x * s + tx, f.y * s + ty); c.rotate(f.rot)
            c.save(); c.scale(s, s); f.draw(c, h.color); c.restore()
            val bw = f.halfW * s + 6 * dp; val bh = f.halfH * s + 6 * dp
            val area = RectF(-bw, -bh, bw, bh)
            c.drawRoundRect(area, 10 * dp, 10 * dp, lassoBack); c.drawRoundRect(area, 10 * dp, 10 * dp, lassoLine)
            for (i in 0 until 4) handle(c, if (i % 2 == 0) -bw else bw, if (i < 2) -bh else bh)
            c.restore()
        }
        loop?.let { l ->
            val p = Path()
            for (i in 0 until l.count) { val x = l.x(i) * s + tx; val y = l.y(i) * s + ty; if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
            c.drawPath(p, lassoBack); c.drawPath(p, lassoLine)
        }
        if (hover.x >= 0 && mode == Mode.IDLE && h.tool.draws) {
            val r = h.toolSize * s / 2
            ring.color = 0x99FFFFFF.toInt(); c.drawCircle(hover.x, hover.y, r + 1.5f * dp, ring)
            ring.color = 0x99000000.toInt(); c.drawCircle(hover.x, hover.y, r, ring)
        }
    }

    private val lassoBack = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f * dp; color = 0xCCFFFFFF.toInt(); strokeJoin = Paint.Join.ROUND }
    private val lassoLine = Paint(lassoBack).apply { strokeWidth = 2f * dp; color = 0xFF00858A.toInt(); pathEffect = DashPathEffect(floatArrayOf(9 * dp, 6 * dp), 0f) }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rulerText = PaintDoc.textPaint(17f * dp, 0xFF4A3A10.toInt())

    private fun handle(c: Canvas, x: Float, y: Float) {
        solid.color = 0x40000000; c.drawCircle(x, y + dp, 13 * dp, solid)
        solid.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, 12 * dp, solid)
        solid.color = 0xFF00858A.toInt(); c.drawCircle(x, y, 8 * dp, solid)
    }

    private fun drawRuler(c: Canvas, r: Ruler) {
        val l = r.halfL * s; val t = r.halfT * s
        c.save(); c.translate(r.x * s + tx, r.y * s + ty); c.rotate(r.angle)
        solid.color = 0xD9FFE08A.toInt(); c.drawRoundRect(RectF(-l, -t, l, t), 10 * dp, 10 * dp, solid)
        ring.color = 0xFF8A6A1E.toInt(); c.drawRoundRect(RectF(-l, -t, l, t), 10 * dp, 10 * dp, ring)
        val step = l / 50; var i = -48
        while (i <= 48) { val q = (if (i % 5 == 0) .42f else .24f) * t; c.drawLine(i * step, -t, i * step, -t + q, ring); c.drawLine(i * step, t, i * step, t - q, ring); i++ }
        for (k in intArrayOf(-1, 1)) handle(c, k * (l - 34 * dp), 0f)
        var a = Math.floorMod(-Math.round(r.angle), 180)
        if (a > 90) a = 180 - a
        PaintDoc.drawText(c, "$a°", 0f, 0f, rulerText)
        c.restore()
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
            if (SystemClock.uptimeMillis() - lastTime > 40) put(last.x, last.y)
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
                // Radiergummi-Ende oder gedrückte Stifttaste: solange radieren
                val rub = e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER || stylus && e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY) != 0
                val tool = if (rub && h.tool.draws) Tool.ERASER else h.tool
                val f = h.floating; val r = h.ruler
                val grab = if (f != null) grabFloating(f, e.x, e.y) else if (r != null) grabRuler(r, e.x, e.y) else null
                adjusting = false; edge = 0; erasing = tool == Tool.ERASER
                mode = when {
                    grab != null -> if (grab == Mode.OUTSIDE && finger && h.stylusOnly) Mode.IGNORE else grab
                    finger && h.stylusOnly && tool != Tool.PIPETTE -> Mode.IGNORE
                    d.busy -> Mode.IGNORE
                    tool == Tool.SELECT -> { loop = Points().apply { add(toDocX(e.x), toDocY(e.y), 1f) }; Mode.LASSO }
                    tool.draws -> {
                        pressure = if (stylus) penPressure(e.pressure) else .3f
                        val size = if (tool == h.tool) h.toolSize else h.eraserSize
                        if (r != null) { edgeOff = size / 2 * 1.05f; edge = r.edge(toDocX(e.x), toDocY(e.y), 34 * dp / s + size / 2) }
                        h.strokeStarted(tool)
                        d.begin(Op.Stroke(d.active, tool, h.color, size, h.symmetry, SystemClock.elapsedRealtimeNanos()))
                        put(e.x, e.y)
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
                Mode.LASSO -> if (!stylus) { loop = null; startPinch(e) }
                Mode.MOVE, Mode.TURN, Mode.OUTSIDE -> if (!stylus) { mode = Mode.TWIST; h.floating?.let { size0 = it.size; rot0 = it.rot }; measureTwist(e) }
                Mode.RULER_MOVE, Mode.RULER_TURN -> if (!stylus) { mode = Mode.RULER_TWIST; h.ruler?.let { rot0 = it.angle }; measureTwist(e) }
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
                Mode.SNAPPED -> { val i = e.findPointerIndex(pointer); if (i >= 0) adjust(d, e.getX(i), e.getY(i)) }
                Mode.LASSO -> loop?.let { l ->
                    for (k in 0 until e.historySize) l.add(toDocX(e.getHistoricalX(k)), toDocY(e.getHistoricalY(k)), 1f)
                    l.add(toDocX(e.x), toDocY(e.y), 1f)
                    travelled += hypot(e.x - last.x, e.y - last.y); last.set(e.x, e.y); invalidate()
                }
                Mode.MOVE -> h.floating?.let { f ->
                    f.x = (f.x + (e.x - last.x) / s).coerceIn(0f, d.w.toFloat()); f.y = (f.y + (e.y - last.y) / s).coerceIn(0f, d.h.toFloat())
                    last.set(e.x, e.y); invalidate()
                }
                Mode.TURN -> h.floating?.let { f ->
                    val dx = e.x - (f.x * s + tx); val dy = e.y - (f.y * s + ty)
                    f.size = f.limit(size0 * hypot(dx, dy) / dist0)
                    f.rot = settle(rot0 + degrees(dx, dy) - angle0, 45f, 4f)
                    invalidate()
                }
                Mode.TWIST -> if (e.pointerCount >= 2) h.floating?.let { f ->
                    val ox = pinchMid.x; val oy = pinchMid.y
                    measure(e)
                    f.x += (pinchMid.x - ox) / s; f.y += (pinchMid.y - oy) / s
                    f.size = f.limit(size0 * pinchDist / dist0)
                    f.rot = settle(rot0 + degrees(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)) - angle0, 45f, 4f)
                    invalidate()
                }
                Mode.RULER_MOVE -> h.ruler?.let { r -> r.x = (r.x + (e.x - last.x) / s).coerceIn(0f, d.w.toFloat()); r.y = (r.y + (e.y - last.y) / s).coerceIn(0f, d.h.toFloat()); last.set(e.x, e.y); invalidate() }
                Mode.RULER_TURN -> h.ruler?.let { r -> r.angle = settle(rot0 + degrees(e.x - (r.x * s + tx), e.y - (r.y * s + ty)) - angle0, 15f, 2f); invalidate() }
                Mode.RULER_TWIST -> if (e.pointerCount >= 2) h.ruler?.let { r ->
                    val ox = pinchMid.x; val oy = pinchMid.y
                    measure(e)
                    r.x += (pinchMid.x - ox) / s; r.y += (pinchMid.y - oy) / s
                    r.angle = settle(rot0 + degrees(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)) - angle0, 15f, 2f)
                    invalidate()
                }
                Mode.PINCH -> if (e.pointerCount >= 2) pinch(e)
                else -> Unit
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == Mode.PINCH) { if (e.pointerCount <= 2) endPinch() }
                else if (mode == Mode.TWIST || mode == Mode.RULER_TWIST) mode = Mode.IGNORE
                else if (mode == Mode.SNAPPED && e.getPointerId(e.actionIndex) == pointer) { finish(d, cancelled(e)); mode = Mode.IGNORE }
                else if (mode == Mode.DRAW && e.getPointerId(e.actionIndex) == pointer) { finish(d, cancelled(e)); mode = Mode.IGNORE }
            }
            MotionEvent.ACTION_UP -> {
                when (mode) {
                    Mode.DRAW, Mode.SNAPPED -> finish(d, cancelled(e))
                    Mode.TAP -> if (!cancelled(e)) {
                        val near = hypot(e.x - down.x, e.y - down.y) < slop * 3
                        h.tap(h.tool, toDocX(if (near) down.x else e.x), toDocY(if (near) down.y else e.y))
                    }
                    Mode.OUTSIDE -> if (!cancelled(e)) h.outside(toDocX(e.x), toDocY(e.y))
                    Mode.LASSO -> { val l = loop; loop = null; invalidate(); if (l != null && !cancelled(e)) { if (travelled < 24 * dp) h.tap(Tool.SELECT, toDocX(down.x), toDocY(down.y)) else h.lasso(l) } }
                    Mode.IGNORE -> if (h.floating == null && h.ruler == null && h.stylusOnly && !stylus && e.eventTime - downAt > 60) h.fingerIgnored()
                    Mode.PINCH -> endPinch()
                    else -> Unit
                }
                mode = Mode.IDLE
            }
            MotionEvent.ACTION_CANCEL -> { stopHolding(); loop = null; d.cancel(); h.pen(0f, 0f, false); mode = Mode.IDLE }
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
        put(x, y)
        if (hypot(x - still.x, y - still.y) > 7 * dp) {
            still.set(x, y)
            removeCallbacks(holdStill)
            if (edge == 0 && !erasing && host?.snapping == true && host?.tool != Tool.SPRAY) postDelayed(holdStill, 550)
        }
    }

    /** Gibt einen Punkt an den Strich weiter, am Lineal auf dessen Kante. */
    private fun put(x: Float, y: Float) {
        val r = host?.ruler
        if (edge != 0 && r != null) { val (px, py) = r.along(toDocX(x), toDocY(y), edge, edgeOff); doc?.add(px, py, pressure) }
        else doc?.add(toDocX(x), toDocY(y), pressure)
    }

    private fun degrees(dx: Float, dy: Float) = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()

    private fun grabFloating(f: Floating, x: Float, y: Float): Mode {
        val (u, v) = f.local(toDocX(x), toDocY(y))
        val bw = f.halfW + 6 * dp / s; val bh = f.halfH + 6 * dp / s
        val near = min(hypot(abs(u) - bw, abs(v) - bh) * s, 999f)
        // Bei sehr kleinen Teilen bleibt die Mitte zum Schieben frei
        val inside = abs(u) < bw && abs(v) < bh
        if (near < (if (inside) min(24 * dp, min(bw, bh) * s * .6f) else 30 * dp)) {
            val dx = x - (f.x * s + tx); val dy = y - (f.y * s + ty)
            size0 = f.size; rot0 = f.rot; dist0 = max(1f, hypot(dx, dy)); angle0 = degrees(dx, dy)
            return Mode.TURN
        }
        return if (abs(u) < bw + 10 * dp / s && abs(v) < bh + 10 * dp / s) Mode.MOVE else Mode.OUTSIDE
    }

    private fun grabRuler(r: Ruler, x: Float, y: Float): Mode? {
        val (u, v) = r.local(toDocX(x), toDocY(y))
        if (abs(u) > r.halfL || abs(v) > r.halfT) return null
        if (r.halfL - abs(u) < 70 * dp / s) { rot0 = r.angle; angle0 = degrees(x - (r.x * s + tx), y - (r.y * s + ty)); return Mode.RULER_TURN }
        return Mode.RULER_MOVE
    }

    /** Die erkannte Form folgt dem Stift: weiter weg macht sie größer, zur Seite dreht sie. */
    private fun adjust(d: PaintDoc, x: Float, y: Float) {
        val f = d.shape ?: return
        if (!adjusting) {
            if (hypot(x - last.x, y - last.y) < 14 * dp) return
            adjusting = true
            val dx = last.x - (f.cx * s + tx); val dy = last.y - (f.cy * s + ty)
            dist0 = max(30 * dp, hypot(dx, dy)); angle0 = degrees(dx, dy)
        }
        adjustTo.set(x, y)
        removeCallbacks(applyAdjust); postOnAnimation(applyAdjust)
    }

    private val adjustTo = PointF()
    private val applyAdjust = Runnable {
        val d = doc ?: return@Runnable; val f = d.shape ?: return@Runnable
        if (mode != Mode.SNAPPED) return@Runnable
        if (f.kind == ShapeSnap.Kind.LINE) d.redraw(f.lineTo(toDocX(adjustTo.x), toDocY(adjustTo.y)))
        else {
            val dx = adjustTo.x - (f.cx * s + tx); val dy = adjustTo.y - (f.cy * s + ty)
            d.redraw(f.points((hypot(dx, dy) / dist0).coerceIn(.1f, 8f), Math.toRadians(settle(degrees(dx, dy) - angle0, 45f, 7f).toDouble()).toFloat()))
        }
    }

    private fun measureTwist(e: MotionEvent) { measure(e); dist0 = pinchDist; angle0 = degrees(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)) }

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
