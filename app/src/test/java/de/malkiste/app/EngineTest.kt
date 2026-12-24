package de.malkiste.app

import de.malkiste.app.engine.FillPattern
import de.malkiste.app.engine.FloodFill
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.Points
import de.malkiste.app.engine.ShapeSnap
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        val o = ShapeSnap.snap(pts(120) { t -> 500 + 200 * cos(t * 6.1) to 400 + 185 * sin(t * 6.1) })!!
        val r = (0 until o.count).map { hypot(o.x(it) - 500, o.y(it) - 400) }
        assertTrue("${r.min()}..${r.max()}", r.max() - r.min() < 14)
    }

    @Test fun `fast waagerechte Linie wird gerade`() {
        val o = ShapeSnap.snap(pts(60) { t -> 100 + 600.0 * t to 300 + 20.0 * t })!!
        assertTrue(abs(o.y(0) - o.y(o.count - 1)) < 1)
    }

    @Test fun `Rechteck und Dreieck behalten ihre Ecken`() {
        val q = ShapeSnap.snap(poly(100 to 100, 500 to 104, 497 to 380, 103 to 377))!!
        assertTrue((0 until q.count).all { i -> minOf(abs(q.x(i) - 98), abs(q.x(i) - 502), abs(q.y(i) - 98), abs(q.y(i) - 382)) < 8 })
        val d = ShapeSnap.snap(poly(300 to 100, 500 to 400, 100 to 400))!!
        assertTrue((0 until d.count).any { hypot(d.x(it) - 300, d.y(it) - 100) < 14 })
        assertTrue((0 until d.count).none { d.y(it) < 180 && abs(d.x(it) - 300) > 90 })
    }

    @Test fun `Welle bleibt Welle`() = assertNull(ShapeSnap.snap(pts(120) { t -> 100 + 600.0 * t to 300 + 120 * sin(t * 4 * PI) }))

    @Test fun `Filmschritte ueberstehen Speichern und Laden`() {
        val ops = listOf(
            Op.Stroke(1, Tool.WATER, 0xFF112233.toInt(), 12.5f, Symmetry.MANDALA, 99, Points().apply { add(1f, 2f, .3f); add(4f, 5f, .6f) }),
            Op.Fill(0, 7, 8, -1, FillPattern.HEARTS), Op.Stamp(0, "stern", 1f, 2f, 3f), Op.Text(2, "Größe ß", 1f, 2f, 3f, 5), Op.Clear(0), Op.AddLayer(1), Op.RemoveLayer(1),
        )
        val b = ByteArrayOutputStream().also { o -> DataOutputStream(o).use { Op.write(it, ops) } }.toByteArray()
        val back = Op.read(DataInputStream(ByteArrayInputStream(b)))
        assertEquals(ops.map { it::class }, back.map { it::class })
        val s = back[0] as Op.Stroke
        assertEquals(Tool.WATER, s.tool); assertEquals(Symmetry.MANDALA, s.symmetry); assertEquals(2, s.pts.count); assertEquals(.6f, s.pts.p(1))
        assertNotNull(back[3]); assertEquals("Größe ß", (back[3] as Op.Text).text)
    }
}
