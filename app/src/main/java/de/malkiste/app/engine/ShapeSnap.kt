package de.malkiste.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/** Macht aus einem krakeligen Strich eine saubere Linie, einen Kreis, ein Dreieck oder ein Viereck. */
object ShapeSnap {
    fun snap(src: Points): Points? {
        val n = src.count
        if (n < 6) return null
        val xs = FloatArray(n) { src.x(it) }; val ys = FloatArray(n) { src.y(it) }
        var len = 0f; var press = 0f
        for (i in 0 until n) { press += src.p(i); if (i > 0) len += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) }
        press = (press / n).coerceIn(.35f, .8f)
        val l = xs.min(); val r = xs.max(); val t = ys.min(); val b = ys.max()
        val diag = hypot(r - l, b - t)
        if (diag < 40) return null
        val gap = hypot(xs[n - 1] - xs[0], ys[n - 1] - ys[0])

        if (gap > len * .25f) return line(xs, ys, gap, press)

        var area = 0f
        for (i in 0 until n) { val j = (i + 1) % n; area += xs[i] * ys[j] - xs[j] * ys[i] }
        area = abs(area) / 2
        val box = max(1f, (r - l) * (b - t))
        val corners = corners(xs, ys, diag * .11f)
        val cx = (l + r) / 2; val cy = (t + b) / 2
        // Ein Oval füllt sein Rechteck zu 79 %, ein gerades Rechteck zu 100 %, ein Dreieck zu 50 %
        val ratio = area / box
        if (corners.size == 3 && ratio < .68f) return polygon(corners.map { xs[it] to ys[it] }, press)
        if (ratio > .87f) return polygon(listOf(l to t, r to t, r to b, l to b), press)
        if (corners.size == 4 && ratio < .66f) return polygon(corners.map { xs[it] to ys[it] }, press)
        if (ratio > .6f) {
            var rx = (r - l) / 2; var ry = (b - t) / 2
            if (min(rx, ry) / max(rx, ry) > .8f) { rx = (rx + ry) / 2; ry = rx }
            val out = Points()
            val steps = max(40, (max(rx, ry) * 2 * PI / 7).toInt())
            for (i in 0..steps + 1) { val a = i * 2 * PI / steps - PI / 2; out.add((cx + cos(a) * rx).toFloat(), (cy + sin(a) * ry).toFloat(), press) }
            return out
        }
        return if (corners.size in 3..6) polygon(corners.map { xs[it] to ys[it] }, press) else null
    }

    private fun line(xs: FloatArray, ys: FloatArray, len: Float, p: Float): Points? {
        val n = xs.size
        val dx = (xs[n - 1] - xs[0]) / len; val dy = (ys[n - 1] - ys[0]) / len
        for (i in 0 until n) if (abs((xs[i] - xs[0]) * dy - (ys[i] - ys[0]) * dx) > len * .1f) return null
        var a = atan2(dy, dx).toDouble()
        val grid = round(a / (PI / 4)) * PI / 4
        if (abs(a - grid) < 5 * PI / 180) a = grid // fast gerade wird ganz gerade
        val out = Points()
        val steps = max(2, (len / 8).toInt())
        for (i in 0..steps) out.add((xs[0] + cos(a) * len * i / steps).toFloat(), (ys[0] + sin(a) * len * i / steps).toFloat(), p)
        return out
    }

    private fun polygon(c: List<Pair<Float, Float>>, p: Float): Points {
        val out = Points()
        for (i in 0..c.size) {
            val (ax, ay) = c[i % c.size]
            repeat(3) { out.add(ax, ay, p) } // dreifacher Punkt: die Glättung lässt die Ecke spitz
            if (i == c.size) break
            val (bx, by) = c[(i + 1) % c.size]
            val steps = max(1, (hypot(bx - ax, by - ay) / 8).toInt())
            for (k in 1 until steps) out.add(ax + (bx - ax) * k / steps, ay + (by - ay) * k / steps, p)
        }
        return out
    }

    /** Eckpunkte eines geschlossenen Zugs nach Douglas und Peucker. */
    private fun corners(xs: FloatArray, ys: FloatArray, eps: Float): List<Int> {
        val n = xs.size
        var far = 0; var fd = 0f
        for (i in 0 until n) { val d = hypot(xs[i] - xs[0], ys[i] - ys[0]); if (d > fd) { fd = d; far = i } }
        val keep = sortedSetOf(0, far)
        fun split(a: Int, b: Int) {
            if (b - a < 2) return
            val len = max(1f, hypot(xs[b] - xs[a], ys[b] - ys[a]))
            var m = -1; var md = eps
            for (i in a + 1 until b) { val d = abs((xs[i] - xs[a]) * (ys[b] - ys[a]) - (ys[i] - ys[a]) * (xs[b] - xs[a])) / len; if (d > md) { md = d; m = i } }
            if (m > 0) { keep += m; split(a, m); split(m, b) }
        }
        split(0, far); split(far, n - 1)
        val c = keep.toMutableList()
        // Punkt, der fast auf der Geraden seiner Nachbarn liegt, ist keine Ecke (z. B. der Startpunkt)
        var i = 0
        while (c.size > 3 && i < c.size) {
            val a = c[(i + c.size - 1) % c.size]; val m = c[i]; val b = c[(i + 1) % c.size]
            val len = max(1f, hypot(xs[b] - xs[a], ys[b] - ys[a]))
            val d = abs((xs[m] - xs[a]) * (ys[b] - ys[a]) - (ys[m] - ys[a]) * (xs[b] - xs[a])) / len
            if (d < eps) { c.removeAt(i); i = 0 } else i++
        }
        return c
    }
}
