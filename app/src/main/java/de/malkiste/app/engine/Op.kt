package de.malkiste.app.engine

import java.io.DataInputStream
import java.io.DataOutputStream

/** Ein Schritt am Bild. Die Liste aller Schritte ist die Aufnahme für „Film ansehen“. */
sealed class Op {
    class Stroke(val layer: Int, val tool: Tool, val color: Int, val size: Float, val symmetry: Symmetry, val seed: Long, val pts: Points = Points()) : Op()
    class Fill(val layer: Int, val x: Int, val y: Int, val color: Int, val pattern: FillPattern) : Op()
    class Stamp(val layer: Int, val sticker: String, val x: Float, val y: Float, val size: Float, val rot: Float = 0f) : Op()
    class Text(val layer: Int, val text: String, val x: Float, val y: Float, val size: Float, val color: Int, val rot: Float = 0f) : Op()
    class Clear(val layer: Int) : Op()
    class AddLayer(val index: Int) : Op()
    class RemoveLayer(val index: Int) : Op()
    /** Der Sticker oder Text aus Schritt [target] wurde wieder hochgenommen. */
    class Lift(val target: Int) : Op()
    /** Ein umkreistes Stück wurde ausgeschnitten. */
    class Cut(val layer: Int, val pts: Points) : Op()
    /** Das zuletzt ausgeschnittene Stück wurde eingesetzt. */
    class Paste(val layer: Int, val x: Float, val y: Float, val scale: Float, val rot: Float) : Op()

    companion object {
        private const val VERSION = 2

        fun write(o: DataOutputStream, ops: List<Op>) {
            fun pts(p: Points) { o.writeInt(p.size); for (i in 0 until p.size) o.writeFloat(p.data[i]) }
            o.writeInt(VERSION); o.writeInt(ops.size)
            for (op in ops) when (op) {
                is Stroke -> {
                    o.writeByte(1); o.writeByte(op.layer); o.writeByte(op.tool.ordinal); o.writeInt(op.color); o.writeFloat(op.size)
                    o.writeByte(op.symmetry.ordinal); o.writeLong(op.seed); pts(op.pts)
                }
                is Fill -> { o.writeByte(2); o.writeByte(op.layer); o.writeInt(op.x); o.writeInt(op.y); o.writeInt(op.color); o.writeByte(op.pattern.ordinal) }
                is Stamp -> { o.writeByte(3); o.writeByte(op.layer); o.writeUTF(op.sticker); o.writeFloat(op.x); o.writeFloat(op.y); o.writeFloat(op.size); o.writeFloat(op.rot) }
                is Text -> { o.writeByte(4); o.writeByte(op.layer); o.writeUTF(op.text); o.writeFloat(op.x); o.writeFloat(op.y); o.writeFloat(op.size); o.writeInt(op.color); o.writeFloat(op.rot) }
                is Clear -> { o.writeByte(5); o.writeByte(op.layer) }
                is AddLayer -> { o.writeByte(6); o.writeByte(op.index) }
                is RemoveLayer -> { o.writeByte(7); o.writeByte(op.index) }
                is Lift -> { o.writeByte(8); o.writeInt(op.target) }
                is Cut -> { o.writeByte(9); o.writeByte(op.layer); pts(op.pts) }
                is Paste -> { o.writeByte(10); o.writeByte(op.layer); o.writeFloat(op.x); o.writeFloat(op.y); o.writeFloat(op.scale); o.writeFloat(op.rot) }
            }
        }

        /** Liest auch Aufnahmen aus Version 1.0, dort gab es noch keine Drehung. */
        fun read(i: DataInputStream): List<Op> {
            val v = i.readInt()
            require(v in 1..VERSION)
            fun pts(): Points { val n = i.readInt(); return Points(FloatArray(n) { i.readFloat() }, n) }
            fun rot() = if (v >= 2) i.readFloat() else 0f
            return List(i.readInt()) {
                when (val t = i.readByte().toInt()) {
                    1 -> {
                        val layer = i.readByte().toInt(); val tool = Tool.entries[i.readByte().toInt()]; val color = i.readInt(); val size = i.readFloat()
                        val sym = Symmetry.entries[i.readByte().toInt()]; val seed = i.readLong()
                        Stroke(layer, tool, color, size, sym, seed, pts())
                    }
                    2 -> Fill(i.readByte().toInt(), i.readInt(), i.readInt(), i.readInt(), FillPattern.entries[i.readByte().toInt()])
                    3 -> Stamp(i.readByte().toInt(), i.readUTF(), i.readFloat(), i.readFloat(), i.readFloat(), rot())
                    4 -> Text(i.readByte().toInt(), i.readUTF(), i.readFloat(), i.readFloat(), i.readFloat(), i.readInt(), rot())
                    5 -> Clear(i.readByte().toInt())
                    6 -> AddLayer(i.readByte().toInt())
                    7 -> RemoveLayer(i.readByte().toInt())
                    8 -> Lift(i.readInt())
                    9 -> Cut(i.readByte().toInt(), pts())
                    10 -> Paste(i.readByte().toInt(), i.readFloat(), i.readFloat(), i.readFloat(), i.readFloat())
                    else -> error("Unbekannter Schritt $t")
                }
            }
        }

        /** Auf welcher Ebene liegt der Schritt [i] heute? -1, wenn die Ebene weg oder geleert ist. */
        fun layerNow(ops: List<Op>, i: Int): Int {
            var l = when (val o = ops[i]) { is Stamp -> o.layer; is Text -> o.layer; else -> return -1 }
            for (k in i + 1 until ops.size) when (val o = ops[k]) {
                is AddLayer -> if (l >= o.index) l++
                is RemoveLayer -> if (l == o.index) return -1 else if (l > o.index) l--
                is Clear -> if (l == o.layer) return -1
                is Lift -> if (o.target == i) return -1
                else -> Unit
            }
            return l
        }
    }
}
