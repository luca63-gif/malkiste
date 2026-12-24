package de.malkiste.app.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect

/** Papiersorten. Das Papier liegt unter allen Ebenen und wird vom Radierer nie berührt. */
enum class Paper(val label: String, val color: Int, private val line: Int = 0, private val kind: Int = 0) {
    WHITE("Weiß", 0xFFFFFFFF.toInt()),
    CREAM("Gelblich", 0xFFFFF4D6.toInt()),
    SKY("Hellblau", 0xFFD6ECFF.toInt()),
    ROSE("Rosa", 0xFFFFE0E8.toInt()),
    BLACK("Schwarz", 0xFF15191C.toInt()),
    GRID("Kariert", 0xFFFFFFFF.toInt(), 0xFFC6D9EA.toInt(), 1),
    LINES("Liniert", 0xFFFFFFFF.toInt(), 0xFFC6D9EA.toInt(), 2),
    DOTS("Gepunktet", 0xFFFFFFFF.toInt(), 0xFFB4C6D6.toInt(), 3);

    fun draw(c: Canvas, r: Rect) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = color
        c.drawRect(r, p)
        if (kind == 0) return
        p.color = line; p.strokeWidth = 2f
        val gap = if (kind == 2) 72 else 48
        var y = Math.floorDiv(r.top, gap) * gap
        while (y <= r.bottom + gap) {
            if (kind != 3 && y > 0) c.drawLine(r.left.toFloat(), y.toFloat(), r.right.toFloat(), y.toFloat(), p)
            if (kind != 2) {
                var x = Math.floorDiv(r.left, gap) * gap
                while (x <= r.right + gap) {
                    if (kind == 3) c.drawCircle(x.toFloat(), y.toFloat(), 3.2f, p)
                    x += gap
                }
            }
            y += gap
        }
        if (kind == 1) {
            var x = Math.floorDiv(r.left, gap) * gap
            while (x <= r.right + gap) { if (x > 0) c.drawLine(x.toFloat(), r.top.toFloat(), x.toFloat(), r.bottom.toFloat(), p); x += gap }
        }
    }
}
