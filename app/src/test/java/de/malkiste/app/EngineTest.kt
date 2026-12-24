package de.malkiste.app

import de.malkiste.app.engine.FillPattern
import de.malkiste.app.engine.FloodFill
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PhotoMotif
import de.malkiste.app.engine.Points
import de.malkiste.app.engine.ShapeSnap
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class EngineTest {

    private val w = 400
    private val h = 300
    private val black = FloodFill.raw(0xFF000000.toInt())
    private val red = FloodFill.raw(0xFFFF0000.toInt())

    /** Kasten von (50,50) bis (350,250), Linie 6 breit, mit einer Lücke von [gap] in der oberen Kante. */
    private fun frame(gap: Int) = IntArray(w * h).also { px ->
        for (y in 0 until h) for (x in 0 until w) {
            val inOuter = x in 50..350 && y in 50..250; val inInner = x in 56..344 && y in 56..244
            if (inOuter && !inInner && !(y < 56 && x in 200 until 200 + gap)) px[y * w + x] = black
        }
    }

    private fun run(px: IntArray, x: Int, y: Int) = px.copyOf().also { FloodFill.fill(px, it, w, h, x, y, 0xFFFF0000.toInt(), FillPattern.SOLID) }

    @Test fun `geschlossene Flaeche wird bis an die Linie gefuellt und nicht darueber hinaus`() {
        val out = run(frame(0), 200, 150)
        assertEquals(red, out[150 * w + 200]); assertEquals(red, out[56 * w + 56]); assertEquals(red, out[244 * w + 344])
        assertEquals(black, out[52 * w + 100]); assertEquals(0, out[20 * w + 20])
    }

    @Test fun `kleine Luecke laeuft nicht aus`() {
        val out = run(frame(9), 200, 150)
        assertEquals(red, out[56 * w + 56]); assertEquals(0, out[20 * w + 20]); assertEquals(0, out[46 * w + 100])
    }

    @Test fun `grosse Luecke laeuft aus`() = assertEquals(red, run(frame(60), 200, 150)[20 * w + 20])

    @Test fun `schmale Flaeche laesst sich trotz Lueckenschutz fuellen`() {
        val px = IntArray(w * h)
        for (y in 0 until h) { px[y * w + 100] = black; px[y * w + 105] = black }
        val out = run(px, 102, 100)
        assertEquals(red, out[10 * w + 103]); assertEquals(0, out[10 * w + 110]); assertEquals(0, out[10 * w + 90])
    }

    @Test fun `halbdurchsichtige Kante bekommt Farbe darunter`() {
        val px = frame(0)
        val soft = 0x80 shl 24 // halbes Schwarz, vormultipliziert
        for (x in 56..344) px[56 * w + x] = soft
        val c = run(px, 200, 150)[56 * w + 200]
        assertEquals(255, c ushr 24); assertTrue((c and 0xFF) in 120..135)
    }

    @Test fun `Umfaerben laesst keinen Saum der alten Farbe`() {
        val once = run(frame(0), 200, 150)
        val twice = once.copyOf()
        FloodFill.fill(once, twice, w, h, 200, 150, 0xFF0000FF.toInt(), FillPattern.SOLID)
        assertTrue(twice.none { it == red })
    }

    @Test fun `ausserhalb des Blatts passiert nichts`() = assertNull(FloodFill.fill(IntArray(w * h), IntArray(w * h), w, h, -1, 5, 0, FillPattern.SOLID))

    private val rnd = Random(3)
    private fun pts(n: Int, f: (Float) -> Pair<Double, Double>) = Points().apply { for (i in 0 until n) { val (x, y) = f(i / (n - 1f)); add((x + rnd.nextDouble(-4.0, 4.0)).toFloat(), (y + rnd.nextDouble(-4.0, 4.0)).toFloat(), .5f) } }
    private fun poly(vararg c: Pair<Int, Int>) = pts(160) { t ->
        val k = (t * c.size).coerceAtMost(c.size - .001f); val i = k.toInt(); val u = k - i; val a = c[i]; val b = c[(i + 1) % c.size]
        (a.first + (b.first - a.first) * u.toDouble()) to (a.second + (b.second - a.second) * u.toDouble())
    }

    @Test fun `krakeliger Kreis wird rund`() {
        val o = ShapeSnap.snap(pts(120) { t -> 500 + 200 * cos(t * 6.1) to 400 + 185 * sin(t * 6.1) })!!.points()
        val r = (0 until o.count).map { hypot(o.x(it) - 500, o.y(it) - 400) }
        assertTrue("${r.min()}..${r.max()}", r.max() - r.min() < 14)
    }

    @Test fun `fast waagerechte Linie wird gerade`() {
        val o = ShapeSnap.snap(pts(60) { t -> 100 + 600.0 * t to 300 + 20.0 * t })!!.points()
        assertTrue(abs(o.y(0) - o.y(o.count - 1)) < 1)
    }

    @Test fun `Rechteck und Dreieck behalten ihre Ecken`() {
        val q = ShapeSnap.snap(poly(100 to 100, 500 to 104, 497 to 380, 103 to 377))!!.points()
        assertTrue((0 until q.count).all { i -> minOf(abs(q.x(i) - 98), abs(q.x(i) - 502), abs(q.y(i) - 98), abs(q.y(i) - 382)) < 8 })
        val d = ShapeSnap.snap(poly(300 to 100, 500 to 400, 100 to 400))!!.points()
        assertTrue((0 until d.count).any { hypot(d.x(it) - 300, d.y(it) - 100) < 14 })
        assertTrue((0 until d.count).none { d.y(it) < 180 && abs(d.x(it) - 300) > 90 })
    }

    @Test fun `Welle bleibt Welle`() = assertNull(ShapeSnap.snap(pts(120) { t -> 100 + 600.0 * t to 300 + 120 * sin(t * 4 * PI) }))

    @Test fun `Filmschritte ueberstehen Speichern und Laden`() {
        val ops = listOf(
            Op.Stroke(1, Tool.WATER, 0xFF112233.toInt(), 12.5f, Symmetry.MANDALA, 99, Points().apply { add(1f, 2f, .3f); add(4f, 5f, .6f) }),
            Op.Fill(0, 7, 8, -1, FillPattern.WATER), Op.Stamp(0, "stern", 1f, 2f, 3f, 45f), Op.Lift(2), Op.Cut(0, Points().apply { add(1f, 2f, 1f) }), Op.Paste(0, 1f, 2f, 3f, 4f), Op.Text(2, "Größe ß", 1f, 2f, 3f, 5), Op.Clear(0), Op.AddLayer(1), Op.RemoveLayer(1),
        )
        val b = ByteArrayOutputStream().also { o -> DataOutputStream(o).use { Op.write(it, ops) } }.toByteArray()
        val back = Op.read(DataInputStream(ByteArrayInputStream(b)))
        assertEquals(ops.map { it::class }, back.map { it::class })
        val s = back[0] as Op.Stroke
        assertEquals(Tool.WATER, s.tool); assertEquals(Symmetry.MANDALA, s.symmetry); assertEquals(2, s.pts.count); assertEquals(.6f, s.pts.p(1))
        assertEquals("Größe ß", back.filterIsInstance<Op.Text>().single().text); assertEquals(45f, (back[2] as Op.Stamp).rot)
    }

    @Test fun `Aufnahme aus Version 1 laesst sich noch lesen`() {
        val b = ByteArrayOutputStream().also { o -> DataOutputStream(o).run {
            writeInt(1); writeInt(2)
            writeByte(3); writeByte(0); writeUTF("herz"); writeFloat(5f); writeFloat(6f); writeFloat(7f)
            writeByte(4); writeByte(1); writeUTF("Hallo"); writeFloat(1f); writeFloat(2f); writeFloat(3f); writeInt(9)
        } }.toByteArray()
        val l = Op.read(DataInputStream(ByteArrayInputStream(b)))
        assertEquals(0f, (l[0] as Op.Stamp).rot); assertEquals("Hallo", (l[1] as Op.Text).text); assertEquals(9, (l[1] as Op.Text).color)
    }

    @Test fun `Sticker findet seine Ebene nach Einfuegen und Loeschen wieder`() {
        val st = Op.Stamp(1, "herz", 0f, 0f, 1f)
        assertEquals(2, Op.layerNow(listOf(st, Op.AddLayer(1)), 0)); assertEquals(0, Op.layerNow(listOf(st, Op.RemoveLayer(0)), 0))
        assertEquals(-1, Op.layerNow(listOf(st, Op.RemoveLayer(1)), 0)); assertEquals(-1, Op.layerNow(listOf(st, Op.Lift(0)), 0)); assertEquals(-1, Op.layerNow(listOf(st, Op.Clear(1)), 0))
    }

    @Test fun `jeder Fuellstil zeigt mindestens zwei Farben und deckt`() {
        for (p in FillPattern.entries) for (c in listOf(0xFFE5484D.toInt(), 0xFF161D1D.toInt(), -1)) {
            val px = IntArray(200 * 200) { p.color(it % 200, it / 200, c, FillPattern.light(c), 0, 0, 200, 200) }
            assertTrue("${p.name} durchsichtig", px.all { it ushr 24 == 255 })
            if (p != FillPattern.SOLID) assertTrue("${p.name} einfarbig", px.distinct().size > 1)
        }
    }

    // ---------- Formen, so wie Kinder sie malen ----------

    private class Case(val kind: ShapeSnap.Kind, val corners: List<Pair<Double, Double>>?, val curve: ((Double) -> Pair<Double, Double>)? = null, val maxTurn: Double = PI)

    private fun regular(n: Int) = List(n) { cos(it * 2 * PI / n) to sin(it * 2 * PI / n) }

    private fun child(c: Case, r: Random): Points {
        val size = r.nextDouble(90.0, 320.0); val turn = r.nextDouble(-c.maxTurn, c.maxTurn); val start = r.nextDouble()
        val open = r.nextDouble(-.035, .035) // Lücke oder Überstand am Ende
        val f1 = r.nextDouble(2.0, 4.0); val f2 = r.nextDouble(5.0, 9.0); val p1 = r.nextDouble(6.0); val p2 = r.nextDouble(6.0); val dir = if (r.nextBoolean()) 1 else -1
        val wob = c.corners?.map { r.nextDouble(-.05, .05) to r.nextDouble(-.05, .05) }
        fun at(t0: Double): Pair<Double, Double> {
            val t = ((t0 % 1) + 1) % 1
            c.curve?.let { return it(t) }
            val l = c.corners!!; val k = t * l.size; val i = k.toInt() % l.size; val u = k - k.toInt(); val a = l[i]; val b = l[(i + 1) % l.size]; val wa = wob!![i]; val wb = wob[(i + 1) % l.size]
            return (a.first + wa.first + (b.first + wb.first - a.first - wa.first) * u) to (a.second + wa.second + (b.second + wb.second - a.second - wa.second) * u)
        }
        return Points().apply {
            for (i in 0..150) {
                val t = i / 150.0
                val (x, y) = at(start + dir * t * (1 + open))
                val nx = x + .018 * sin(f1 * 2 * PI * t + p1) + .008 * sin(f2 * 2 * PI * t + p2); val ny = y + .018 * cos(f1 * 2 * PI * t + p2) + .008 * cos(f2 * 2 * PI * t + p1)
                add((800 + size * (nx * cos(turn) - ny * sin(turn))).toFloat() + r.nextFloat() * 2, (600 + size * (nx * sin(turn) + ny * cos(turn))).toFloat() + r.nextFloat() * 2, .5f)
            }
        }
    }

    @Test fun `Formen werden erkannt, auch schief und wackelig`() {
        val K = ShapeSnap.Kind.entries.associateBy { it.name }
        val cases = listOf(
            Case(K["CIRCLE"]!!, null, { cos(it * 2 * PI) to sin(it * 2 * PI) }), Case(K["ELLIPSE"]!!, null, { cos(it * 2 * PI) to .6 * sin(it * 2 * PI) }),
            Case(K["TRIANGLE"]!!, regular(3)), Case(K["TRIANGLE"]!!, listOf(-1.0 to .5, 1.0 to .5, -.6 to -.7)), Case(K["SQUARE"]!!, regular(4)),
            Case(K["RECTANGLE"]!!, listOf(-1.0 to -.6, 1.0 to -.6, 1.0 to .6, -1.0 to .6)), Case(K["RHOMBUS"]!!, listOf(0.0 to -1.0, .6 to 0.0, 0.0 to 1.0, -.6 to 0.0)),
            Case(K["PARALLELOGRAM"]!!, listOf(-1.0 to .5, .5 to .5, 1.0 to -.5, -.5 to -.5)), Case(K["TRAPEZOID"]!!, listOf(-1.0 to .6, 1.0 to .6, .45 to -.6, -.45 to -.6)),
            Case(K["PENTAGON"]!!, regular(5)), Case(K["HEXAGON"]!!, regular(6)), Case(K["OCTAGON"]!!, regular(8)),
            Case(K["STAR"]!!, List(10) { val q = if (it % 2 == 0) 1.0 else .45; q * cos(it * PI / 5) to q * sin(it * PI / 5) }), Case(K["STAR"]!!, List(5) { cos(it * 4 * PI / 5) to sin(it * 4 * PI / 5) }),
            Case(K["HEART"]!!, null, { val a = it * 2 * PI; val x = sin(a); x * x * x * 1.0 to -(13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)) / 16 }, .4),
        )
        val out = StringBuilder(); var bad = 0
        for ((n, c) in cases.withIndex()) {
            val r = Random(100 + n); val got = List(60) { ShapeSnap.snap(child(c, r))?.kind }
            val hit = got.count { it == c.kind }
            out.append("%-14s %2d von 60  %s\n".format(c.kind, hit, got.filter { it != c.kind }.groupingBy { it }.eachCount()))
            if (hit < 50) bad++
        }
        println(out)
        assertEquals(out.toString(), 0, bad)
    }

    @Test fun `Pfeil in einem Zug`() {
        val r = Random(4); var hit = 0
        repeat(40) {
            val a = r.nextDouble(-PI, PI); val l = r.nextDouble(150.0, 500.0)
            val c = listOf(0.0 to 0.0, 1.0 to 0.0, .74 to -.2, 1.0 to .01, .75 to .21).map { (x, y) -> (600 + l * (x * cos(a) - y * sin(a))) to (600 + l * (x * sin(a) + y * cos(a))) }
            val p = Points(); for (i in 0 until 4) for (k in 0..24) { val u = k / 24.0; p.add((c[i].first + (c[i + 1].first - c[i].first) * u + r.nextDouble(-3.0, 3.0)).toFloat(), (c[i].second + (c[i + 1].second - c[i].second) * u + r.nextDouble(-3.0, 3.0)).toFloat(), .5f) }
            if (ShapeSnap.snap(p)?.kind == ShapeSnap.Kind.ARROW) hit++
        }
        assertTrue("$hit von 40", hit >= 36)
    }

    @Test fun `Gekritzel und Spirale bleiben, wie sie sind`() {
        assertNull(ShapeSnap.snap(pts(200) { t -> 500 + 250 * t * cos(t * 6 * PI) to 400 + 250 * t * sin(t * 6 * PI) }))
        val o = ShapeSnap.snap(pts(200) { t -> 500 + 200 * sin(t * 14.0) to 400 + 200 * sin(t * 19.0 + 1) }); assertNull("${o?.kind}", o)
    }

    @Test fun `Form laesst sich drehen und vergroessern`() {
        val f = ShapeSnap.snap(poly(100 to 100, 500 to 104, 497 to 380, 103 to 377))!!
        val o = f.points(2f, (PI / 2).toFloat()); val xs = (0 until o.count).map { o.x(it) }; val ys = (0 until o.count).map { o.y(it) }
        assertEquals(560f, xs.max() - xs.min(), 24f); assertEquals(800f, ys.max() - ys.min(), 24f); assertEquals(f.cx, (xs.max() + xs.min()) / 2, 2f)
        val l = ShapeSnap.snap(pts(60) { t -> 100 + 400.0 * t to 300 + 160.0 * t })!!.lineTo(100f, 700f)
        assertEquals(l.x(0), l.x(l.count - 1), 1f)
    }

    // ---------- Foto in Zahlenbild ----------

    @Test fun `Foto wird zu Feldern, die das Blatt lueckenlos bedecken`() {
        val w = 160; val h = 100; val r = Random(2)
        val px = IntArray(w * h) { val x = it % w; val y = it / w; val n = r.nextInt(-14, 15); val (a, b, c) = if (hypot(x - 80f, y - 50f) < 30) Triple(220, 60, 50) else if (y > 70) Triple(60, 150, 70) else Triple(140, 190, 235)
            (255 shl 24) or ((a + n).coerceIn(0, 255) shl 16) or ((b + n).coerceIn(0, 255) shl 8) or (c + n).coerceIn(0, 255)
        }
        val m = PhotoMotif.make(px, w, h, PhotoMotif.Level("", 8, 100, 3))
        assertEquals(3, m.fields.size); assertEquals(3, m.palette.size); assertEquals(3, m.names.distinct().size)
        // Die Flächen aller Ringe ergeben zusammen genau das Blatt
        var sum = 0.0
        for (f in m.fields) { var part = 0.0; for (ring in f.path.split("Z")) { val v = Regex("-?[0-9.]+").findAll(ring).map { it.value.toDouble() }.toList(); if (v.size < 6) continue; val n = v.size / 2; for (i in 0 until n) { val j = (i + 1) % n; part += v[2 * i] * v[2 * j + 1] - v[2 * j] * v[2 * i + 1] } }; sum += part / 2 }
        assertEquals(1200.0 * 750, abs(sum), 9000.0)
    }

    @org.junit.Test
    fun versionsCompareNumberByNumber() {
        fun n(a: String, b: String) = de.malkiste.app.data.newerVersion(a, b)
        org.junit.Assert.assertTrue(n("2.10", "2.9") && n("v2.3", "2.2") && n("3", "2.9") && n("2.2.1", "2.2"))
        org.junit.Assert.assertFalse(n("2.2", "2.2") || n("2.1", "2.2") || n("2.2", "2.2.0") || n("kaputt", "2.2"))
    }
}
