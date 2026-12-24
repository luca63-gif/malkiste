package de.malkiste.app.ui

import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Eine Fläche, die sich mit zwei Fingern zoomen lässt. Koordinaten gelten im Fenster. */
interface ZoomTarget {
    fun zoomStart(x: Float, y: Float, dist: Float)
    fun zoomMove(x: Float, y: Float, dist: Float)
    /** [undo]: Es war doch der Handballen, die Ansicht springt zurück. */
    fun zoomEnd(undo: Boolean)
}

/**
 * Alle Berührungen der App laufen zuerst hier durch. Bedient und gemalt wird nur mit dem Stift, er kommt immer
 * allein an, auch wenn die Hand aufliegt. Finger können nur eines: mit zwei Fingern zoomen.
 */
class PenGate(metrics: DisplayMetrics, private val forward: (MotionEvent) -> Unit) {
    companion object {
        /** Nach dem Öffnen eines Menüs so lange nichts annehmen, sonst trifft ein Doppeltipp schon das Neue. */
        private const val QUIET = 400L
        /** Setzt der Stift so schnell an derselben Stelle wieder auf, war es ein Prellen. */
        private const val BOUNCE = 120L
        /** So lange nach dem Stift gelten Finger als aufgelegte Hand. */
        private const val HAND = 600L

        private var quietUntil = 0L
        private var onCanvas = false
        var target: ZoomTarget? = null

        /** Ein Menü oder eine neue Seite ist aufgegangen. */
        fun opened() { quietUntil = SystemClock.uptimeMillis() + QUIET }
        /** Dieser Strich landet auf der Zeichenfläche, dort darf man beliebig schnell neu ansetzen. */
        fun canvas() { onCanvas = true }
    }

    private val dp = metrics.density
    private val palm = metrics.xdpi * 1.1f

    // Stift
    private var pen = -1
    private var penAt = 0L
    private var swallow = false
    private var seen = -10_000L
    private var upAt = -10_000L
    private var upX = 0f
    private var upY = 0f

    // Finger
    private var dead = true
    private var zooming = false
    private var dist0 = 0f

    private fun MotionEvent.isPen(i: Int) = getToolType(i).let { it != MotionEvent.TOOL_TYPE_FINGER && it != 5 /* Handballen */ }

    /** Der Stift schwebt über dem Bildschirm: gleich wird gemalt. */
    fun hover(e: MotionEvent) { if (e.pointerCount > 0 && e.isPen(0)) seen = e.eventTime }

    fun touch(e: MotionEvent) {
        val a = e.actionMasked; val i = e.actionIndex
        if (a == MotionEvent.ACTION_DOWN) { if (pen >= 0) pen = -1; dead = false; zooming = false }
        if (pen < 0) {
            if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) && e.isPen(i)) {
                stopZoom(true)
                pen = e.getPointerId(i); penAt = e.eventTime
                val again = !onCanvas && e.eventTime - upAt < BOUNCE && hypot(e.getX(i) - upX, e.getY(i) - upY) < 30 * dp
                swallow = e.eventTime < quietUntil || again
                if (!swallow) { onCanvas = false; send(e, i, MotionEvent.ACTION_DOWN) }
            } else fingers(e)
            return
        }
        seen = e.eventTime
        val p = e.findPointerIndex(pen)
        when {
            a == MotionEvent.ACTION_CANCEL || p < 0 -> { if (!swallow && p >= 0) send(e, p, MotionEvent.ACTION_CANCEL); pen = -1; dead = true }
            a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP && i == p -> {
                if (!swallow) send(e, p, MotionEvent.ACTION_UP)
                upAt = e.eventTime; upX = e.getX(p); upY = e.getY(p); pen = -1; dead = true
            }
            a == MotionEvent.ACTION_MOVE && !swallow -> send(e, p, a)
        }
    }

    /** Gibt nur den Zeiger [p] weiter, ohne die aufgelegte Hand. */
    private fun send(e: MotionEvent, p: Int, action: Int) {
        if (e.pointerCount == 1) { forward(e); return }
        val props = arrayOf(PointerProperties().also { e.getPointerProperties(p, it) })
        fun at(k: Int) = arrayOf(PointerCoords().also { if (k < e.historySize) e.getHistoricalPointerCoords(p, k, it) else e.getPointerCoords(p, it) })
        fun time(k: Int) = if (k < e.historySize) e.getHistoricalEventTime(k) else e.eventTime
        val n = MotionEvent.obtain(penAt, time(0), action, 1, props, at(0), e.metaState, e.buttonState, e.xPrecision, e.yPrecision, e.deviceId, e.edgeFlags, e.source, e.flags)
        for (k in 1..e.historySize) n.addBatch(time(k), at(k), e.metaState)
        forward(n)
        n.recycle()
    }

    private fun fingers(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN ->
                if (e.pointerCount == 2 && !dead) dist0 = dist(e)
                else { stopZoom(false); dead = true }
            MotionEvent.ACTION_MOVE -> if (!dead && e.pointerCount == 2) {
                if (zooming) target?.zoomMove(midX(e), midY(e), dist(e))
                else if ((0..1).any { e.getToolType(it) != MotionEvent.TOOL_TYPE_FINGER || e.getTouchMajor(it) > palm } || e.eventTime - seen < HAND) dead = true
                // Erst wenn sich die Finger wirklich auseinander oder zusammen bewegen, ist es Zoomen
                else if (abs(dist(e) - dist0) > 30 * dp) { zooming = true; target?.zoomStart(midX(e), midY(e), dist(e)) }
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { stopZoom(e.actionMasked == MotionEvent.ACTION_CANCEL); dead = true }
        }
    }

    private fun stopZoom(undo: Boolean) { if (zooming) { zooming = false; target?.zoomEnd(undo) } }
    private fun midX(e: MotionEvent) = (e.getX(0) + e.getX(1)) / 2
    private fun midY(e: MotionEvent) = (e.getY(0) + e.getY(1)) / 2
    private fun dist(e: MotionEvent) = max(1f, hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)))
}
