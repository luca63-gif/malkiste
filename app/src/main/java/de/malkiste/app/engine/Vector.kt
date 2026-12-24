package de.malkiste.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import org.json.JSONArray
import org.json.JSONObject

private fun parse(d: String): Path = PathParser.createPathFromPathData(d)

private fun JSONObject.color(key: String): Int? = if (isNull(key)) null else Color.parseColor(getString(key))

private fun <T> JSONArray.map(f: (JSONObject) -> T): List<T> = List(length()) { f(getJSONObject(it)) }

private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeJoin = Paint.Join.ROUND
    strokeCap = Paint.Cap.ROUND
}

/** Ein Sticker auf einem 200 x 200 großen Blatt. */
class Sticker(val id: String, val name: String, private val shapes: List<Shape>) {
    class Shape(val path: Path, val fill: Int?, val stroke: Int?, val width: Float)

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
    inline fun draw(c: Canvas, fillP: Paint, lineP: Paint, fill: (Int, Region) -> Int) {
        for (i in regions.indices) {
            val r = regions[i]
            fillP.color = fill(i, r)
            c.drawPath(r.path, fillP)
            lineP.strokeWidth = 4f
            c.drawPath(r.path, lineP)
        }
        drawDeco(c, fillP, lineP)
    }

    fun drawDeco(c: Canvas, fillP: Paint, lineP: Paint) {
        for (d in deco) {
            d.fill?.let { fillP.color = it; c.drawPath(d.path, fillP) }
            if (d.width > 0) { lineP.strokeWidth = d.width; c.drawPath(d.path, lineP) }
        }
    }

    fun render(width: Int, filled: Set<Int>): Bitmap {
        val b = Bitmap.createBitmap(width, width * H / W, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(width / W.toFloat(), width / W.toFloat())
        draw(c, Paint(Paint.ANTI_ALIAS_FLAG), linePaint()) { i, r -> if (i in filled) palette[r.n - 1] else Color.WHITE }
        return b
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
    lateinit var stickers: List<Sticker>
        private set
    lateinit var motifs: List<Motif>
        private set

    fun load(ctx: Context) {
        fun read(name: String) = JSONArray(ctx.assets.open(name).bufferedReader().use { it.readText() })
        stickers = read("stickers.json").map { o ->
            Sticker(o.getString("id"), o.getString("name"), o.getJSONArray("sh").map { s ->
                Sticker.Shape(parse(s.getString("d")), s.color("f"), s.color("s"), s.getDouble("w").toFloat())
            })
        }
        motifs = read("motifs.json").map { o ->
            val pal = o.getJSONArray("pal"); val names = o.getJSONArray("names")
            Motif(
                o.getString("id"), o.getString("name"), o.getInt("level"),
                List(pal.length()) { Color.parseColor(pal.getString(it)) }, List(names.length()) { names.getString(it) },
                o.getJSONArray("regions").map { r ->
                    val p = parse(r.getString("d"))
                    if (r.has("c")) p.op(parse(r.getString("c")), Path.Op.INTERSECT)
                    Region(r.getInt("n"), p)
                },
                o.getJSONArray("deco").map { d -> Deco(parse(d.getString("d")), d.color("fill"), d.getDouble("w").toFloat()) },
            )
        }
    }

    fun sticker(id: String) = stickers.firstOrNull { it.id == id } ?: stickers.first()
    fun motif(id: String) = motifs.firstOrNull { it.id == id }
}
