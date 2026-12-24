package de.malkiste.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Papiersorten. Das Papier liegt unter allen Ebenen und wird vom Radierer nie berührt. Gespeichert wird der Name.
 * Alles außer den einfarbigen Blättern wird einmal gemalt und dann als Bild wiederverwendet.
 */
enum class Paper(val label: String, val group: String, val color: Int, val dark: Boolean = false) {
    WHITE("Weiß", "Farben", 0xFFFFFFFF.toInt()),
    CREAM("Gelblich", "Farben", 0xFFFFF4D6.toInt()),
    SKY("Hellblau", "Farben", 0xFFD6ECFF.toInt()),
    ROSE("Rosa", "Farben", 0xFFFFE0E8.toInt()),
    MINT("Mint", "Farben", 0xFFD9F3E4.toInt()),
    LILAC("Flieder", "Farben", 0xFFE8DFFB.toInt()),
    PEACH("Pfirsich", "Farben", 0xFFFFE3CF.toInt()),
    GREY("Grau", "Farben", 0xFFDDE2E2.toInt()),
    KRAFT("Packpapier", "Farben", 0xFFD9B98C.toInt()),
    NIGHT("Nachtblau", "Farben", 0xFF1B2A52.toInt(), true),
    BLACK("Schwarz", "Farben", 0xFF15191C.toInt(), true),
    GRID("Kariert", "Linien", 0xFFFFFFFF.toInt()),
    LINES("Liniert", "Linien", 0xFFFFFFFF.toInt()),
    DOTS("Gepunktet", "Linien", 0xFFFFFFFF.toInt()),
    WRITING("Schreiblinien", "Linien", 0xFFFFFFFF.toInt()),
    MILLIMETER("Millimeter", "Linien", 0xFFFFFFFF.toInt()),
    MUSIC("Notenlinien", "Linien", 0xFFFFFFFF.toInt()),
    TRIANGLES("Dreiecke", "Linien", 0xFFFFFFFF.toInt()),
    BOARD("Tafel", "Vorlagen", 0xFF2C5A46.toInt(), true),
    COMIC4("Comic, 4 Felder", "Vorlagen", 0xFFFFFFFF.toInt()),
    COMIC6("Comic, 6 Felder", "Vorlagen", 0xFFFFFFFF.toInt()),
    POSTCARD("Postkarte", "Vorlagen", 0xFFFFF9EC.toInt()),
    FRAME("Bilderrahmen", "Vorlagen", 0xFFFFFFFF.toInt()),
    NOTEBOOK("Collegeblock", "Vorlagen", 0xFFFFFFFF.toInt()),
    TREASURE("Schatzkarte", "Vorlagen", 0xFFEBD3A0.toInt()),
    MEADOW("Wiese", "Landschaften", 0xFFBFE6FA.toInt()),
    BEACH("Strand", "Landschaften", 0xFFBFE9FA.toInt()),
    MOUNTAINS("Berge", "Landschaften", 0xFFD6ECFA.toInt()),
    UNDERWATER("Unterwasser", "Landschaften", 0xFF7CCBEA.toInt()),
    SPACE("Weltraum", "Landschaften", 0xFF18204A.toInt(), true),
    CITY("Stadt", "Landschaften", 0xFFFFE3C2.toInt()),
    WINTER("Winter", "Landschaften", 0xFFCFE4F5.toInt()),
    STAGE("Bühne", "Landschaften", 0xFFFFF0D2.toInt()),
    ;

    val plain get() = group == "Farben"

    /** Das ganze Blatt als Bild. */
    fun render(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b)
        c.drawColor(color)
        if (!plain) { c.scale(w / 1920f, w / 1920f); Scene(c, 1920f, 1920f * h / w).draw(this) }
    }

    /** Muster in ein Vorschaufeld: Linien größer, Landschaften ganz. */
    fun preview(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b)
        c.drawColor(color)
        if (group == "Linien") { c.scale(w / 620f, w / 620f); Scene(c, 1920f, 1200f).draw(this) }
        else if (!plain) { c.scale(w / 1920f, w / 1920f); Scene(c, 1920f, 1920f * h / w).draw(this) }
    }
}

/** Zeichnet die Vorlagen auf ein 1920 breites Blatt. */
private class Scene(val c: Canvas, val w: Float, val h: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rnd = Random(5)

    private fun col(v: Long) { fill.shader = null; fill.color = v.toInt() }
    private fun sky(top: Long, bottom: Long, y0: Float = 0f, y1: Float = h) { fill.shader = LinearGradient(0f, y0, 0f, y1, top.toInt(), bottom.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, y0, w, y1, fill); fill.shader = null }
    private fun rows(gap: Float, color: Long, width: Float = 2f, from: Float = gap) { pen.color = color.toInt(); pen.strokeWidth = width; var y = from; while (y < h) { c.drawLine(0f, y, w, y, pen); y += gap } }
    private fun cols(gap: Float, color: Long, width: Float = 2f) { pen.color = color.toInt(); pen.strokeWidth = width; var x = gap; while (x < w) { c.drawLine(x, 0f, x, h, pen); x += gap } }
    private fun oval(x: Float, y: Float, rx: Float, ry: Float = rx) = c.drawOval(RectF(x - rx, y - ry, x + rx, y + ry), fill)

    /** Hügel über die ganze Breite. */
    private fun hill(color: Long, y: Float, amp: Float, waves: Float, shift: Float) {
        col(color)
        val p = Path(); p.moveTo(0f, h)
        var x = 0f; while (x <= w + 20) { p.lineTo(x, y + amp * sin(x / w * waves * 2 * PI.toFloat() + shift)); x += 20 }
        p.lineTo(w, h); p.close(); c.drawPath(p, fill)
    }

    private fun cloud(x: Float, y: Float, s: Float, color: Long = 0xFFFFFFFF) { col(color); oval(x, y, 70 * s, 46 * s); oval(x + 62 * s, y - 26 * s, 62 * s, 54 * s); oval(x + 126 * s, y, 66 * s, 42 * s); c.drawRoundRect(RectF(x - 40 * s, y, x + 160 * s, y + 44 * s), 40 * s, 40 * s, fill) }

    private fun panels(cols: Int, rows: Int) {
        val g = 28f; val pw = (w - g * (cols + 1)) / cols; val ph = (h - g * (rows + 1)) / rows
        pen.color = 0xFF2B3340.toInt(); pen.strokeWidth = 7f
        for (r in 0 until rows) for (k in 0 until cols) { val x = g + k * (pw + g); val y = g + r * (ph + g); c.drawRoundRect(RectF(x, y, x + pw, y + ph), 14f, 14f, pen) }
    }

    fun draw(p: Paper) {
        val blue = 0xFFC6D9EA
        when (p) {
            Paper.GRID -> { rows(48f, blue); cols(48f, blue) }
            Paper.LINES -> rows(72f, blue)
            Paper.DOTS -> { col(0xFFB4C6D6); var y = 48f; while (y < h) { var x = 48f; while (x < w) { c.drawCircle(x, y, 3.2f, fill); x += 48 }; y += 48 } }
            Paper.WRITING -> { var y = 90f; while (y + 120 < h) { col(0xFFFFF3D6); c.drawRect(0f, y + 40, w, y + 80, fill); for ((k, v) in listOf(0xFFC6D9EA, 0xFFEBA9A9, 0xFFEBA9A9, 0xFFC6D9EA).withIndex()) { pen.color = v.toInt(); pen.strokeWidth = 2.5f; c.drawLine(60f, y + k * 40, w - 60, y + k * 40, pen) }; y += 180 } }
            Paper.MILLIMETER -> { rows(12f, 0xFFF7DCC8, 1f); cols(12f, 0xFFF7DCC8, 1f); rows(60f, 0xFFF0BFA0, 1.6f); cols(60f, 0xFFF0BFA0, 1.6f); rows(120f, 0xFFE59A72); cols(120f, 0xFFE59A72) }
            Paper.MUSIC -> { var y = 110f; while (y + 88 < h) { pen.color = 0xFF9AA6B4.toInt(); pen.strokeWidth = 2.5f; for (k in 0..4) c.drawLine(80f, y + k * 22, w - 80, y + k * 22, pen); y += 210 } }
            Paper.TRIANGLES -> { rows(62.35f, blue); pen.color = blue.toInt(); pen.strokeWidth = 2f; val d = h / 1.732f; var x = -d; while (x < w + d) { c.drawLine(x, 0f, x + d, h, pen); c.drawLine(x + d, 0f, x, h, pen); x += 72 } }
            Paper.BOARD -> {
                pen.color = 0x14FFFFFF; pen.strokeWidth = 60f
                repeat(16) { val y = rnd.nextFloat() * h; val x = rnd.nextFloat() * w; c.drawLine(x, y, x + 300 + rnd.nextFloat() * 400, y + 60, pen) }
                pen.color = 0xFFA06B3C.toInt(); pen.strokeWidth = 44f; pen.strokeJoin = Paint.Join.MITER; c.drawRect(0f, 0f, w, h, pen); pen.color = 0xFF7D4F28.toInt(); pen.strokeWidth = 5f; c.drawRect(24f, 24f, w - 24, h - 24, pen)
            }
            Paper.COMIC4 -> panels(2, 2)
            Paper.COMIC6 -> panels(3, 2)
            Paper.POSTCARD -> {
                pen.color = 0xFFBFA77A.toInt(); pen.strokeWidth = 4f; c.drawLine(w / 2, 110f, w / 2, h - 110, pen)
                for (i in 0..3) c.drawLine(w * .56f, h * .5f + i * 100, w * .94f, h * .5f + i * 100, pen)
                pen.strokeWidth = 5f; c.drawRect(w * .82f, 90f, w * .94f, 90 + 270f, pen); pen.strokeWidth = 3f; c.drawRect(w * .828f, 106f, w * .932f, 344f, pen)
                for (r in listOf(74f, 92f)) c.drawCircle(w * .8f, 250f, r, pen)
            }
            Paper.FRAME -> {
                pen.strokeJoin = Paint.Join.MITER
                for ((o, d, v) in listOf(Triple(40f, 80f, 0xFFC98B3C), Triple(16f, 12f, 0xFFE8B95C), Triple(74f, 10f, 0xFF8F5A20), Triple(46f, 8f, 0xFFF5D48A))) { pen.color = v.toInt(); pen.strokeWidth = d; c.drawRect(o, o, w - o, h - o, pen) }
                col(0xFFF5D48A); for (x in listOf(42f, w - 42)) for (y in listOf(42f, h - 42)) for (k in 0 until 6) oval(x + cos(k * PI / 3).toFloat() * 17, y + sin(k * PI / 3).toFloat() * 17, 12f); col(0xFFE5484D); for (x in listOf(42f, w - 42)) for (y in listOf(42f, h - 42)) oval(x, y, 11f)
            }
            Paper.NOTEBOOK -> { rows(66f, blue, 2f, 150f); pen.color = 0xFFEBA0A0.toInt(); pen.strokeWidth = 3f; c.drawLine(230f, 0f, 230f, h, pen); var y = 60f; while (y < h) { col(0xFFD2DADA); c.drawCircle(70f, y, 21f, fill); pen.color = 0xFF8C9797.toInt(); pen.strokeWidth = 8f; c.drawArc(RectF(-50f, y - 22, 70f, y + 16), 180f, 180f, false, pen); y += 80 } }
            Paper.TREASURE -> {
                for (i in 0 until 60) { col(if (i % 2 == 0) 0x22A8743A else 0x18FFF6DA); oval(rnd.nextFloat() * w, rnd.nextFloat() * h, 60 + rnd.nextFloat() * 160, 40 + rnd.nextFloat() * 90) }
                pen.color = 0x66885A2A; pen.strokeWidth = 34f; c.drawRect(0f, 0f, w, h, pen); pen.color = 0xFF9A6A36.toInt(); pen.strokeWidth = 5f; c.drawRect(44f, 44f, w - 44, h - 44, pen)
                c.save(); c.translate(w - 210, h - 210); col(0xFF9A6A36)
                for (k in 0 until 8) { c.save(); c.rotate(k * 45f); val l = if (k % 2 == 0) 120f else 70f; c.drawPath(Path().apply { moveTo(0f, -l); lineTo(15f, 0f); lineTo(-15f, 0f); close() }, fill); c.restore() }
                c.drawCircle(0f, 0f, 90f, pen); c.restore()
            }
            Paper.MEADOW -> {
                sky(0xFFA9DCF8, 0xFFE8F7FF); col(0xFFFFDB66); oval(w - 230, 190f, 96f); cloud(300f, 200f, 1.3f); cloud(1050f, 150f, .9f)
                hill(0xFFB5DE8A, h * .68f, 46f, 1.2f, .4f); hill(0xFF8FCB6B, h * .78f, 40f, 1f, 2.6f)
                for (i in 0 until 34) { val x = rnd.nextFloat() * w; val y = h * (.86f + rnd.nextFloat() * .12f); col(listOf(0xFFFFFFFF, 0xFFFFD24A, 0xFFF5A9C6)[i % 3]); for (k in 0 until 5) oval(x + cos(k * 1.257).toFloat() * 9, y + sin(k * 1.257).toFloat() * 9, 7f); col(0xFFF2A93C); oval(x, y, 5f) }
            }
            Paper.BEACH -> {
                sky(0xFFA6DDF7, 0xFFEAF8FF, 0f, h * .55f); col(0xFFFFDB66); oval(260f, 200f, 92f); cloud(900f, 180f, 1.1f)
                sky(0xFF4FB4DC, 0xFF8ED6EA, h * .5f, h * .8f); hill(0xFFE9FBFF, h * .755f, 12f, 3f, 0f); hill(0xFFF6DFA2, h * .775f, 12f, 3f, .3f)
                for (i in 0 until 60) { col(0xFFE3C57F); oval(rnd.nextFloat() * w, h * (.82f + rnd.nextFloat() * .17f), 4f) }
            }
            Paper.MOUNTAINS -> {
                sky(0xFFB4DBF5, 0xFFF1F9FF); cloud(420f, 170f, 1f); cloud(1450f, 230f, 1.2f)
                fun peak(x: Float, y: Float, half: Float, v: Long) { col(v); c.drawPath(Path().apply { moveTo(x - half, h); lineTo(x, y); lineTo(x + half, h); close() }, fill); col(0xFFFFFFFF); val k = .22f; val yy = y + (h - y) * k; c.drawPath(Path().apply { moveTo(x, y); lineTo(x + half * k, yy); lineTo(x + half * k * .4f, yy - 34); lineTo(x, yy + 10); lineTo(x - half * k * .45f, yy - 34); lineTo(x - half * k, yy); close() }, fill) }
                peak(500f, h * .3f, 700f, 0xFFA7B6CF); peak(1500f, h * .24f, 760f, 0xFF9BABC8); peak(1000f, h * .4f, 620f, 0xFF8397B8)
                hill(0xFF9CCB82, h * .82f, 30f, 1.3f, 1f)
            }
            Paper.UNDERWATER -> {
                sky(0xFF8ED8F0, 0xFF2F86BE)
                for (i in 0 until 5) { col(0x1FFFFFFF); val x = i * 420f; c.drawPath(Path().apply { moveTo(x, 0f); lineTo(x + 150, 0f); lineTo(x - 80, h); lineTo(x - 420, h); close() }, fill) }
                hill(0xFFF0D796, h * .88f, 22f, 1.6f, 0f)
                for ((x, l) in listOf(110f to 420f, 190f to 300f, 1740f to 460f, 1830f to 320f, 1660f to 260f)) { pen.color = 0xFF3FA074.toInt(); pen.strokeWidth = 26f; c.drawPath(Path().apply { moveTo(x, h * .92f); var k = 0; var y = h * .92f; while (y > h * .92f - l) { quadTo(x + if (k % 2 == 0) 50 else -50, y - 40, x, y - 80); y -= 80; k++ } }, pen) }
                pen.color = 0x99FFFFFF.toInt(); pen.strokeWidth = 5f; repeat(16) { c.drawCircle(200 + rnd.nextFloat() * (w - 400), rnd.nextFloat() * h * .7f, 9 + rnd.nextFloat() * 18, pen) }
            }
            Paper.SPACE -> {
                sky(0xFF10163A, 0xFF33296B); repeat(170) { col(if (it % 5 == 0) 0xFFFFE58A else 0xCCFFFFFF); oval(rnd.nextFloat() * w, rnd.nextFloat() * h, 2f + rnd.nextFloat() * 4) }
                col(0xFFE59A72); oval(1610f, 260f, 120f); col(0xFFC9764E); oval(1570f, 220f, 26f); oval(1650f, 300f, 34f); oval(1660f, 200f, 15f)
                pen.color = 0xFFF5D48A.toInt(); pen.strokeWidth = 16f; c.save(); c.rotate(-16f, 1610f, 260f); c.drawArc(RectF(1420f, 215f, 1800f, 305f), -10f, 200f, false, pen); c.restore()
                col(0xFF8E72F2); oval(260f, h - 40, 420f, 150f); col(0xFF7358D6); oval(180f, h - 90, 60f, 22f); oval(400f, h - 60, 80f, 26f)
            }
            Paper.CITY -> {
                sky(0xFFFFC98F, 0xFFFFF1DC); col(0xFFFFE58A); oval(w * .7f, h * .4f, 110f)
                for ((row, v) in listOf(0xFFD9A7A0, 0xFF9C7C96).withIndex()) { var x = -20f; while (x < w) { val bw = 120 + rnd.nextFloat() * 110; val top = h * (.42f + row * .16f) + rnd.nextFloat() * h * .16f; col(v); c.drawRect(x, top, x + bw, h, fill); if (row == 1) { col(0xFFFFE3A0); var y = top + 34; while (y < h * .82f) { var u = x + 22; while (u < x + bw - 34) { if (rnd.nextInt(4) > 0) c.drawRect(u, y, u + 20, y + 26, fill); u += 40 }; y += 56 } }; x += bw + 6 } }
                col(0xFF6B6F80); c.drawRect(0f, h * .87f, w, h, fill); col(0xFFFFFFFF); var x = 40f; while (x < w) { c.drawRect(x, h * .93f, x + 110, h * .942f, fill); x += 220 }
            }
            Paper.WINTER -> {
                sky(0xFFA9CBEA, 0xFFEFF7FF); hill(0xFFDCEBF7, h * .66f, 50f, 1.1f, 1f)
                for ((x, s) in listOf(170f to 1.2f, 360f to .85f, 1640f to 1.1f, 1800f to .8f)) for (k in 0 until 3) { col(if (k == 2) 0xFFFFFFFF else 0xFF5C9C86); val y = h * .78f - k * 78 * s; val q = (120 - k * 28) * s; c.drawPath(Path().apply { moveTo(x, y - 130 * s); lineTo(x + q, y); lineTo(x - q, y); close() }, fill) }
                hill(0xFFFFFFFF, h * .8f, 34f, 1.2f, 3f); col(0xFFFFFFFF); repeat(90) { oval(rnd.nextFloat() * w, rnd.nextFloat() * h * .8f, 4f + rnd.nextFloat() * 6) }
            }
            Paper.STAGE -> {
                col(0xFFC98B5E); c.drawRect(0f, h * .78f, w, h, fill); pen.color = 0xFFA86D42.toInt(); pen.strokeWidth = 4f; var x = 0f; while (x < w) { c.drawLine(x, h * .78f, x + (x - w / 2) * .2f, h, pen); x += 120 }
                for (m in 0..1) for (i in 0 until 4) { col(if (i % 2 == 0) 0xFFD9343B else 0xFFB3232B); val k = i * 72f; val a = if (m == 0) k else w - k - 72; c.drawPath(Path().apply { moveTo(a, 0f); lineTo(a + 72, 0f); quadTo(a + if (m == 0) 40 else 32, h * .5f, a + (if (m == 0) 60 else 12), h * .84f); lineTo(a + (if (m == 0) -10 else 82), h * .84f); close() }, fill) }
                for (i in 0 until 8) { col(if (i % 2 == 0) 0xFFE5484D else 0xFFC2303A); c.drawArc(RectF(i * w / 8, -110f, (i + 1) * w / 8, 130f), 0f, 180f, true, fill) }; col(0xFFF5C542); c.drawRect(0f, 0f, w, 16f, fill)
            }
            else -> Unit
        }
    }
}
