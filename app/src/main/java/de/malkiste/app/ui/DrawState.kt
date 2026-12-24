package de.malkiste.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import de.malkiste.app.AppState
import de.malkiste.app.data.LessonMark
import de.malkiste.app.data.Pages
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Floating
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Paper
import de.malkiste.app.engine.Points
import de.malkiste.app.engine.Ruler
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class Overlay { NONE, COLORS, MORE, PENS, LAYERS, PAPER, SYMMETRY, STICKERS, PATTERNS, TEXT, PHOTO, SHARE, FILM, FLIP, PAGE_DELETE }

/** Die Blätter eines Daumenkinos. */
class Flip(ids: List<String>, speed: Int) {
    val ids = mutableStateListOf<String>().apply { addAll(ids) }
    var index by mutableIntStateOf(0)
    var speed by mutableIntStateOf(speed)
    /** Das vorige Blatt scheint blass durch. */
    var onion by mutableStateOf(true)
    var loading by mutableStateOf(false)
    val page get() = ids[index]
    fun pages() = Pages(ids.toList(), speed)

    companion object { const val MAX = 40 }
}

/** Alles, was auf der Zeichenfläche gerade gilt. */
class DrawState(val app: AppState, val id: String, val name: String, start: PaintDoc, val flip: Flip? = null, lesson: LessonMark? = null) : CanvasView.Host {
    val prefs = app.prefs
    var doc by mutableStateOf(start)
        private set

    /** Sticker, Pipette, Text oder Auswählen überlagern kurz das normale Werkzeug. */
    var special by mutableStateOf<Tool?>(null)
    var sticker by mutableStateOf(Art.stickers.first().id)
    override var symmetry by mutableStateOf(Symmetry.OFF)
    override var floating by mutableStateOf<Floating?>(null)
        private set
    override var ruler by mutableStateOf<Ruler?>(null)
        private set
    var overlay by mutableStateOf(Overlay.NONE)
    /** Welcher Platz in der Leiste gerade neu belegt wird. */
    var slot by mutableIntStateOf(0)
    var note by mutableStateOf<Note?>(null)
    var zoom by mutableStateOf(false)
        private set
    var underRail by mutableStateOf(false)
        private set
    var underTop by mutableStateOf(false)
        private set
    var underBar by mutableStateOf(false)
        private set
    var underCard by mutableStateOf(false)
        private set
    var view: CanvasView? = null

    override val tool get() = special ?: prefs.tool
    override val color get() = prefs.color
    override val toolSize get() = tool.size(prefs.size(tool)) * doc.w / 1920f
    override val eraserSize get() = Tool.ERASER.size(prefs.size(Tool.ERASER)) * doc.w / 1920f
    override val snapping get() = prefs.snapping
    override val stylusOnly get() = prefs.stylusOnly

    fun choose(t: Tool) {
        settle(); special = null
        prefs.tool = t
    }

    /** Legt den Stift [t] auf den gedrückten Platz. Steckt er schon woanders, tauschen beide. */
    fun swapPen(t: Tool) {
        val r = prefs.rail.toMutableList()
        val old = r[slot]; val at = r.indexOf(t)
        if (at >= 0) r[at] = old
        r[slot] = t
        prefs.rail = r
        choose(t)
    }

    fun use(t: Tool) { settle(); special = t }

    override fun stylusSeen() {
        if (prefs.stylusKnown) return
        prefs.stylusKnown = true
        prefs.stylusOnly = true
        note = Note("Stift erkannt: Finger malen jetzt nicht mehr mit.", "Ausschalten") { prefs.stylusOnly = false; note = null }
    }

    override fun fingerIgnored() { note = Note("Gerade malt nur der Stift.", "Finger erlauben") { prefs.stylusOnly = false; note = null } }

    override fun strokeStarted(tool: Tool) { if (tool.isPen && tool != Tool.RAINBOW) prefs.used(prefs.color) }

    override fun tap(tool: Tool, x: Float, y: Float) {
        when (tool) {
            Tool.BUCKET -> { prefs.used(prefs.color); app.scope.launch { doc.fill(Op.Fill(doc.active, x.toInt(), y.toInt(), prefs.color, prefs.pattern)) } }
            Tool.STICKER -> {
                val i = doc.find(x, y)
                if (i != null && doc.ops[i] is Op.Stamp) pick(i) else floating = Floating(Floating.Kind.STICKER, sticker, null, x, y, toolSize)
            }
            Tool.SELECT -> doc.find(x, y)?.let(::pick) ?: run { note = Note("Umkreise etwas oder tippe auf einen Sticker.") }
            Tool.PIPETTE -> doc.colorAt(x.toInt(), y.toInt())?.let { prefs.color = it; special = null }
            else -> Unit
        }
    }

    // ---------- Schwebende Teile ----------

    private fun pick(i: Int) = app.scope.launch {
        val op = doc.ops[i]
        if (!doc.lift(i)) return@launch
        floating = when (op) {
            is Op.Stamp -> Floating(Floating.Kind.STICKER, op.sticker, null, op.x, op.y, op.size, op.rot, true)
            is Op.Text -> { prefs.color = op.color; Floating(Floating.Kind.TEXT, op.text, null, op.x, op.y, op.size, op.rot, true) }
            else -> null
        }
    }

    override fun lasso(p: Points) {
        val c = doc.cut(Op.Cut(doc.active, p))
        if (c == null) note = Note(if (doc.layers.size > 1) "Auf dieser Ebene ist hier nichts gemalt." else "Hier ist nichts gemalt.")
        else floating = Floating(Floating.Kind.CLIP, "", c.bmp, c.x, c.y, 1f, 0f, true)
    }

    private fun drop(f: Floating) {
        val chain = f.lifted && f.copies == 0
        when (f.kind) {
            Floating.Kind.STICKER -> doc.stamp(Op.Stamp(doc.active, f.name, f.x, f.y, f.size, f.rot), chain)
            Floating.Kind.TEXT -> doc.text(Op.Text(doc.active, f.name, f.x, f.y, f.size, prefs.color, f.rot), chain)
            Floating.Kind.CLIP -> doc.paste(Op.Paste(doc.active, f.x, f.y, f.size, f.rot), chain)
        }
    }

    /** Setzt das schwebende Teil ein. */
    fun settle() {
        val f = floating ?: return
        floating = null
        drop(f)
        if (special == Tool.TEXT) special = null
    }

    /** Lässt eine Kopie liegen und macht mit der nächsten weiter. */
    fun copyFloating() {
        val f = floating ?: return
        drop(f); f.copies++
        val d = doc.w * .03f
        f.x = (f.x + d).coerceAtMost(doc.w.toFloat()); f.y = (f.y + d).coerceAtMost(doc.h.toFloat())
        view?.invalidate()
    }

    fun deleteFloating() { floating = null; if (special == Tool.TEXT) special = null }

    /** Rückgängig, solange etwas schwebt: alles wieder wie vor dem Hochnehmen. */
    fun undo() {
        val f = floating
        if (f == null) doc.undo() else { deleteFloating(); if (f.lifted && f.copies == 0) doc.undo() }
    }

    override fun outside(x: Float, y: Float) {
        val again = special == Tool.STICKER || special == Tool.SELECT && doc.find(x, y) != null
        settle()
        if (again) tap(tool, x, y)
    }

    fun resize(v: Float) { prefs.setSize(tool, v); floating?.let { if (it.kind != Floating.Kind.CLIP) it.size = toolSize } }

    fun toggleRuler() { ruler = if (ruler != null) null else Ruler(doc.w * .52f, doc.h * .45f, 0f, doc.w * .3f, doc.w * .028f) }

    /** Werkzeugleisten werden durchsichtig, wenn der Strich darunter verläuft. */
    override fun pen(x: Float, y: Float, down: Boolean) {
        val v = view ?: return
        val dp = uiDensity(v.width, v.height, v.resources.displayMetrics.density)
        underRail = down && x < 118 * dp
        underTop = down && y < 100 * dp && x > v.width - 260 * dp
        underBar = down && (y > v.height - 116 * dp && kotlin.math.abs(x - v.width / 2) < 390 * dp || flip != null && y > v.height - 200 * dp && kotlin.math.abs(x - v.width / 2) < 300 * dp)
        underCard = down && x < 400 * dp && y < 330 * dp
    }

    override fun zoomed(on: Boolean) { zoom = on }

    fun startText(text: String) {
        settle()
        special = Tool.TEXT
        floating = Floating(Floating.Kind.TEXT, text, null, view?.let { it.toDocX(it.width / 2f) } ?: (doc.w / 2f), view?.let { it.toDocY(it.height * .42f) } ?: (doc.h / 2f), toolSize)
    }

    /** Wechselt das Papier und tauscht Schwarz und Weiß, damit der Stift sichtbar bleibt. */
    fun usePaper(p: Paper) {
        fitColor(p)
        doc.changePaper(p)
    }

    fun fitColor(p: Paper) {
        val black = 0xFF161D1D.toInt(); val white = 0xFFFFFFFF.toInt()
        if (p.dark && prefs.color == black) prefs.color = white
        if (!p.dark && prefs.color == white) prefs.color = black
    }

    fun setPhoto(b: Bitmap?) { if (b == null) note = Note("Dieses Foto lässt sich nicht öffnen.") else doc.changePhoto(b) }

    // ---------- Zeichnen lernen ----------

    val lesson = lesson?.let { Art.sticker(it.id) }
    var step by mutableIntStateOf(lesson?.step ?: 0)
        private set
    var guide by mutableStateOf(true)
    private var stepDirty = false
    fun goStep(i: Int) { step = i.coerceIn(0, this.lesson!!.steps.size); stepDirty = true }

    // ---------- Daumenkino ----------

    /** Wechselt das Blatt. Das bisherige wird vorher gesichert. */
    fun turnTo(i: Int) = flipping { f -> if (i in f.ids.indices && i != f.index) open(f, i) }

    fun addPage(copy: Boolean) = flipping { f ->
        if (f.ids.size >= Flip.MAX) { note = Note("Mehr als ${Flip.MAX} Blätter gehen nicht."); return@flipping }
        val old = f.page; val new = app.store.newId(); val paper = doc.paper
        if (copy) app.store.copyPage(id, old, new)
        f.ids.add(f.index + 1, new)
        if (copy) open(f, f.index + 1)
        else {
            f.index++
            doc = PaintDoc(doc.w, doc.h).apply { start(emptyList()); changePaper(paper) }
            store()
        }
    }

    fun removePage() = flipping { f ->
        if (f.ids.size < 2) return@flipping
        val gone = f.page; val at = f.index
        f.ids.removeAt(at); f.index = at.coerceAtMost(f.ids.lastIndex)
        app.store.savePages(id, f.pages())
        app.store.deletePage(id, gone)
        open(f, f.index)
    }

    fun setSpeed(v: Int) { flip?.let { it.speed = v; app.store.savePages(id, it.pages()) } }

    private suspend fun open(f: Flip, i: Int) {
        val d = app.store.load(id, f.ids[i])
        if (d == null) { note = Note("Dieses Blatt lässt sich nicht öffnen."); return }
        f.index = i; doc = d; savedRev = d.rev
    }

    private fun flipping(go: suspend (Flip) -> Unit) {
        val f = flip ?: return
        if (f.loading) return
        f.loading = true
        app.scope.launch {
            try {
                snapshotFlow { doc.busy }.first { !it }
                settle(); doc.end()
                if (savedRev != doc.rev || app.store.find(id) == null) store()
                go(f)
            } finally { f.loading = false }
        }
    }

    /** Sichert jetzt, damit alle Blätter für den Film fertig sind. */
    fun playFlip() = flipping { overlay = Overlay.FLIP }

    // ---------- Sichern ----------

    private var savedRev = if (app.store.find(id) != null) doc.rev else -1

    private fun store() {
        savedRev = doc.rev; stepDirty = false
        app.store.save(id, app.store.find(id)?.name ?: name, doc, lesson?.let { LessonMark(it.id, step) }, app.album, flip?.pages(), flip?.page)
    }

    fun save() {
        if (flip?.loading == true) return
        if (doc.busy) { // der Farbeimer rechnet noch: danach sichern
            app.scope.launch { snapshotFlow { doc.busy }.first { !it }; save() }
            return
        }
        doc.end(); settle()
        val new = app.store.find(id) == null
        // Ein leeres Blatt, eine unberührte Vorlage oder ein unbenutztes Kino wird nicht aufgehoben
        if (new && doc.ops.isEmpty() && doc.photo == null && doc.base == null) return
        if (savedRev == doc.rev && !stepDirty) return
        store()
    }
}
