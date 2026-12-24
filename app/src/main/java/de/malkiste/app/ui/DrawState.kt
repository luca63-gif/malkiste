package de.malkiste.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import de.malkiste.app.AppState
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Paper
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class Overlay { NONE, COLORS, MORE, PENS, LAYERS, PAPER, SYMMETRY, STICKERS, PATTERNS, TEXT, PHOTO, SHARE, FILM }

/** Alles, was auf der Zeichenfläche gerade gilt. */
class DrawState(val app: AppState, val id: String, val name: String, val doc: PaintDoc) : CanvasView.Host {
    val prefs = app.prefs

    /** Sticker, Pipette oder Text überlagern kurz das normale Werkzeug. */
    var special by mutableStateOf<Tool?>(null)
    var sticker by mutableStateOf(Art.stickers.first().id)
    override var symmetry by mutableStateOf(Symmetry.OFF)
    override var placing by mutableStateOf<Placing?>(null)
    var overlay by mutableStateOf(Overlay.NONE)
    var note by mutableStateOf<Note?>(null)
    var zoom by mutableStateOf(false)
        private set
    var underRail by mutableStateOf(false)
        private set
    var underTop by mutableStateOf(false)
        private set
    var underBar by mutableStateOf(false)
        private set
    var view: CanvasView? = null

    override val tool get() = special ?: prefs.tool
    override val color get() = prefs.color
    override val toolSize get() = tool.size(prefs.size(tool)) * doc.w / 1920f
    override val snapping get() = prefs.snapping
    override val stylusOnly get() = prefs.stylusOnly

    fun choose(t: Tool) {
        special = null; placing = null
        prefs.tool = t
        if (t.isPen && t !in prefs.rail) prefs.rail = prefs.rail.dropLast(1) + t
    }

    override fun stylusSeen() {
        if (prefs.stylusKnown) return
        prefs.stylusKnown = true
        prefs.stylusOnly = true
        note = Note("Stift erkannt: Finger malen jetzt nicht mehr mit.", "Ausschalten") { prefs.stylusOnly = false; note = null }
    }

    override fun fingerIgnored() { note = Note("Gerade malt nur der Stift.", "Finger erlauben") { prefs.stylusOnly = false; note = null } }

    override fun tap(tool: Tool, x: Float, y: Float) {
        when (tool) {
            Tool.BUCKET -> app.scope.launch { doc.fill(Op.Fill(doc.active, x.toInt(), y.toInt(), prefs.color, prefs.pattern)) }
            Tool.STICKER -> doc.stamp(Op.Stamp(doc.active, sticker, x, y, toolSize))
            Tool.PIPETTE -> doc.colorAt(x.toInt(), y.toInt())?.let { prefs.color = it; special = null }
            else -> Unit
        }
    }

    /** Werkzeugleisten werden durchsichtig, wenn der Strich darunter verläuft. */
    override fun pen(x: Float, y: Float, down: Boolean) {
        val v = view ?: return
        val dp = uiDensity(v.width, v.height, v.resources.displayMetrics.density)
        underRail = down && x < 118 * dp
        underTop = down && y < 100 * dp && x > v.width - 260 * dp
        underBar = down && y > v.height - 116 * dp && kotlin.math.abs(x - v.width / 2) < 390 * dp
    }

    override fun zoomed(on: Boolean) { zoom = on }

    fun startText(text: String) {
        placing = Placing(text, view?.let { it.toDocX(it.width / 2f) } ?: (doc.w / 2f), view?.let { it.toDocY(it.height * .42f) } ?: (doc.h / 2f))
        special = Tool.TEXT
    }

    fun finishText(keep: Boolean) {
        val p = placing ?: return
        if (keep) doc.text(Op.Text(doc.active, p.text, p.x, p.y, toolSize, prefs.color))
        placing = null; special = null
    }

    /** Wechselt das Papier und tauscht Schwarz und Weiß, damit der Stift sichtbar bleibt. */
    fun usePaper(p: Paper) {
        val black = 0xFF161D1D.toInt(); val white = 0xFFFFFFFF.toInt()
        if (p == Paper.BLACK && prefs.color == black) prefs.color = white
        if (p != Paper.BLACK && doc.paper == Paper.BLACK && prefs.color == white) prefs.color = black
        doc.changePaper(p)
    }

    fun setPhoto(b: Bitmap?) { if (b == null) note = Note("Dieses Foto lässt sich nicht öffnen.") else doc.changePhoto(b) }

    private var savedRev = if (app.store.find(id) != null) doc.rev else -1

    fun save() {
        if (doc.busy) { // der Farbeimer rechnet noch: danach sichern
            app.scope.launch { snapshotFlow { doc.busy }.first { !it }; save() }
            return
        }
        doc.end()
        if (savedRev == doc.rev || (doc.isBlank && app.store.find(id) == null)) return
        savedRev = doc.rev
        app.store.save(id, app.store.find(id)?.name ?: name, doc)
    }
}
