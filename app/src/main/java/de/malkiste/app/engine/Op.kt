package de.malkiste.app.engine

import android.graphics.Color
import java.io.DataInputStream
import java.io.DataOutputStream

/** Ein Schritt am Bild. Die Liste aller Schritte ist die Aufnahme für „Film ansehen“. */
sealed class Op {
    class Stroke(val layer: Int, val tool: Tool, val color: Int, val size: Float, val symmetry: Symmetry, val seed: Long, val pts: Points = Points()) : Op()
    class Fill(val layer: Int, val x: Int, val y: Int, val color: Int, val pattern: FillPattern) : Op()
    class Stamp(val layer: Int, val sticker: String, val x: Float, val y: Float, val size: Float) : Op()
    class Text(val layer: Int, val text: String, val x: Float, val y: Float, val size: Float, val color: Int) : Op()
    class Clear(val layer: Int) : Op()
    class AddLayer(val index: Int) : Op()
    class RemoveLayer(val index: Int) : Op()

    companion object {
        private const val VERSION = 1

        fun write(o: DataOutputStream, ops: List<Op>) {
            o.writeInt(VERSION); o.writeInt(ops.size)
            for (op in ops) when (op) {
                is Stroke -> {
                    o.writeByte(1); o.writeByte(op.layer); o.writeByte(op.tool.ordinal); o.writeInt(op.color); o.writeFloat(op.size)
                    o.writeByte(op.symmetry.ordinal); o.writeLong(op.seed); o.writeInt(op.pts.size)
                    for (i in 0 until op.pts.size) o.writeFloat(op.pts.data[i])
                }
                is Fill -> { o.writeByte(2); o.writeByte(op.layer); o.writeInt(op.x); o.writeInt(op.y); o.writeInt(op.color); o.writeByte(op.pattern.ordinal) }
                is Stamp -> { o.writeByte(3); o.writeByte(op.layer); o.writeUTF(op.sticker); o.writeFloat(op.x); o.writeFloat(op.y); o.writeFloat(op.size) }
                is Text -> { o.writeByte(4); o.writeByte(op.layer); o.writeUTF(op.text); o.writeFloat(op.x); o.writeFloat(op.y); o.writeFloat(op.size); o.writeInt(op.color) }
                is Clear -> { o.writeByte(5); o.writeByte(op.layer) }
                is AddLayer -> { o.writeByte(6); o.writeByte(op.index) }
                is RemoveLayer -> { o.writeByte(7); o.writeByte(op.index) }
            }
        }

        fun read(i: DataInputStream): List<Op> {
            require(i.readInt() == VERSION)
            return List(i.readInt()) {
                when (val t = i.readByte().toInt()) {
                    1 -> {
                        val layer = i.readByte().toInt(); val tool = Tool.entries[i.readByte().toInt()]; val color = i.readInt(); val size = i.readFloat()
                        val sym = Symmetry.entries[i.readByte().toInt()]; val seed = i.readLong(); val n = i.readInt()
                        Stroke(layer, tool, color, size, sym, seed, Points(FloatArray(n) { _ -> i.readFloat() }, n))
                    }
                    2 -> Fill(i.readByte().toInt(), i.readInt(), i.readInt(), i.readInt(), FillPattern.entries[i.readByte().toInt()])
                    3 -> Stamp(i.readByte().toInt(), i.readUTF(), i.readFloat(), i.readFloat(), i.readFloat())
                    4 -> Text(i.readByte().toInt(), i.readUTF(), i.readFloat(), i.readFloat(), i.readFloat(), i.readInt())
                    5 -> Clear(i.readByte().toInt())
                    6 -> AddLayer(i.readByte().toInt())
                    7 -> RemoveLayer(i.readByte().toInt())
                    else -> error("Unbekannter Schritt $t")
                }
            }
        }
    }
}

/** Muster für den Farbeimer. Reihenfolge nicht ändern: sie wird gespeichert. */
enum class FillPattern(val label: String) {
    SOLID("Einfarbig"), DOTS("Punkte"), STRIPES("Streifen"), CHECKS("Karos"), HEARTS("Herzen"), WAVES("Wellen");

    /** true = kräftige Farbe, false = helle Farbe */
    fun strong(x: Int, y: Int): Boolean = when (this) {
        SOLID -> true
        DOTS -> { val row = Math.floorDiv(y, 44); val dx = Math.floorMod(x + (row and 1) * 22, 44) - 22; val dy = Math.floorMod(y, 44) - 22; dx * dx + dy * dy < 13 * 13 }
        STRIPES -> Math.floorMod(x + y, 52) < 26
        CHECKS -> (Math.floorDiv(x, 32) + Math.floorDiv(y, 32)) and 1 == 0
        HEARTS -> {
            val row = Math.floorDiv(y, 56)
            val u = (Math.floorMod(x + (row and 1) * 28, 56) - 28) / 15f; val v = -(Math.floorMod(y, 56) - 30) / 15f
            val q = u * u + v * v - 1
            q * q * q - u * u * v * v * v < 0
        }
        WAVES -> Math.floorMod((y + 9 * Math.sin(x / 13.0)).toInt(), 44) < 22
    }

    companion object {
        fun light(c: Int): Int {
            fun up(v: Int) = v + ((255 - v) * .62f).toInt()
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            // Bei fast weißer Farbe wäre das Muster unsichtbar, dann lieber leicht abdunkeln
            return if (minOf(r, g, b) > 205) Color.rgb((r * .84f).toInt(), (g * .84f).toInt(), (b * .84f).toInt()) else Color.rgb(up(r), up(g), up(b))
        }
    }
}
