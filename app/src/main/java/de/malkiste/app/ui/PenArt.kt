package de.malkiste.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import de.malkiste.app.engine.Tool

/** Ein Teil eines gezeichneten Stifts. [color] == null heißt: nimmt die gewählte Farbe an. */
private class Part(d: String, val color: Color?, val outline: Boolean = true) { val path: Path = PathParser().parsePathString(d).toPath() }

private const val LONG = 400 // die Stifte laufen nach unten aus dem Bild
private fun box(x: Number, y: Number, w: Number, h: Number) = "M$x ${y}h${w}v${h}h-${w}z"
private fun c(v: Long) = Color(v)
private val ink = c(0xFF2B2F3A)
private val steel = c(0xFFAEB9CE)
private val shine = Color.White.copy(alpha = .38f)
private val shade = Color.Black.copy(alpha = .16f)
private fun body(x: Int, y: Int, w: Int, color: Color?) = listOf(
    Part(box(x, y, w, LONG), color),
    Part(box(x + w * .16, y, w * .16, LONG), shine, false),
    Part(box(x + w * .74, y, w * .26, LONG), shade, false),
)

/** Alle Stifte stehen auf einem 60 breiten Feld, Spitze oben. */
private val pens: Map<Tool, List<Part>> = mapOf(
    Tool.PENCIL to listOf(
        Part("M30 4 L49 48 Q43 44 39 48 Q34 53 30 48 Q26 44 21 48 Q16 53 11 48 Z", c(0xFFF1CFA0)),
        Part("M30 4 L37.500 21 Q30 25 22.500 21 Z", null),
        Part("M11 48 Q16 53 21 48 V$LONG H11 Z", null), Part("M21 48 Q26 44 30 48 Q34 53 39 48 V$LONG H21 Z", null), Part("M39 48 Q43 44 49 48 V$LONG H39 Z", null),
        Part("M21 48 Q26 44 30 48 Q34 53 39 48 V$LONG H21 Z", Color.White.copy(alpha = .28f), false), Part("M39 48 Q43 44 49 48 V$LONG H39 Z", shade, false),
    ),
    Tool.FINELINER to listOf(Part(box(28, 4, 4, 18), ink), Part("M24 20h12l5 26H19Z", steel), Part("M31 20h5l5 26H33Z", shade, false)) +
        body(13, 46, 34, c(0xFFF7F9FB)) + listOf(Part(box(13, 62, 34, 16), null), Part(box(13, 62, 34, 4), shade, false)),
    Tool.FELT to listOf(Part("M22 16 Q30 0 38 16 V30 H22Z", null), Part("M17 30h26l5 18H12Z", c(0xFFEDF1F5)), Part("M35 30h8l5 18H37Z", shade, false)) + body(10, 48, 40, null) + listOf(Part(box(10, 70, 40, 7), Color.White.copy(alpha = .7f), false)),
    Tool.MARKER to listOf(Part("M19 24 L41 8 V34 H19Z", null), Part("M14 34h32v18H14z", ink)) + body(5, 52, 50, null) + listOf(Part(box(5, 74, 50, 30), Color.White.copy(alpha = .72f), false)),
    Tool.BRUSH to listOf(
        Part("M30 2 C36 18 46 26 42 42 Q40 50 38 54 H22 Q20 50 18 42 C14 26 24 18 30 2Z", null), Part("M30 2 C36 18 46 26 42 42 Q40 50 38 54 H32 C38 40 36 20 30 2Z", shade, false),
        Part(box(19, 54, 22, 30), steel), Part(box(23, 54, 5, 30), shine, false), Part(box(19, 62, 22, 3), shade, false), Part(box(19, 74, 22, 3), shade, false),
        Part("M20 84h20l4 60 V$LONG H16 V144Z", c(0xFF9A6240)), Part("M24 84h5l0 60 V$LONG H22 V144Z", shine, false),
    ),
    Tool.WATER to listOf(
        Part("M9 20 Q18 6 26 12 Q34 2 51 18 L46 56H14Z", null), Part("M20 22 L22 56 M30 16 V56 M40 20 L38 56", shade, false),
        Part(box(12, 56, 36, 26), c(0xFFE2B64C)), Part(box(17, 56, 6, 26), shine, false), Part(box(12, 64, 36, 3), shade, false),
        Part("M17 82h26l3 60 V$LONG H14 V142Z", c(0xFF35507F)), Part("M21 82h6v60 V$LONG H20 V142Z", shine, false),
    ),
    Tool.CRAYON to listOf(Part("M22 10 Q30 3 38 10 L46 40H14Z", null), Part("M33 6 Q36 7 38 10 L46 40H37Z", shade, false)) + body(9, 40, 42, null) + listOf(
        Part(box(9, 58, 42, LONG), Color.White.copy(alpha = .45f), false), Part("M9 66 L16 60 L23 66 L30 60 L37 66 L44 60 L51 66 V72 L44 66 L37 72 L30 66 L23 72 L16 66 L9 72Z", null, false),
    ),
    Tool.CALLIGRAPHY to listOf(
        Part("M30 2 C33 18 44 30 42 46 L38 58 H22 L18 46 C16 30 27 18 30 2Z", c(0xFFE2B64C)), Part("M30 2 C33 18 44 30 42 46 L38 58 H32 V38 Z", shade, false),
        Part("M30 4 L31.200 34 H28.800Z", ink, false), Part("M26.500 36 a3.500 3.500 0 1 0 7 0 a3.500 3.500 0 1 0 -7 0", ink, false), Part("M30 2 L33 16 H27Z", null),
    ) + body(16, 58, 28, ink) + listOf(Part(box(16, 64, 28, 8), null)),
    Tool.SPRAY to listOf(Part("M23 6h14a3 3 0 0 1 3 3v13H20V9a3 3 0 0 1 3-3z", ink), Part("M10 46 Q10 22 30 22 Q50 22 50 46Z", steel), Part("M38 24 Q50 28 50 46H42 Q43 32 38 24Z", shade, false)) +
        body(6, 46, 48, null) + listOf(Part("M16 88 a14 14 0 1 0 28 0 a14 14 0 1 0 -28 0", Color.White.copy(alpha = .85f), false), Part("M30 78 C36 86 38 89 38 92 a8 8 0 0 1-16 0 C22 89 24 86 30 78Z", null, false)),
    Tool.RAINBOW to listOf(Part("M22 16 Q30 0 38 16 V30 H22Z", c(0xFF7A5AF0)), Part("M17 30h26l5 18H12Z", c(0xFFEDF1F5))) +
        listOf(0xFFF2545B, 0xFFFF8A3D, 0xFFFFC83D, 0xFF4BB58B, 0xFF4C7DF0, 0xFF7A5AF0).mapIndexed { i, v -> Part(box(10, 48 + i * 13, 40, if (i == 5) LONG else 13), c(v)) } +
        listOf(Part(box(16, 48, 7, LONG), shine, false), Part(box(40, 48, 10, LONG), shade, false)),
    Tool.ERASER to listOf(Part("M9 34 Q9 8 30 8 Q51 8 51 34 V60H9Z", c(0xFFF59DB0)), Part("M40 11 Q51 16 51 34 V60H41 V34 Q41 18 40 11Z", shade, false), Part(box(9, 60, 42, LONG), c(0xFF3E6FD8)), Part(box(9, 72, 42, 9), c(0xFFF7F9FB), false), Part(box(41, 60, 10, LONG), shade, false), Part(box(14, 60, 6, LONG), shine, false)),
    Tool.BUCKET to listOf(
        Part("M8 36 C8 -6 52 -6 52 36", Color.Transparent), Part("M5 36 H55 L50 84 Q30 91 10 84Z", steel), Part("M12 40 L16 85 L23 87 L20 40Z", shine, false), Part("M44 40 L41 86 Q46 85 50 84 L55 36Z", shade, false),
        Part("M5 36 a25 8 0 1 0 50 0 a25 8 0 1 0 -50 0", null), Part("M37 41 Q46 40 53 37 L52 62 Q51 70 46 70 Q41 70 41 62 V56 Q39 50 37 54Z", null, false),
    ),
)

private fun DrawScope.pen(tool: Tool, color: Color, line: Color) {
    for (p in pens.getValue(tool)) {
        if (p.color != Color.Transparent) drawPath(p.path, p.color ?: color)
        if (p.color == Color.Transparent) { drawPath(p.path, Color(0xFF6B7686), style = Stroke(6f)); drawPath(p.path, steel, style = Stroke(3.6f)) }
        else if (p.outline) drawPath(p.path, line, style = Stroke(1.6f))
    }
}

/** Zeichnet das Werkzeug so, wie es in echt aussieht. Liegend zeigt die Spitze nach rechts. */
@Composable
fun PenArt(tool: Tool, color: Color, modifier: Modifier = Modifier, lying: Boolean = false) {
    val line = if (LocalDark.current) Color.White.copy(alpha = .55f) else Color.Black.copy(alpha = .38f)
    val solid = color.copy(alpha = 1f)
    Canvas(modifier.clipToBounds()) {
        if (lying) withTransform({ translate(size.width, 0f); rotate(90f, Offset.Zero); scale(size.height / 60f, size.height / 60f, Offset.Zero) }) { pen(tool, solid, line) }
        else withTransform({ scale(size.width / 60f, size.width / 60f, Offset.Zero) }) { pen(tool, solid, line) }
    }
}
