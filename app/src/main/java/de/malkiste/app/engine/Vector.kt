package de.malkiste.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import androidx.core.graphics.PathParser
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

private fun parse(d: String): Path = PathParser.createPathFromPathData(d)

private fun JSONObject.color(key: String): Int? = if (isNull(key)) null else Color.parseColor(getString(key))

private fun <T> JSONArray.map(f: (JSONObject) -> T): List<T> = List(length()) { f(getJSONObject(it)) }

// Vorschaubilder entstehen gleichzeitig auf mehreren Threads, deshalb hat jeder Thread eigene Farbpinsel
private val fillPaints = ThreadLocal.withInitial { Paint(Paint.ANTI_ALIAS_FLAG) }
private val strokePaints = ThreadLocal.withInitial { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND } }
private val fillPaint get() = fillPaints.get()!!
private val strokePaint get() = strokePaints.get()!!

/** Macht aus einer Zeichnung auf Weiß eine durchsichtige: Weiß verschwindet, Linien behalten ihre Farbe. */
fun whiteToClear(b: Bitmap): Bitmap {
    val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    for (i in px.indices) {
        val c = px[i]; val r = c shr 16 and 255; val g = c shr 8 and 255; val u = c and 255
        val a = 255 - minOf(r, g, u)
        fun ch(v: Int) = if (a == 0) 0 else ((v - 255 + a) * 255 / a).coerceIn(0, 255)
        px[i] = (a shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(u)
    }
    return Bitmap.createBitmap(px, b.width, b.height, Bitmap.Config.ARGB_8888)
}

/**
 * Eine Figur auf einem 200 x 200 großen Blatt. Sie dient als Sticker, als Ausmalbild, als Punkte-Rätsel und als
 * Vorlage zum Zeichnenlernen. [steps] nennt je Lernschritt, bis zu welcher Form gezeichnet wird.
 */
class Sticker(val id: String, val name: String, val cat: String, val steps: List<Int>, private val shapes: List<Shape>) {
    class Shape(val path: Path, val fill: Int?, val stroke: Int?, val width: Float) {
        val dark get() = fill != null && stroke == null && Color.luminance(fill) < .08f
    }

    /** Nur die Linien. Formen ab [from] bekommen die Farbe [accent], verdeckte Linien fallen weg. */
    fun drawLines(c: Canvas, cx: Float, cy: Float, size: Float, until: Int = shapes.size, from: Int = until, accent: Int = Motif.INK, old: Int = Motif.INK, line: Float = 1f) {
        c.save()
        c.translate(cx - size / 2, cy - size / 2)
        c.scale(size / 200f, size / 200f)
        for (i in 0 until until) {
            val s = shapes[i]; val col = if (i >= from) accent else old
            if (s.fill == null && s.stroke == Color.WHITE) continue
            s.fill?.let { fillPaint.color = if (s.dark) col else Color.WHITE; c.drawPath(s.path, fillPaint) }
            if (!s.dark) { strokePaint.color = col; strokePaint.strokeWidth = (if (s.stroke == null) 3f else minOf(s.width, 5f)) * line; c.drawPath(s.path, strokePaint) }
        }
        c.restore()
    }

    /** Linien als durchsichtiges Bild, mittig auf einem Blatt. */
    fun lineSheet(w: Int, h: Int, cx: Float = w / 2f, cy: Float = h / 2f, size: Float = h * .9f, until: Int = shapes.size, from: Int = until, accent: Int = Motif.INK, old: Int = Motif.INK, line: Float = .7f): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(Color.WHITE); drawLines(this, cx, cy, size, until, from, accent, old, line) }
        return whiteToClear(b)
    }

    /** Punkte auf dem Umriss, im Uhrzeigersinn, Ecken bevorzugt. Dazu die Richtung nach außen für die Zahl. */
    fun dots(n: Int): List<Dot> {
        val all = Path()
        for (s in shapes) if (s.fill != null) all.op(s.path, Path.Op.UNION)
        val pm = PathMeasure(all, true); var best = 0f; var k = 0; var at = 0
        do { if (pm.length > best) { best = pm.length; at = k }; k++ } while (pm.nextContour())
        val m = PathMeasure(all, true); repeat(at) { m.nextContour() }
        val fine = 900; val p = FloatArray(2); val xs = FloatArray(fine); val ys = FloatArray(fine)
        for (i in 0 until fine) { m.getPosTan(best * i / fine, p, null); xs[i] = p[0]; ys[i] = p[1] }
        fun at(i: Int) = Math.floorMod(i, fine)
        fun apart(i: Int, j: Int) = kotlin.math.hypot(xs[at(i)] - xs[at(j)], ys[at(i)] - ys[at(j)])
        // Wie eckig ist es an jeder Stelle?
        val bend = FloatArray(fine) { i ->
            val u = at(i - 7); val v = at(i + 7)
            val ux = xs[i] - xs[u]; val uy = ys[i] - ys[u]; val vx = xs[v] - xs[i]; val vy = ys[v] - ys[i]
            kotlin.math.abs(kotlin.math.atan2(ux * vy - uy * vx, ux * vx + uy * vy))
        }
        // Erst die deutlichen Ecken, die schärfste zuerst, dann die Strecken dazwischen gleichmäßig füllen
        val step = fine / n.toFloat(); val space = maxOf(9f, best / n * .5f)
        val corners = ArrayList<Int>()
        for (i in (0 until fine).filter { bend[it] > .6f }.sortedByDescending { bend[it] }) if (corners.none { apart(it, i) < space }) corners += i
        if (corners.isEmpty()) corners += (0 until fine).minBy { ys[it] }
        corners.sort()
        val picks = ArrayList<Int>()
        for ((k, c) in corners.withIndex()) {
            val len = (if (k == corners.lastIndex) corners[0] + fine else corners[k + 1]) - c
            val parts = maxOf(1, Math.round(len / step))
            for (q in 0 until parts) { val i = at(c + len * q / parts); if (picks.none { apart(it, i) < 8f }) picks += i }
        }
        var area = 0f; for (i in 0 until fine) { val j = (i + 1) % fine; area += xs[i] * ys[j] - xs[j] * ys[i] }
        val dir = if (area > 0) 1 else -1
        if (dir < 0) picks.reverse()
        val top = picks.indices.minBy { ys[picks[it]] }
        return List(picks.size) { q ->
            val i = picks[(top + q) % picks.size]
            val dx = (xs[at(i + 9)] - xs[at(i - 9)]) * dir; val dy = (ys[at(i + 9)] - ys[at(i - 9)]) * dir; val l = kotlin.math.hypot(dx, dy).coerceAtLeast(.01f)
            Dot(xs[i], ys[i], dy / l, -dx / l)
        }.also(::spread)
    }

    /** Stellt jede Zahl dorthin, wo sie weder Punkte noch andere Zahlen verdeckt, am liebsten nach außen. */
    private fun spread(dots: List<Dot>) {
        val far = if (dots.size > 34) 6.6f else 7.8f
        for ((i, d) in dots.withIndex()) {
            var best = Float.MAX_VALUE; var bx = d.nx; var by = d.ny
            for (k in 0 until 16) {
                val a = k * Math.PI / 8; val ux = (d.nx * Math.cos(a) - d.ny * Math.sin(a)).toFloat(); val uy = (d.nx * Math.sin(a) + d.ny * Math.cos(a)).toFloat()
                val x = d.x + ux * far; val y = d.y + uy * far
                var cost = minOf(k, 16 - k) * .12f
                // Zahlen sind breiter als hoch
                for ((j, o) in dots.withIndex()) if (j != i) {
                    cost += maxOf(0f, 6f - kotlin.math.hypot((x - o.x) * .8f, y - o.y)) * 1.5f
                    if (j < i) cost += maxOf(0f, 8.5f - kotlin.math.hypot((x - o.x - o.nx * far) * .75f, (y - o.y - o.ny * far) * 1.15f))
                }
                if (cost < best) { best = cost; bx = ux; by = uy }
            }
            d.nx = bx; d.ny = by
        }
    }
    class Dot(val x: Float, val y: Float, var nx: Float, var ny: Float)

    fun draw(c: Canvas, cx: Float, cy: Float, size: Float) {
        c.save()
        c.translate(cx - size / 2, cy - size / 2)
        c.scale(size / 200f, size / 200f)
        for (s in shapes) {
            s.fill?.let { fillPaint.color = it; c.drawPath(s.path, fillPaint) }
            s.stroke?.let { strokePaint.color = it; strokePaint.strokeWidth = s.width; c.drawPath(s.path, strokePaint) }
        }
        c.restore()
    }
}

class Region(val n: Int, val path: Path)
class Deco(val path: Path, val fill: Int?, val width: Float)

/** Eine Zahl im Bild: Mittelpunkt und freier Radius auf dem Motivblatt. */
class Label(val region: Int, val x: Float, val y: Float, val r: Float)

/** Ein Malen-nach-Zahlen-Motiv auf einem 1200 x 750 großen Blatt. */
class Motif(
    val id: String,
    val name: String,
    val level: Int,
    val palette: List<Int>,
    val colorNames: List<String>,
    val regions: List<Region>,
    val deco: List<Deco>,
) {
    val hit: HitMap by lazy { HitMap(this) }

    /** Malt das Motiv in Blattkoordinaten. [fill] liefert die Farbe je Feld. */
    inline fun draw(c: Canvas, fillP: Paint, lineP: Paint, blank: Boolean = false, fill: (Int, Region) -> Int) {
        for (i in regions.indices) {
            val r = regions[i]
            fillP.color = fill(i, r)
            c.drawPath(r.path, fillP)
            lineP.strokeWidth = 4f
            c.drawPath(r.path, lineP)
        }
        drawDeco(c, fillP, lineP, blank)
    }

    /** [blank]: für Ausmalbilder. Bunte Verzierungen werden weiß mit Umriss, damit man sie selbst ausmalen kann. */
    fun drawDeco(c: Canvas, fillP: Paint, lineP: Paint, blank: Boolean = false) {
        for (d in deco) {
            val f = d.fill
            if (blank && f != null && f != Color.WHITE && Color.luminance(f) > .05f) {
                fillP.color = Color.WHITE; c.drawPath(d.path, fillP)
                lineP.strokeWidth = maxOf(d.width, 3f); c.drawPath(d.path, lineP)
                continue
            }
            d.fill?.let { fillP.color = it; c.drawPath(d.path, fillP) }
            if (d.width > 0) { lineP.strokeWidth = d.width; c.drawPath(d.path, lineP) }
        }
    }

    fun render(width: Int, filled: Set<Int>, blank: Boolean = false): Bitmap {
        val b = Bitmap.createBitmap(width, width * H / W, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(width / W.toFloat(), width / W.toFloat())
        draw(c, Paint(Paint.ANTI_ALIAS_FLAG), linePaint(), blank) { i, r -> if (i in filled) palette[r.n - 1] else Color.WHITE }
        return b
    }

    /** Nur die Linien, durchsichtig, für ein Blatt der Größe [w] x [h]. */
    fun lineSheet(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val k = max(w / W.toFloat(), h / H.toFloat())
        Canvas(b).apply { drawColor(Color.WHITE); translate((w - W * k) / 2, (h - H * k) / 2); scale(k, k); draw(this, Paint(Paint.ANTI_ALIAS_FLAG), linePaint(), true) { _, _ -> Color.WHITE } }
        return whiteToClear(b)
    }

    companion object {
        const val W = 1200
        const val H = 750
        const val INK = 0xFF1B2424.toInt()
        fun linePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = INK
        }
    }
}

/** Weiß, welches Feld an welcher Stelle sichtbar ist, und wo die Zahlen gut lesbar sitzen. */
class HitMap(m: Motif) {
    private val w = 900
    private val h = w * Motif.H / Motif.W
    private val scale = w / Motif.W.toFloat()
    private val ids: IntArray
    val labels: List<Label>

    init {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b).apply { scale(scale, scale) }
        // Ohne Kantenglättung: gemischte Farben am Rand wären sonst falsche Feldnummern
        val p = Paint().apply { isAntiAlias = false }
        m.regions.forEachIndexed { i, r -> p.color = Color.BLACK or (i + 1); c.drawPath(r.path, p) }
        ids = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        for (i in ids.indices) ids[i] = (ids[i] and 0xFFFFFF) - 1
        // Augen, Münder usw. sperren, damit keine Zahl darunter landet
        val line = Paint().apply { isAntiAlias = false; style = Paint.Style.STROKE; color = Color.BLACK }
        p.color = Color.BLACK
        for (d in m.deco) {
            if (d.fill != null) c.drawPath(d.path, p)
            if (d.width > 0) { line.strokeWidth = d.width; c.drawPath(d.path, line) }
        }
        val free = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        for (i in free.indices) free[i] = (free[i] and 0xFFFFFF) - 1
        b.recycle()
        labels = findLabels(free)
    }

    private fun findLabels(id: IntArray): List<Label> {
        val n = w * h
        val dist = IntArray(n)
        fun edge(i: Int, x: Int, y: Int) = x == 0 || y == 0 || x == w - 1 || y == h - 1 ||
            id[i - 1] != id[i] || id[i + 1] != id[i] || id[i - w] != id[i] || id[i + w] != id[i]
        for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; dist[i] = if (edge(i, x, y)) 3 else 1 shl 20 }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            dist[i] = minOf(dist[i], minOf(dist[i - 1] + 3, dist[i - w] + 3, minOf(dist[i - w - 1] + 4, dist[i - w + 1] + 4)))
        }
        for (y in h - 2 downTo 1) for (x in w - 2 downTo 1) {
            val i = y * w + x
            dist[i] = minOf(dist[i], minOf(dist[i + 1] + 3, dist[i + w] + 3, minOf(dist[i + w + 1] + 4, dist[i + w - 1] + 4)))
        }
        // zusammenhängende Stücke jedes Feldes, je Stück die Stelle mit dem meisten Platz
        val seen = BooleanArray(n)
        val q = IntArray(n)
        val parts = HashMap<Int, MutableList<Label>>()
        for (s in 0 until n) {
            if (seen[s] || id[s] < 0) continue
            var head = 0; var tail = 0; var best = s
            q[tail++] = s; seen[s] = true
            while (head < tail) {
                val i = q[head++]
                if (dist[i] > dist[best]) best = i
                val x = i % w
                if (x > 0 && !seen[i - 1] && id[i - 1] == id[s]) { seen[i - 1] = true; q[tail++] = i - 1 }
                if (x < w - 1 && !seen[i + 1] && id[i + 1] == id[s]) { seen[i + 1] = true; q[tail++] = i + 1 }
                if (i >= w && !seen[i - w] && id[i - w] == id[s]) { seen[i - w] = true; q[tail++] = i - w }
                if (i < n - w && !seen[i + w] && id[i + w] == id[s]) { seen[i + w] = true; q[tail++] = i + w }
            }
            parts.getOrPut(id[s]) { mutableListOf() } += Label(id[s], (best % w + .5f) / scale, (best / w + .5f) / scale, dist[best] / 3f / scale)
        }
        return parts.values.flatMap { l ->
            val big = l.maxBy { it.r }
            l.filter { it === big || it.r >= 16f }
        }
    }

    fun at(x: Float, y: Float): Int {
        val px = (x * scale).toInt(); val py = (y * scale).toInt()
        return if (px in 0 until w && py in 0 until h) ids[py * w + px] else -1
    }

    /** Das Feld unter dem Finger, oder das nächste passende in der Nähe. Hilft bei winzigen Feldern. */
    fun near(x: Float, y: Float, radius: Float, ok: (Int) -> Boolean): Int {
        val hit = at(x, y)
        if (hit >= 0 && ok(hit)) return hit
        for (ring in 1..4) for (a in 0 until 12) {
            val t = a * Math.PI / 6
            val i = at(x + (Math.cos(t) * radius * ring / 4).toFloat(), y + (Math.sin(t) * radius * ring / 4).toFloat())
            if (i >= 0 && ok(i)) return i
        }
        return hit
    }
}

object Art {
    private lateinit var ctx: Context
    private fun read(name: String) = JSONArray(ctx.assets.open(name).bufferedReader().use { it.readText() })
    fun load(c: Context) { ctx = c }

    val stickers: List<Sticker> by lazy {
        read("stickers.json").map { o ->
            val st = o.getJSONArray("st")
            Sticker(o.getString("id"), o.getString("name"), o.getString("cat"), List(st.length()) { st.getInt(it) }, o.getJSONArray("sh").map { s ->
                Sticker.Shape(parse(s.getString("d")), s.color("f"), s.color("s"), s.getDouble("w").toFloat())
            })
        }
    }
    val categories by lazy { stickers.map { it.cat }.distinct() }
    /** Figuren mit genug Schritten zum Nachzeichnen. */
    val lessons by lazy { stickers.filter { it.steps.size >= 4 } }
    val motifs: List<Motif> by lazy { read("motifs.json").map(::motifFrom) }

    fun motifFrom(o: JSONObject): Motif {
        val pal = o.getJSONArray("pal"); val names = o.getJSONArray("names")
        return Motif(
            o.getString("id"), o.getString("name"), o.getInt("level"),
            List(pal.length()) { Color.parseColor(pal.getString(it)) }, List(names.length()) { names.getString(it) },
            o.getJSONArray("regions").map { r ->
                val p = parse(r.getString("d"))
                if (r.has("c")) p.op(parse(r.getString("c")), Path.Op.INTERSECT)
                if (r.has("eo")) p.fillType = Path.FillType.EVEN_ODD
                Region(r.getInt("n"), p)
            },
            o.getJSONArray("deco").map { d -> Deco(parse(d.getString("d")), d.color("fill"), d.getDouble("w").toFloat()) },
        )
    }

    fun sticker(id: String) = stickers.firstOrNull { it.id == id } ?: stickers.first()
    fun motif(id: String) = motifs.firstOrNull { it.id == id }

    /** Punkte-Rätsel: Figur und Zahl der Punkte, nach Stufe. */
    val riddles = listOf(
        "Leicht" to listOf("herz" to 12, "stern" to 10, "apfel" to 14, "fisch" to 14, "mond" to 14, "haus" to 12, "eis" to 16, "tanne" to 16, "pilz" to 18),
        "Mittel" to listOf("katze" to 26, "rakete" to 26, "auto" to 26, "schiff" to 28, "schmetterling" to 32, "wal" to 28, "krone" to 26, "geist" to 30, "hase" to 32),
        "Schwer" to listOf("dino" to 46, "einhorn" to 50, "drache" to 56, "flugzeug" to 44, "schloss" to 54, "krake" to 52, "traktor" to 46, "sonne" to 48, "elefant" to 48),
    )
}
