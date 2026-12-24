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
 * Alle Berührungen der App laufen zuerst hier durch. Der Stift kommt immer allein an, auch wenn die Hand aufliegt.
 * Ein einzelner Finger bedient Knöpfe und Menüs, die Zeichenflächen beachten ihn nicht. Zwei Finger zoomen.
 */
class PenGate(metrics: DisplayMetrics, private val forward: (MotionEvent) -> Unit) {
    companion object {
        /** Nach dem Öffnen eines Menüs zählt ein zweiter Kontakt an derselben Stelle so lange nicht. */
        private const val QUIET = 400L
        /** Auf einer Auswahlseite zählt so lange gar kein Tipp, damit nicht gleich die erste Vorlage aufgeht. */
        private const val SHELF = 800L
        /** Und so lange keiner an der Stelle, an der gerade noch der Knopf im Menü war. */
        private const val SHELF_NEAR = 1500L
        /** Setzt der Stift so schnell an derselben Stelle wieder auf, war es ein Prellen. */
        private const val BOUNCE = 120L
        /** So lange nach dem Stift gelten Finger als aufgelegte Hand. */
        private const val HAND = 800L

        private var openedAt = -10_000L
        private var shelf = false
        private var onCanvas = false
        var target: ZoomTarget? = null

        /** Ein Menü oder eine neue Seite ist aufgegangen. */
        fun opened(shelf: Boolean = false) { openedAt = SystemClock.uptimeMillis(); this.shelf = shelf }
        /** Dieser Strich landet auf der Zeichenfläche, dort darf man beliebig schnell neu ansetzen. */
        fun canvas() { onCanvas = true }

        fun finger(e: MotionEvent) = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
    }

    private val dp = metrics.density
    private val palm = metrics.xdpi * 1.1f

    // Der Zeiger, der gerade durchgelassen wird
    private var id = -1
    private var device = 0
    private var pen = false
    private var startAt = 0L
    private var swallow = false

    private var penAt = -10_000L
    private var upAt = -10_000L
    private var upX = 0f
    private var upY = 0f

    // Zwei Finger
    private var dead = true
    private var zooming = false
    private var dist0 = 0f

    private fun MotionEvent.isPen(i: Int) = getToolType(i).let { it != MotionEvent.TOOL_TYPE_FINGER && it != 5 /* Handballen */ }
    private fun MotionEvent.penIndex() = (0 until pointerCount).firstOrNull { isPen(it) } ?: -1

    /** Der Stift schwebt über dem Bildschirm: gleich wird gemalt. */
    fun hover(e: MotionEvent) { if (e.pointerCount > 0 && e.isPen(0)) penAt = e.eventTime }

    fun touch(e: MotionEvent) {
        val a = e.actionMasked; val i = e.actionIndex
        if (id >= 0 && pen) {
            // Solange der Stift aufliegt, ist alles andere die Hand, auch wenn sie als eigenes Gerät gemeldet wird
            if (e.deviceId != device && e.penIndex() < 0) return
            if (a == MotionEvent.ACTION_DOWN) { if (!swallow) abort(e.eventTime); id = -1 }
            else { follow(e, a, i); return }
        }
        if (a == MotionEvent.ACTION_DOWN) { if (id >= 0 && !swallow) abort(e.eventTime); id = -1; dead = false; zooming = false }

        // Manche Tablets melden den Stift im ersten Augenblick noch als Finger
        val p = e.penIndex()
        val lifts = (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) && i == p || a == MotionEvent.ACTION_CANCEL
        if (p >= 0 && !lifts) {
            stopZoom(true)
            val same = id >= 0 && id == e.getPointerId(p)
            if (same && swallow) { pen = true; return }
            if (id >= 0 && !swallow) abort(e.eventTime)
            start(e, p, true)
            return
        }
        when {
            id >= 0 && e.pointerCount == 1 -> if (e.getTouchMajor(0) > palm) { if (!swallow) abort(e.eventTime); id = -1; dead = true } else follow(e, a, i)
            id >= 0 -> { if (!swallow) abort(e.eventTime); id = -1; fingers(e) }
            a == MotionEvent.ACTION_DOWN -> if (e.eventTime - penAt < HAND || !e.isFinger(0)) dead = true else start(e, 0, false)
            else -> fingers(e)
        }
    }

    private fun MotionEvent.isFinger(i: Int) = getToolType(i) == MotionEvent.TOOL_TYPE_FINGER && getTouchMajor(i) <= palm

    private fun start(e: MotionEvent, p: Int, isPen: Boolean) {
        id = e.getPointerId(p); device = e.deviceId; pen = isPen; startAt = e.eventTime
        if (isPen) penAt = e.eventTime
        val near = hypot(e.getX(p) - upX, e.getY(p) - upY) < 48 * dp
        val since = e.eventTime - upAt
        val open = e.eventTime - max(openedAt, 0L)
        val quiet = if (shelf) open < if (near) SHELF_NEAR else SHELF else (near || !isPen) && open < QUIET
        swallow = !onCanvas && near && since < BOUNCE || quiet
        if (!swallow) { onCanvas = false; send(e, p, MotionEvent.ACTION_DOWN) }
    }

    /** Verfolgt den durchgelassenen Zeiger bis zum Abheben. */
    private fun follow(e: MotionEvent, a: Int, i: Int) {
        if (pen) penAt = e.eventTime
        val p = e.findPointerIndex(id)
        when {
            a == MotionEvent.ACTION_CANCEL || p < 0 -> { if (!swallow) abort(e.eventTime); id = -1; dead = true }
            a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP && i == p -> {
                val palmed = !pen && e.flags and MotionEvent.FLAG_CANCELED != 0
                lastX = e.getX(p); lastY = e.getY(p)
                if (!swallow) { if (palmed) abort(e.eventTime) else send(e, p, MotionEvent.ACTION_UP) }
                upAt = e.eventTime; upX = lastX; upY = lastY
                // Ging das Menü schon beim Gedrückthalten auf, zählt die Ruhezeit ab dem Abheben
                if (openedAt in startAt..e.eventTime) openedAt = e.eventTime
                id = -1; dead = true
            }
            a == MotionEvent.ACTION_MOVE && !swallow -> send(e, p, a)
        }
    }

    private var lastX = 0f
    private var lastY = 0f

    /** Bricht die laufende Berührung ab, damit kein Knopf gedrückt hängen bleibt. */
    private fun abort(time: Long) {
        val n = MotionEvent.obtain(startAt, time, MotionEvent.ACTION_CANCEL, 1,
            arrayOf(PointerProperties().also { it.id = id; it.toolType = if (pen) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER }),
            arrayOf(PointerCoords().also { it.x = lastX; it.y = lastY }), 0, 0, 1f, 1f, device, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
        forward(n); n.recycle()
    }

    /** Gibt nur den Zeiger [p] weiter, ohne die aufgelegte Hand. */
    private fun send(e: MotionEvent, p: Int, action: Int) {
        lastX = e.getX(p); lastY = e.getY(p)
        if (e.pointerCount == 1 && e.actionMasked == action) { forward(e); return }
        val props = arrayOf(PointerProperties().also { e.getPointerProperties(p, it) })
        fun at(k: Int) = arrayOf(PointerCoords().also { if (k < e.historySize) e.getHistoricalPointerCoords(p, k, it) else e.getPointerCoords(p, it) })
        fun time(k: Int) = if (k < e.historySize) e.getHistoricalEventTime(k) else e.eventTime
        val n = MotionEvent.obtain(startAt, time(0), action, 1, props, at(0), e.metaState, e.buttonState, e.xPrecision, e.yPrecision, e.deviceId, e.edgeFlags, e.source, e.flags)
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
                else if ((0..1).any { e.getToolType(it) != MotionEvent.TOOL_TYPE_FINGER || e.getTouchMajor(it) > palm } || e.eventTime - penAt < HAND) dead = true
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
