package de.malkiste.app.engine

import kotlin.math.abs
import kotlin.math.max

/**
 * Farbeimer. Arbeitet auf Rohpixeln von Bitmap.copyPixelsToBuffer: vormultipliziert, Bytefolge R G B A.
 *
 * Kleine Lücken in der Linie halten dicht: Die Linie wird gedanklich verdickt, die Fläche geflutet, und der
 * schmale Rand danach zwischen innen und außen nach Entfernung aufgeteilt.
 */
object FloodFill {
    private const val TOLERANCE = 46
    private const val OPEN: Byte = 0
    private const val WALL: Byte = 1
    private const val INSIDE: Byte = 2
    private const val OUTSIDE: Byte = 3
    private const val EDGE: Byte = 4

    class Result(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun raw(argb: Int): Int = (0xFF shl 24) or ((argb and 0xFF) shl 16) or (argb and 0xFF00) or ((argb shr 16) and 0xFF)

    private fun diff(a: Int, b: Int): Int = max(
        max(abs((a ushr 24) - (b ushr 24)), abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF))),
        max(abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)), abs((a and 0xFF) - (b and 0xFF))),
    )

    /** [all] = alle sichtbaren Ebenen zusammen, [layer] = aktive Ebene, wird direkt verändert. */
    fun fill(all: IntArray, layer: IntArray, w: Int, h: Int, sx: Int, sy: Int, color: Int, pattern: FillPattern, gap: Int = 6): Result? {
        if (sx !in 0 until w || sy !in 0 until h) return null
        val n = w * h
        val start = sy * w + sx
        val seed = all[start]
        val st = ByteArray(n)
        for (i in 0 until n) if (diff(all[i], seed) > TOLERANCE) st[i] = WALL

        var near = BooleanArray(0)
        for (r in intArrayOf(gap, gap / 2, 0)) {
            near = if (r == 0) BooleanArray(n) else thicken(st, w, h, r)
            if (!near[start]) break
        }

        val q = IntArray(n)
        var head = 0; var tail = 0
        st[start] = INSIDE; q[tail++] = start
        while (head < tail) {
            val i = q[head++]; val x = i % w
            if (x > 0 && st[i - 1] == OPEN && !near[i - 1]) { st[i - 1] = INSIDE; q[tail++] = i - 1 }
            if (x < w - 1 && st[i + 1] == OPEN && !near[i + 1]) { st[i + 1] = INSIDE; q[tail++] = i + 1 }
            if (i >= w && st[i - w] == OPEN && !near[i - w]) { st[i - w] = INSIDE; q[tail++] = i - w }
            if (i < n - w && st[i + w] == OPEN && !near[i + w]) { st[i + w] = INSIDE; q[tail++] = i + w }
        }

        // Rand neben der Linie: wer zuerst da ist, bekommt den Punkt
        for (i in 0 until n) if (st[i] == OPEN && !near[i]) st[i] = OUTSIDE
        head = 0; tail = 0
        for (i in 0 until n) {
            if (st[i] != INSIDE && st[i] != OUTSIDE) continue
            val x = i % w
            if ((x > 0 && st[i - 1] == OPEN) || (x < w - 1 && st[i + 1] == OPEN) || (i >= w && st[i - w] == OPEN) || (i < n - w && st[i + w] == OPEN)) q[tail++] = i
        }
        while (head < tail) {
            val i = q[head++]; val x = i % w; val s = st[i]
            if (x > 0 && st[i - 1] == OPEN) { st[i - 1] = s; q[tail++] = i - 1 }
            if (x < w - 1 && st[i + 1] == OPEN) { st[i + 1] = s; q[tail++] = i + 1 }
            if (i >= w && st[i - w] == OPEN) { st[i - w] = s; q[tail++] = i - w }
            if (i < n - w && st[i + w] == OPEN) { st[i + w] = s; q[tail++] = i + w }
        }

        // Zwei Bildpunkte unter die geglättete Linienkante, sonst bleibt ein heller Saum
        repeat(2) {
            tail = 0
            for (i in 0 until n) {
                if (st[i] != WALL) continue
                val x = i % w
                if ((x > 0 && covered(st[i - 1])) || (x < w - 1 && covered(st[i + 1])) || (i >= w && covered(st[i - w])) || (i < n - w && covered(st[i + w]))) q[tail++] = i
            }
            for (k in 0 until tail) st[q[k]] = EDGE
        }

        var l = w; var t = h; var r = 0; var b = 0
        for (i in 0 until n) {
            val s = st[i]
            if (s != INSIDE && s != EDGE) continue
            val x = i % w; val y = i / w
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
        }
        val strong = raw(color); val opaque = color or (0xFF shl 24); val light = FillPattern.light(color)
        fun paint(i: Int) = if (pattern == FillPattern.SOLID) strong else raw(pattern.color(i % w, i / w, opaque, light, l, t, r, b))
        for (i in t * w until (b + 1) * w) {
            val s = st[i]
            if (s != INSIDE && s != EDGE) continue
            val x = i % w; val y = i / w
            layer[i] = if (s == INSIDE) paint(i) else edge(all, layer[i], w, h, x, y, seed, paint(i))
        }
        return Result(l, t, r + 1, b + 1)
    }

    private fun covered(s: Byte) = s == INSIDE || s == EDGE

    private fun edge(all: IntArray, own: Int, w: Int, h: Int, x: Int, y: Int, seed: Int, fill: Int): Int {
        val a = own ushr 24
        if (a < 255) { // Farbe unter die halbdurchsichtige Kante legen
            fun ch(s: Int) = (((own ushr s) and 0xFF) + ((fill ushr s) and 0xFF) * (255 - a) / 255).coerceAtMost(255)
            return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        // Deckende Mischkante: den Anteil der alten Farbe durch die neue ersetzen
        var far = 1
        for (yy in max(0, y - 2)..minOf(h - 1, y + 2)) for (xx in max(0, x - 2)..minOf(w - 1, x + 2)) far = max(far, diff(all[yy * w + xx], seed))
        val k = 256 - diff(all[y * w + x], seed) * 256 / far
        if (k <= 0) return own
        fun ch(s: Int) = (((own ushr s) and 0xFF) + ((((fill ushr s) and 0xFF) - ((seed ushr s) and 0xFF)) * k shr 8)).coerceIn(0, 255)
        return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Alle Punkte, die höchstens [r] von einer Wand entfernt sind. */
    private fun thicken(st: ByteArray, w: Int, h: Int, r: Int): BooleanArray {
        val row = BooleanArray(w * h)
        for (y in 0 until h) {
            val o = y * w
            var last = -r - 1
            for (x in 0 until w) { if (st[o + x] == WALL) last = x; if (x - last <= r) row[o + x] = true }
            last = w + r + 1
            for (x in w - 1 downTo 0) { if (st[o + x] == WALL) last = x; if (last - x <= r) row[o + x] = true }
        }
        val out = BooleanArray(w * h)
        val last = IntArray(w) { -r - 1 }
        for (y in 0 until h) { val o = y * w; for (x in 0 until w) { if (row[o + x]) last[x] = y; if (y - last[x] <= r) out[o + x] = true } }
        last.fill(h + r + 1)
        for (y in h - 1 downTo 0) { val o = y * w; for (x in 0 until w) { if (row[o + x]) last[x] = y; if (last[x] - y <= r) out[o + x] = true } }
        return out
    }
}
