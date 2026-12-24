package de.malkiste.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Rechnet ein Foto auf dem Tablet in ein Malen-nach-Zahlen-Bild um: Farben zusammenfassen, kleine Flecken
 * schlucken, Felder suchen und ihre Ränder glätten. Benachbarte Felder teilen sich dieselbe geglättete Kante.
 */
object PhotoMotif {
    class Level(val label: String, val colors: Int, val minCells: Int, val blur: Int)
    val levels = listOf(Level("Leicht", 7, 700, 4), Level("Mittel", 12, 210, 3), Level("Schwer", 18, 80, 2))

    class Field(val color: Int, val path: String)
    class Result(val palette: List<Int>, val names: List<String>, val fields: List<Field>)

    /** [px] sind w x h Farben im Seitenverhältnis 1200 zu 750. */
    fun make(px: IntArray, w: Int, h: Int, level: Level): Result {
        val n = w * h
        val ch = Array(3) { c -> FloatArray(n) { (px[it] shr (16 - 8 * c) and 255).toFloat() } }
        repeat(level.blur) { smooth(ch, w, h) }
        val mid = cluster(ch, n, level.colors)
        var id = IntArray(n) { i -> nearest(mid, ch[0][i], ch[1][i], ch[2][i]) }
        repeat(3) { id = majority(id, w, h, mid.size) }
        val part = merge(id, w, h, level.minCells, mid)

        // Farben ohne Feld fallen weg, dann von hell nach dunkel sortieren
        val used = (0 until n).map { id[it] }.distinct().sortedByDescending { bright(mid[it]) }
        val fields = outline(part, w, h).map { (cell, path) -> Field(used.indexOf(id[cell]) + 1, path) }
        val colors = used.map { friendly(mid[it]) }
        return Result(colors, colors.map(::nameOf), fields)
    }

    private fun bright(c: FloatArray) = c[0] * .3f + c[1] * .59f + c[2] * .11f

    /** Etwas kräftiger als im Foto, und nie so hell wie ein leeres Feld. */
    private fun friendly(c: FloatArray): Int {
        val g = bright(c)
        fun ch(v: Float) = (g + (v - g) * 1.18f).coerceIn(0f, 255f).let { if (g > 236) it * .93f else it }.toInt()
        return (0xFF shl 24) or (ch(c[0]) shl 16) or (ch(c[1]) shl 8) or ch(c[2])
    }

    /** Glättet Flächen, lässt Kanten aber stehen. */
    private fun smooth(ch: Array<FloatArray>, w: Int, h: Int) {
        val src = Array(3) { ch[it].copyOf() }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; var sum = 0f; var r = 0f; var g = 0f; var b = 0f
            for (yy in max(0, y - 2)..min(h - 1, y + 2)) for (xx in max(0, x - 2)..min(w - 1, x + 2)) {
                val j = yy * w + xx
                val d = abs(src[0][j] - src[0][i]) + abs(src[1][j] - src[1][i]) + abs(src[2][j] - src[2][i])
                val k = 1f / (1f + d * d * .0016f)
                sum += k; r += src[0][j] * k; g += src[1][j] * k; b += src[2][j] * k
            }
            ch[0][i] = r / sum; ch[1][i] = g / sum; ch[2][i] = b / sum
        }
    }

    private fun dist(m: FloatArray, r: Float, g: Float, b: Float): Float { val x = m[0] - r; val y = m[1] - g; val z = m[2] - b; return 2 * x * x + 4 * y * y + 3 * z * z }
    private fun nearest(mid: List<FloatArray>, r: Float, g: Float, b: Float): Int { var k = 0; var best = Float.MAX_VALUE; for (i in mid.indices) { val d = dist(mid[i], r, g, b); if (d < best) { best = d; k = i } }; return k }

    private fun cluster(ch: Array<FloatArray>, n: Int, want: Int): List<FloatArray> {
        val step = max(1, n / 6000); val s = (0 until n step step).toList()
        // Startfarben: immer die, die am weitesten von allen bisherigen entfernt ist
        val mid = ArrayList<FloatArray>()
        mid += FloatArray(3) { c -> (s.sumOf { ch[c][it].toDouble() } / s.size).toFloat() }
        while (mid.size < want) {
            val far = s.maxBy { i -> mid.minOf { dist(it, ch[0][i], ch[1][i], ch[2][i]) } }
            if (mid.minOf { dist(it, ch[0][far], ch[1][far], ch[2][far]) } < 900f) break
            mid += floatArrayOf(ch[0][far], ch[1][far], ch[2][far])
        }
        repeat(12) {
            val sum = Array(mid.size) { FloatArray(4) }
            for (i in s) { val k = nearest(mid, ch[0][i], ch[1][i], ch[2][i]); for (c in 0..2) sum[k][c] += ch[c][i]; sum[k][3]++ }
            for (k in mid.indices) if (sum[k][3] > 0) mid[k] = FloatArray(3) { c -> sum[k][c] / sum[k][3] }
        }
        // Fast gleiche Farben zusammenlegen, sonst sind sie in der Leiste nicht zu unterscheiden
        val out = ArrayList<FloatArray>()
        for (m in mid) if (out.none { dist(it, m[0], m[1], m[2]) < 1500f }) out += m
        return out
    }

    private fun majority(id: IntArray, w: Int, h: Int, k: Int): IntArray {
        val out = IntArray(id.size); val cnt = IntArray(k)
        for (y in 0 until h) for (x in 0 until w) {
            cnt.fill(0); var best = id[y * w + x]
            for (yy in max(0, y - 2)..min(h - 1, y + 2)) for (xx in max(0, x - 2)..min(w - 1, x + 2)) { val c = id[yy * w + xx]; cnt[c]++; if (cnt[c] > cnt[best]) best = c }
            out[y * w + x] = best
        }
        return out
    }

    /** Verschmilzt zu kleine Felder mit dem ähnlichsten Nachbarn. Ändert [id] und liefert die Feldnummer je Zelle. */
    private fun merge(id: IntArray, w: Int, h: Int, least: Int, mid: List<FloatArray>): IntArray {
        val n = w * h; val part = IntArray(n); val q = IntArray(n)
        while (true) {
            part.fill(-1); var count = 0; var changed = false
            for (s in 0 until n) {
                if (part[s] >= 0) continue
                var head = 0; var tail = 0; q[tail++] = s; part[s] = count
                val near = HashMap<Int, Int>()
                while (head < tail) {
                    val i = q[head++]; val x = i % w
                    fun go(j: Int) { if (id[j] == id[s]) { if (part[j] < 0) { part[j] = count; q[tail++] = j } } else near.merge(id[j], 1, Int::plus) }
                    if (x > 0) go(i - 1); if (x < w - 1) go(i + 1); if (i >= w) go(i - w); if (i < n - w) go(i + w)
                }
                if (tail < least && near.isNotEmpty()) {
                    val m = mid[id[s]]
                    val to = near.maxBy { (c, border) -> border / (400f + dist(mid[c], m[0], m[1], m[2])) }.key
                    for (k in 0 until tail) id[q[k]] = to
                    changed = true
                }
                count++
            }
            if (!changed) return part
        }
    }

    /** Umrisse aller Felder als Pfade auf 1200 x 750. Liefert je Feld eine Zelle darin und den Pfad. */
    private fun outline(part: IntArray, w: Int, h: Int): List<Pair<Int, String>> {
        val gw = w + 1; val gn = gw * (h + 1)
        fun cell(x: Int, y: Int) = if (x < 0 || y < 0 || x >= w || y >= h) -1 else part[y * w + x]
        fun right(x: Int, y: Int) = x < w && cell(x, y - 1) != cell(x, y) // Kante von (x,y) nach (x+1,y)
        fun down(x: Int, y: Int) = y < h && cell(x - 1, y) != cell(x, y)
        val px = FloatArray(gn) { (it % gw).toFloat() }; val py = FloatArray(gn) { (it / gw).toFloat() }
        val a = IntArray(gn) { -1 }; val b = IntArray(gn) { -1 } // Nachbarn auf der Kante, nur wenn es genau zwei sind
        for (y in 0..h) for (x in 0..w) {
            val i = y * gw + x; val l = ArrayList<Int>(4)
            if (right(x, y)) l += i + 1; if (x > 0 && right(x - 1, y)) l += i - 1; if (down(x, y)) l += i + gw; if (y > 0 && down(x, y - 1)) l += i - gw
            if (l.size == 2) { a[i] = l[0]; b[i] = l[1] }
        }
        repeat(8) {
            val ox = px.copyOf(); val oy = py.copyOf()
            for (i in 0 until gn) if (a[i] >= 0) {
                val x = i % gw; val y = i / gw
                if (x != 0 && x != w) px[i] = ox[i] * .5f + (ox[a[i]] + ox[b[i]]) * .25f
                if (y != 0 && y != h) py[i] = oy[i] * .5f + (oy[a[i]] + oy[b[i]]) * .25f
            }
        }
        val sx = 1200f / w; val sy = 750f / h
        val count = part.max() + 1
        val first = IntArray(count) { -1 }
        for (i in part.indices) if (first[part[i]] < 0) first[part[i]] = i
        // Gerichtete Kanten je Feld (Feld liegt rechts), dann zu Ringen verketten
        val next = Array(count) { HashMap<Int, ArrayList<Int>>() }
        for (y in 0 until h) for (x in 0 until w) {
            val c = part[y * w + x]; val i = y * gw + x
            if (cell(x, y - 1) != c) next[c].getOrPut(i) { ArrayList(1) } += i + 1
            if (cell(x + 1, y) != c) next[c].getOrPut(i + 1) { ArrayList(1) } += i + 1 + gw
            if (cell(x, y + 1) != c) next[c].getOrPut(i + 1 + gw) { ArrayList(1) } += i + gw
            if (cell(x - 1, y) != c) next[c].getOrPut(i + gw) { ArrayList(1) } += i
        }
        return List(count) { c ->
            val out = StringBuilder(); val e = next[c]
            while (e.isNotEmpty()) {
                val start = e.keys.first(); var i = start; var open = false
                do {
                    // Jeden zweiten Punkt weglassen, aber Kreuzungen immer behalten: für beide Nachbarn gleich
                    if (a[i] < 0 || (i % gw + i / gw) % 2 == 0) { out.append(if (open) 'L' else 'M').append((px[i] * sx * 10).toInt() / 10f).append(' ').append((py[i] * sy * 10).toInt() / 10f).append(' '); open = true }
                    val l = e.getValue(i); val j = l.removeAt(l.lastIndex); if (l.isEmpty()) e.remove(i)
                    i = j
                } while (i != start && e.containsKey(i))
                out.append("Z ")
            }
            first[c] to out.toString().trim()
        }
    }

    private val known = listOf(
        "Weiß" to 0xF4F4F0, "Hellgrau" to 0xC8CCCE, "Grau" to 0x8A8F94, "Dunkelgrau" to 0x4A4E54, "Schwarz" to 0x181A1E, "Rot" to 0xD0353A, "Dunkelrot" to 0x7E2228, "Rosa" to 0xF2A9BC, "Pink" to 0xDE4E86,
        "Orange" to 0xEE8A3A, "Hautfarbe" to 0xE8BB98, "Gelb" to 0xF4CB42, "Creme" to 0xF4E6C4, "Hellbraun" to 0xBE8C5C, "Braun" to 0x855634, "Dunkelbraun" to 0x4A2E1E, "Hellgrün" to 0xA6CF7C, "Grün" to 0x479A54,
        "Dunkelgrün" to 0x24512F, "Türkis" to 0x3FB2AC, "Hellblau" to 0x9CCBEA, "Blau" to 0x3A78CC, "Dunkelblau" to 0x213A70, "Flieder" to 0xC3AEE4, "Lila" to 0x7C52B4,
    )
    private fun nameOf(c: Int) = known.minBy { (_, k) -> dist(floatArrayOf((k shr 16 and 255).toFloat(), (k shr 8 and 255).toFloat(), (k and 255).toFloat()), (c shr 16 and 255).toFloat(), (c shr 8 and 255).toFloat(), (c and 255).toFloat()) }.first
}
