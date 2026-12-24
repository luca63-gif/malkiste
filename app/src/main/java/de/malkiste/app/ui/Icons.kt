package de.malkiste.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun icon(vararg d: String) = ImageVector.Builder(defaultWidth = 28.dp, defaultHeight = 28.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
    for (p in d) addPath(addPathNodes(p), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

private fun dot(x: Double, y: Double, r: Double) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

object Icons {
    val back = icon("M15 5l-7 7 7 7")
    val undo = icon("M8 5L4 9l4 4", "M4 9h10a5 5 0 0 1 0 10h-4")
    val redo = icon("M16 5l4 4-4 4", "M20 9H10a5 5 0 0 0 0 10h4")
    val plus = icon("M12 5v14M5 12h14")
    val close = icon("M6 6l12 12M18 6L6 18")
    val more = icon(dot(5.0, 12.0, .7), dot(12.0, 12.0, .7), dot(19.0, 12.0, .7))
    val check = icon("M5 12.5l4.5 4.5L19 7.5")
    val tune = icon("M4 7h8M17 7h3M4 17h3M12 17h8", dot(14.5, 7.0, 2.5), dot(9.5, 17.0, 2.5))
    val layers = icon("M12 4l9 5-9 5-9-5z", "M4 14l8 4.5 8-4.5")
    val heart = icon("M12 20C5 15 3 11.5 3.5 8.5A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 8.5 1.5C21 11.5 19 15 12 20z")
    val pipette = icon("M12.5 7.500l4 4L8 20H4v-4z", "M11 6l7 7", "M14.5 8L17 5.500a2 2 0 0 1 2.500 2.500L17 10.500")
    val mirror = icon("M12 3v2M12 8v2M12 13v2M12 18v2", "M9 7L3 18h6zM15 7l6 11h-6z")
    val shapes = icon(dot(7.5, 8.0, 4.0), "M13 4.5h7.5V12H13z", "M12 13.500l4.500 7h-9z")
    val sticker = icon("M5 4h14v9l-6 7H5z", "M13 20v-7h6", "M8.500 9h.01M13.500 9h.01")
    val photo = icon("M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", dot(8.5, 10.0, 1.6), "M4 17l5-4 4 3 3-2.500 4 3.500")
    val play = icon(dot(12.0, 12.0, 9.0), "M10 8.500l6 3.500-6 3.500z")
    val paper = icon("M6 3h9l4 4v14H6z", "M9 10h7M9 14h7M9 18h4")
    val pattern = icon("M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M4 12l8-8M4 20L20 4M12 20l8-8")
    val stylus = icon("M4 20L16 8l3 3L8 21H4zM14 10l3 3", "M3 4l5 5M8 4L3 9")
    val text = icon("M5 6V4h14v2M12 4v16M9 20h6")
    val share = icon("M12 15V4M8 7.500L12 4l4 3.500", "M5 13v6h14v-6")
    val save = icon("M12 4v11M8 11.500l4 3.500 4-3.500", "M5 13v6h14v-6")
    val pencil = icon("M4 20l1-4.500L16 4.500l3.500 3.500L8.500 19z", "M13.500 7l3.500 3.500")
    val numbers = icon("M4.500 3h5A1.500 1.500 0 0 1 11 4.500v5A1.500 1.500 0 0 1 9.500 11h-5A1.500 1.500 0 0 1 3 9.500v-5A1.500 1.500 0 0 1 4.500 3z", "M14.500 13h5a1.500 1.500 0 0 1 1.500 1.500v5a1.500 1.500 0 0 1-1.500 1.500h-5a1.500 1.500 0 0 1-1.500-1.500v-5a1.500 1.500 0 0 1 1.500-1.500z", "M6.500 6l1-.7V8.800M15.800 16c.4-1 2.500-.8 2.400.5 0 .9-2.400 1.200-2.400 2.300h2.500", "M14 7h6M4 17h6")
    val eye = icon("M2.500 12C5 7.500 8.300 5.500 12 5.500s7 2 9.500 6.500c-2.500 4.500-5.800 6.500-9.500 6.500S5 16.500 2.500 12z", dot(12.0, 12.0, 3.0))
    val eyeOff = icon("M2.500 12C5 7.500 8.300 5.500 12 5.500s7 2 9.500 6.500c-2.500 4.500-5.800 6.500-9.500 6.500S5 16.500 2.500 12z", "M4 4l16 16")
    val trash = icon("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5")
    val copy = icon("M9 8h9a1.500 1.500 0 0 1 1.500 1.500v9A1.500 1.500 0 0 1 18 20H9a1.500 1.500 0 0 1-1.500-1.500v-9A1.500 1.500 0 0 1 9 8z", "M16 8V5.500A1.500 1.500 0 0 0 14.500 4h-9A1.500 1.500 0 0 0 4 5.500v9A1.500 1.500 0 0 0 5.500 16h2")
    val fit = icon("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5")
    val bulb = icon("M9 18h6M10 21h4", "M8.500 14.500C6.500 13 6 11 6 9.500a6 6 0 0 1 12 0c0 1.500-.5 3.500-2.500 5-.5.5-.5 1.500-.5 1.500H9s0-1-.5-1.500z")
    val apps = icon("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4z", "M17 13.500l1 2.500 2.500 1-2.500 1-1 2.500-1-2.500-2.500-1 2.500-1z")
    val lasso = icon("M12 4c5 0 9 2.300 9 5.500S17 15 12 15 3 12.700 3 9.500 7 4 12 4z", "M7 14c-2 1-2 4 0 4s2 3-1 3")
    val ruler = icon("M3 16L16 3l5 5L8 21z", "M7 12l2 2M10 9l3 3M13 6l2 2")
    val folder = icon("M3 7a2 2 0 0 1 2-2h4l2.500 2.500H19a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val learn = icon("M4 5h7v14H4zM13 5h7v14h-7z", "M6.500 9h2M6.500 12h2", "M15 15l2.500-6 1.500 6M15.600 13h2.800")
    val dots = icon(dot(5.0, 18.0, 1.4), dot(8.0, 7.0, 1.4), dot(18.0, 6.0, 1.4), dot(19.0, 17.0, 1.4), "M5.600 16l1.800-7M10 6.900l6-.7M18.200 8l.6 7")
    val film = icon("M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M8 4v16M16 4v16M4 8h4M4 12h4M4 16h4M16 8h4M16 12h4M16 16h4")
    val palette = icon("M12 3a9 9 0 1 0 0 18c1.500 0 2-1 1.500-2.200-.6-1.500.3-2.800 2-2.800H18a3 3 0 0 0 3-3C21 7 17 3 12 3z", dot(8.0, 9.0, .7), dot(13.0, 7.5, .7), dot(7.5, 14.0, .7), dot(17.0, 10.5, .7))
    val next = icon("M9 5l7 7-7 7")
    val restore = icon("M4 7h16M6 7l1 13h10l1-13", "M12 17v-6M9.500 13L12 10.500l2.500 2.500")
    val box = icon("M4 9h16v10H4zM3 5h18v4H3zM10 13h4")
    val replay = icon("M5 12a7 7 0 1 0 2.300-5.200L5 9", "M5 4.500V9h4.500")
}
