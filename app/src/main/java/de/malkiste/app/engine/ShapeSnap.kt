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

/**
 * Macht aus einem krakeligen Strich eine saubere Form. Für jede Form wird die beste Lage gesucht und gemessen, wie
 * weit der Strich davon entfernt liegt. Die einfachste gut passende Form gewinnt.
 */
object ShapeSnap {
    enum class Kind(val label: String) {
        LINE("Linie"), ARROW("Pfeil"), CIRCLE("Kreis"), ELLIPSE("Oval"), TRIANGLE("Dreieck"), SQUARE("Quadrat"), RECTANGLE("Rechteck"), RHOMBUS("Raute"),
        PARALLELOGRAM("Parallelogramm"), TRAPEZOID("Trapez"), PENTAGON("Fünfeck"), HEXAGON("Sechseck"), OCTAGON("Achteck"), STAR("Stern"), HEART("Herz"), POLYGON("Vieleck"),
    }

    class V(val x: Float, val y: Float) {
        operator fun plus(o: V) = V(x + o.x, y + o.y)
        operator fun minus(o: V) = V(x - o.x, y - o.y)
        operator fun times(k: Float) = V(x * k, y * k)
        val len get() = hypot(x, y)
        fun turn(a: Float) = V(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))
    }

    /** Eine erkannte Form. Sie lässt sich danach noch drehen und ziehen. */
    class Shape(val kind: Kind, private val v: List<V>, private val closed: Boolean, private val sharp: Boolean, private val press: Float) {
        val cx = if (kind == Kind.LINE) v[0].x else (v.minOf { it.x } + v.maxOf { it.x }) / 2
        val cy = if (kind == Kind.LINE) v[0].y else (v.minOf { it.y } + v.maxOf { it.y }) / 2

        fun points(scale: Float = 1f, turn: Float = 0f): Points {
            val m = V(cx, cy)
            return trace(v.map { (it - m).turn(turn) * scale + m })
        }

        /** Nur für Linien: das freie Ende folgt dem Stift und rastet waagerecht, senkrecht und schräg ein. */
        fun lineTo(x: Float, y: Float): Points {
            val d = V(x - v[0].x, y - v[0].y)
            return trace(listOf(v[0], v[0] + V(cos(upright(atan2(d.y, d.x), PI / 4, 4.0)), sin(upright(atan2(d.y, d.x), PI / 4, 4.0))) * d.len))
        }

        private fun trace(c: List<V>): Points {
            val out = Points()
            val n = c.size
            if (!sharp) { for (p in c) out.add(p.x, p.y, press); for (i in 0..1) out.add(c[i].x, c[i].y, press); return out }
            for (i in 0 until if (closed) n + 1 else n) {
                val a = c[i % n]
                repeat(3) { out.add(a.x, a.y, press) } // dreifacher Punkt: die Glättung lässt die Ecke spitz
                if (i == (if (closed) n else n - 1)) break
                val b = c[(i + 1) % n]
                val steps = max(1, ((b - a).len / 8).toInt())
                for (k in 1 until steps) { val q = a + (b - a) * (k / steps.toFloat()); out.add(q.x, q.y, press) }
            }
            return out
        }
    }

    private fun upright(a: Float, step: Double, within: Double): Float { val g = round(a / step) * step; return if (abs(a - g) < within * PI / 180) g.toFloat() else a }

    fun snap(src: Points): Shape? {
        if (src.count < 6) return null
        val raw = List(src.count) { V(src.x(it), src.y(it)) }
        val press = ((0 until src.count).sumOf { src.p(it).toDouble() } / src.count).toFloat().coerceIn(.35f, .8f)
        val diag = hypot(raw.maxOf { it.x } - raw.minOf { it.x }, raw.maxOf { it.y } - raw.minOf { it.y })
        if (diag < 40) return null
        val len = raw.zipWithNext { a, b -> (b - a).len }.sum()
        val gap = (raw.last() - raw.first()).len

        if (gap > len * .82f) line(raw, press)?.let { return it }
        arrow(raw, diag, press)?.let { return it }

        // Ein Stern aus fünf überkreuzten Strichen läuft zweimal im Kreis herum
        val loop = close(raw, diag)
        if (loop == null) return if (gap > len * .25f) line(raw, press) else null
        val pts = resample(loop, 120)
        crossedStar(pts, press)?.let { return it }
        return closedShape(pts, press)
    }

    // ---------- Offene Züge ----------

    private fun line(p: List<V>, press: Float): Shape? {
        val a = p.first(); val d = p.last() - a; val len = d.len
        if (len < 40 || p.any { abs((it.x - a.x) * d.y - (it.y - a.y) * d.x) / len > len * .1f }) return null
        val t = upright(atan2(d.y, d.x), PI / 4, 5.0)
        return Shape(Kind.LINE, listOf(a, a + V(cos(t), sin(t)) * len), false, true, press)
    }

    /** Pfeil in einem Zug: Schaft, Spitze, eine Seite, zurück zur Spitze, andere Seite. */
    private fun arrow(p: List<V>, diag: Float, press: Float): Shape? {
        val c = bends(resample(p, 120, false), 5)
        val (a, tip, w1, back, w2) = c
        val shaft = (tip - a).len
        if (shaft < diag * .55f || (back - tip).len > shaft * .2f) return null
        val dir = (tip - a) * (1 / shaft)
        fun side(w: V): Float? { val d = w - tip; val l = d.len; if (l < shaft * .1f || l > shaft * .7f) return null; val along = -(d.x * dir.x + d.y * dir.y) / l; return if (along < .3f || along > .97f) null else d.x * dir.y - d.y * dir.x }
        val s1 = side(w1) ?: return null; val s2 = side(w2) ?: return null
        if (s1 * s2 >= 0 || error(resample(p, 120, false), c, false) > .03f) return null
        val t = upright(atan2(dir.y, dir.x), PI / 4, 5.0); val u = V(cos(t), sin(t))
        val end = a + u * shaft; val barb = ((w1 - tip).len + (w2 - tip).len) / 2
        val l = u.turn((PI * .8).toFloat()) * barb; val r = u.turn((-PI * .8).toFloat()) * barb
        return Shape(Kind.ARROW, listOf(a, end, end + l, end, end + r), false, true, press)
    }

    // ---------- Geschlossene Züge ----------

    /** Schneidet überstehende Enden ab und prüft, ob der Zug (fast) geschlossen ist. */
    private fun close(p: List<V>, diag: Float): List<V>? {
        val r = resample(p, 160, false); val n = r.size
        var bi = 0; var bj = n - 1; var best = Float.MAX_VALUE
        for (i in 0..n / 7) for (j in n - 1 - n / 7 until n) { val d = (r[i] - r[j]).len + (i + n - 1 - j) * diag * .0012f; if (d < best) { best = d; bi = i; bj = j } }
        return if ((r[bi] - r[bj]).len > diag * .34f) null else r.subList(bi, bj + 1)
    }

    private fun crossedStar(p: List<V>, press: Float): Shape? {
        var turn = 0f
        val c = simplify(p, 5, true)
        for (i in 0 until 5) { val a = c[(i + 1) % 5] - c[i]; val b = c[(i + 2) % 5] - c[(i + 1) % 5]; turn += atan2(a.x * b.y - a.y * b.x, a.x * b.x + a.y * b.y) }
        if (abs(turn) < 3.2 * PI || error(p, c, true) > .04f) return null
        val m = mean(c); val r = c.map { (it - m).len }.average().toFloat()
        return star(m, r, r * .42f, atan2(c[0].y - m.y, c[0].x - m.x), press)
    }

    private fun star(m: V, big: Float, small: Float, a: Float, press: Float): Shape {
        val up = -PI / 2; val step = 2 * PI / 5
        val t = (up + upright((a - up).toFloat(), step, 9.0)).toFloat()
        return Shape(Kind.STAR, List(10) { m + V(if (it % 2 == 0) big else small, 0f).turn((t + it * PI / 5).toFloat()) }, true, true, press)
    }

    private fun closedShape(p: List<V>, press: Float): Shape? {
        val area = abs(area(p)); val hull = hull(p); val full = area / max(1f, abs(area(hull)))
        // Gekritzel und Spiralen sind viel länger als ihr Umriss
        fun around(l: List<V>) = l.indices.sumOf { (l[(it + 1) % l.size] - l[it]).len.toDouble() }
        if (around(p) > around(hull) * 1.5) return null
        val (round, ratio, oval) = ellipse(p)
        val eRound = error(p, oval, true)

        // Vielecke mit 3 bis 10 Ecken: jede weitere Ecke muss sich lohnen
        var best: List<V>? = null; var bestScore = Float.MAX_VALUE; var bestError = 1f
        for (k in 3..10) {
            val c = straighten(p, simplify(p, k, true)) ?: continue
            // Ein Vieleck ohne Namen muss deutlich besser passen als Dreieck, Viereck, Oval und Co.
            val e = error(p, c, true); val score = e + k * .0016f + if (polygon(c, press).kind == Kind.POLYGON) .011f else 0f
            if (score < bestScore) { best = c; bestScore = score; bestError = e }
        }
        if (full < .97f) heart(p)?.let { (h, e) -> if (e < .034f) return Shape(Kind.HEART, h, true, false, press) }
        if (eRound < .034f && eRound + .0066f < bestScore || best == null) {
            return if (eRound > .06f) null else Shape(round, if (ratio > .84f) circle(p) else oval, true, false, press)
        }
        if (bestError > .03f) return if (eRound < .05f) Shape(round, oval, true, false, press) else null
        return polygon(best, press)
    }

    private fun polygon(c: List<V>, press: Float): Shape {
        val m = mean(c); val n = c.size
        fun shape(k: Kind, v: List<V>) = Shape(k, level(v), true, true, press)
        val r = c.map { (it - m).len }
        if (n == 3) return shape(Kind.TRIANGLE, triangle(c))
        if (n == 4) return quad(c).let { (k, v) -> shape(k, v) }
        if (n == 10) {
            val even = r.filterIndexed { i, _ -> i % 2 == 0 }; val odd = r.filterIndexed { i, _ -> i % 2 == 1 }
            val big = if (even.average() > odd.average()) even else odd; val small = if (big === even) odd else even
            if (small.max() < big.min() * .85f) { val o = c[if (big === even) 0 else 1]; return star(m, big.average().toFloat(), small.average().toFloat(), atan2(o.y - m.y, o.x - m.x), press) }
        }
        val kind = when (n) { 5 -> Kind.PENTAGON; 6 -> Kind.HEXAGON; 8 -> Kind.OCTAGON; else -> null }
        val sides = List(n) { (c[(it + 1) % n] - c[it]).len }
        if (kind != null && r.max() / r.min() < 1.45f && sides.max() / sides.min() < 2.3f) {
            // gleichmäßiges Vieleck: Drehung aus allen Ecken mitteln
            val dir = if (area(c) > 0) 1 else -1; val step = 2 * PI / n
            var sx = 0.0; var sy = 0.0
            c.forEachIndexed { i, v -> val a = atan2(v.y - m.y, v.x - m.x) - dir * i * step; sx += cos(a); sy += sin(a) }
            val a = atan2(sy, sx); val q = r.average().toFloat()
            return shape(kind, List(n) { m + V(q, 0f).turn((a + it * step).toFloat()) })
        }
        return shape(Kind.POLYGON, c)
    }

    private fun triangle(c: List<V>): List<V> {
        val s = List(3) { (c[(it + 1) % 3] - c[it]).len }
        val m = mean(c)
        if (s.max() / s.min() < 1.16f) { val r = c.map { (it - m).len }.average().toFloat(); val a = atan2(c[0].y - m.y, c[0].x - m.x); return List(3) { m + V(r, 0f).turn((a + it * 2 * PI / 3).toFloat()) } }
        for (i in 0 until 3) { // zwei fast gleiche Schenkel: Spitze genau in die Mitte
            val a = c[i]; val b = c[(i + 1) % 3]; val t = c[(i + 2) % 3]; val l1 = (t - a).len; val l2 = (t - b).len
            if (max(l1, l2) / min(l1, l2) < 1.1f) { val mid = (a + b) * .5f; val d = b - a; val nrm = V(-d.y, d.x) * (1 / d.len); val h = (t - mid).x * nrm.x + (t - mid).y * nrm.y; return listOf(a, b, mid + nrm * h) }
        }
        return c
    }

    private fun quad(c: List<V>): Pair<Kind, List<V>> {
        val e = List(4) { c[(it + 1) % 4] - c[it] }
        fun angle(a: V, b: V) = abs(atan2(a.x * b.y - a.y * b.x, a.x * b.x + a.y * b.y)) * 180 / PI.toFloat()
        val par0 = 180 - angle(e[0], e[2]); val par1 = 180 - angle(e[1], e[3]); val tol = 13f
        val m = mean(c)
        if (par0 < tol && par1 < tol) {
            val a = (e[0] - e[2]) * .5f; val b = (e[1] - e[3]) * .5f; val corner = angle(a, b)
            val la = a.len; val lb = b.len; val same = min(la, lb) / max(la, lb)
            var u = a; var v = b
            val right = abs(corner - 90) < 13
            if (right) { val n = V(-a.y, a.x) * (1 / la); u = a; v = n * (lb * if (n.x * b.x + n.y * b.y < 0) -1 else 1) }
            val kind = if (right) { if (same > .86f) Kind.SQUARE else Kind.RECTANGLE } else if (same > .82f) Kind.RHOMBUS else Kind.PARALLELOGRAM
            if (kind == Kind.SQUARE || kind == Kind.RHOMBUS) { val l = (la + lb) / 2; u *= l / u.len; v *= l / v.len }
            val o = m - (u + v) * .5f
            return kind to listOf(o, o + u, o + u + v, o + v)
        }
        for ((i, par) in listOf(0 to par0, 1 to par1)) if (par < tol) {
            // Trapez: beide Grundseiten genau gleichgerichtet, bei ähnlichen Schenkeln auch gespiegelt
            val a = c[i]; val b = c[i + 1]; val q = c[(i + 2) % 4]; val d = c[(i + 3) % 4]
            var u = (b - a) + (q - d); u *= 1 / u.len
            val l1 = (b - a).len; val l2 = (q - d).len; val m1 = (a + b) * .5f; var m2 = (q + d) * .5f
            val s1 = (d - a).len; val s2 = (q - b).len
            if (max(s1, s2) / min(s1, s2) < 1.22f) { val w = m2 - m1; m2 -= u * (w.x * u.x + w.y * u.y) }
            return Kind.TRAPEZOID to listOf(m1 - u * (l1 / 2), m1 + u * (l1 / 2), m2 + u * (l2 / 2), m2 - u * (l2 / 2))
        }
        return Kind.POLYGON to c
    }

    /** Dreht die Form gerade, wenn eine Seite fast waagerecht oder senkrecht liegt. */
    private fun level(v: List<V>): List<V> {
        var turn = 0f; var weight = 0f
        for (i in v.indices) {
            val d = v[(i + 1) % v.size] - v[i]; val a = atan2(d.y, d.x); val off = upright(a, PI / 2, 7.0) - a
            if (off != 0f && d.len > weight) { weight = d.len; turn = off }
        }
        if (turn == 0f) return v
        val m = mean(v)
        return v.map { (it - m).turn(turn) + m }
    }

    // ---------- Oval, Kreis, Herz ----------

    private fun circle(p: List<V>): List<V> {
        val m = centroid(p); val r = p.map { (it - m).len }.average().toFloat()
        return ring(m, r, r, 0f)
    }

    private fun ring(m: V, a: Float, b: Float, t: Float): List<V> {
        val n = max(40, (max(a, b) * 2 * PI / 7).toInt())
        return List(n) { val q = (it * 2 * PI / n - PI / 2).toFloat(); m + V(cos(q) * a, sin(q) * b).turn(t) }
    }

    private fun ellipse(p: List<V>): Triple<Kind, Float, List<V>> {
        val m = centroid(p)
        var xx = 0.0; var yy = 0.0; var xy = 0.0
        for (v in p) { val x = (v.x - m.x).toDouble(); val y = (v.y - m.y).toDouble(); xx += x * x; yy += y * y; xy += x * y }
        var t = (.5 * atan2(2 * xy, xx - yy)).toFloat()
        val flat = p.map { (it - m).turn(-t) }
        val a = (flat.maxOf { it.x } - flat.minOf { it.x }) / 2; val b = (flat.maxOf { it.y } - flat.minOf { it.y }) / 2
        t = upright(t, PI / 2, 11.0)
        val ratio = min(a, b) / max(a, b)
        val mid = m + V((flat.maxOf { it.x } + flat.minOf { it.x }) / 2, (flat.maxOf { it.y } + flat.minOf { it.y }) / 2).turn(t)
        return Triple(if (ratio > .84f) Kind.CIRCLE else Kind.ELLIPSE, ratio, ring(mid, a, b, t))
    }

    /** Herz in seinem Rechteck, dazu die Abweichung. Kleine Drehungen werden mitprobiert. */
    private fun heart(p: List<V>): Pair<List<V>, Float>? {
        val m = centroid(p); var best: Pair<List<V>, Float>? = null
        for (deg in -30..30 step 10) {
            val t = deg * PI.toFloat() / 180
            val q = p.map { (it - m).turn(-t) }
            val l = q.minOf { it.x }; val r = q.maxOf { it.x }; val o = q.minOf { it.y }; val u = q.maxOf { it.y }
            val h = heartUnit.map { V(l + it.x * (r - l), o + it.y * (u - o)) }
            val e = error(q, h, true) + abs(deg) * .0002f
            if (best == null || e < best.second) best = h.map { it.turn(t) + m } to e
        }
        return best
    }

    private val heartUnit: List<V> by lazy {
        val half = listOf(listOf(V(.5f, .22f), V(.5f, .02f), V(.32f, 0f), V(.24f, 0f)), listOf(V(.24f, 0f), V(.09f, 0f), V(0f, .13f), V(0f, .31f)), listOf(V(0f, .31f), V(0f, .6f), V(.3f, .78f), V(.5f, 1f)))
        val left = half.flatMap { b -> List(18) { val t = it / 18f; val u = 1 - t; b[0] * (u * u * u) + b[1] * (3 * u * u * t) + b[2] * (3 * u * t * t) + b[3] * (t * t * t) } }
        // dreifache Punkte an Kerbe und Spitze, damit beide spitz bleiben
        val notch = V(.5f, .22f); val tip = V(.5f, 1f)
        listOf(notch, notch) + left + listOf(tip, tip, tip) + left.drop(1).reversed().map { V(1 - it.x, it.y) } + listOf(notch)
    }

    // ---------- Rechnen ----------

    private fun mean(p: List<V>) = V(p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat())
    private fun area(p: List<V>): Float { var a = 0f; for (i in p.indices) { val b = p[(i + 1) % p.size]; a += p[i].x * b.y - b.x * p[i].y }; return a / 2 }

    private fun centroid(p: List<V>): V {
        val o = p[0]; var a = 0f; var x = 0f; var y = 0f
        for (i in p.indices) { val u = p[i] - o; val v = p[(i + 1) % p.size] - o; val k = u.x * v.y - v.x * u.y; a += k; x += (u.x + v.x) * k; y += (u.y + v.y) * k }
        return if (abs(a) < 1f) mean(p) else V(o.x + x / (3 * a), o.y + y / (3 * a))
    }

    private fun hull(p: List<V>): List<V> {
        val s = p.sortedWith(compareBy({ it.x }, { it.y }))
        fun half(l: List<V>): List<V> { val h = ArrayList<V>(); for (v in l) { while (h.size > 1 && (h.last() - h[h.size - 2]).let { a -> val b = v - h.last(); a.x * b.y - a.y * b.x } <= 0) h.removeAt(h.lastIndex); h += v }; return h.dropLast(1) }
        return half(s) + half(s.reversed())
    }

    private fun resample(p: List<V>, n: Int, closed: Boolean = true): List<V> {
        val q = if (closed) p + p.first() else p
        val total = q.zipWithNext { a, b -> (b - a).len }.sum(); val step = total / if (closed) n else n - 1
        val out = ArrayList<V>(n); var i = 0; var at = 0f
        for (k in 0 until n) {
            val want = k * step
            while (i < q.size - 2 && at + (q[i + 1] - q[i]).len < want) { at += (q[i + 1] - q[i]).len; i++ }
            val l = (q[i + 1] - q[i]).len
            out += if (l == 0f) q[i] else q[i] + (q[i + 1] - q[i]) * ((want - at) / l).coerceIn(0f, 1f)
        }
        return out
    }

    /** Entfernt der Reihe nach die unwichtigste Ecke, bis [k] übrig sind. */
    private fun simplify(p: List<V>, k: Int, closed: Boolean): List<V> {
        val c = p.toMutableList()
        while (c.size > k) {
            var w = -1; var min = Float.MAX_VALUE
            for (i in c.indices) {
                if (!closed && (i == 0 || i == c.lastIndex)) continue
                val a = c[(i + c.size - 1) % c.size]; val m = c[i]; val b = c[(i + 1) % c.size]
                val s = abs((m.x - a.x) * (b.y - a.y) - (m.y - a.y) * (b.x - a.x))
                if (s < min) { min = s; w = i }
            }
            c.removeAt(w)
        }
        return c
    }

    /** Baut einen offenen Zug aus [k] Punkten auf: immer der Punkt, der am weitesten daneben liegt. Findet auch Kehrtwenden. */
    private fun bends(p: List<V>, k: Int): List<V> {
        val at = sortedSetOf(0, p.lastIndex)
        while (at.size < k) {
            var far = -1; var d = -1f; val l = at.toList()
            for (n in 0 until l.size - 1) for (i in l[n] + 1 until l[n + 1]) { val q = toSegment(p[i], p[l[n]], p[l[n + 1]]); if (q > d) { d = q; far = i } }
            if (far < 0) return List(k) { p[0] }
            at += far
        }
        return at.map { p[it] }
    }

    private fun toSegment(q: V, a: V, b: V): Float {
        val d = b - a; val l = d.x * d.x + d.y * d.y
        val t = if (l == 0f) 0f else (((q.x - a.x) * d.x + (q.y - a.y) * d.y) / l).coerceIn(0f, 1f)
        return hypot(q.x - a.x - d.x * t, q.y - a.y - d.y * t)
    }

    /** Legt durch jede Seite die beste Gerade und schneidet sie. So werden auch runde Ecken spitz. */
    private fun straighten(p: List<V>, c: List<V>): List<V>? {
        val at = c.map { v -> p.indexOfFirst { it === v } }; val n = c.size
        val lines = List(n) { i ->
            val a = at[i]; val b = at[(i + 1) % n].let { if (it <= a) it + p.size else it }
            val cut = (b - a) * 15 / 100
            val s = (a + cut..b - cut).map { p[it % p.size] }
            if (s.size < 3) c[i] to (c[(i + 1) % n] - c[i])
            else {
                val m = mean(s); var xx = 0f; var yy = 0f; var xy = 0f
                for (v in s) { val d = v - m; xx += d.x * d.x; yy += d.y * d.y; xy += d.x * d.y }
                val t = .5f * atan2(2 * xy, xx - yy); m to V(cos(t), sin(t))
            }
        }
        return List(n) { i ->
            val (a, u) = lines[(i + n - 1) % n]; val (b, v) = lines[i]
            val det = u.x * v.y - u.y * v.x
            val hit = if (abs(det) < .12f * u.len * v.len) c[i] else a + u * (((b.x - a.x) * v.y - (b.y - a.y) * v.x) / det)
            val side = min((c[i] - c[(i + 1) % n]).len, (c[i] - c[(i + n - 1) % n]).len)
            if ((hit - c[i]).len > side * .4f) c[i] else hit
        }
    }

    /** Mittlere Entfernung zwischen Strich und Form, in beide Richtungen, im Verhältnis zur Größe. */
    private fun error(p: List<V>, c: List<V>, closed: Boolean): Float {
        val size = hypot(p.maxOf { it.x } - p.minOf { it.x }, p.maxOf { it.y } - p.minOf { it.y })
        fun dist(q: V, s: List<V>, ring: Boolean): Float {
            var best = Float.MAX_VALUE
            for (i in 0 until if (ring) s.size else s.size - 1) {
                best = min(best, toSegment(q, s[i], s[(i + 1) % s.size]))
            }
            return best
        }
        val there = p.map { dist(it, c, closed) }.average()
        val back = resample(c, 60, closed).map { dist(it, p, closed) }.average()
        return ((there + back) / 2 / size).toFloat()
    }
}
