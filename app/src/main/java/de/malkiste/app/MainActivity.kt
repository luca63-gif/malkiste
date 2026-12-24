package de.malkiste.app

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.malkiste.app.data.LessonMark
import de.malkiste.app.data.Picture
import de.malkiste.app.data.Prefs
import de.malkiste.app.data.Store
import de.malkiste.app.data.Updater
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Motif
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Paper
import de.malkiste.app.engine.Sticker
import de.malkiste.app.ui.DrawScreen
import de.malkiste.app.ui.DrawState
import de.malkiste.app.ui.GalleryScreen
import de.malkiste.app.ui.MalkisteTheme
import de.malkiste.app.ui.DotsScreen
import de.malkiste.app.ui.DotsState
import de.malkiste.app.ui.Flip
import de.malkiste.app.ui.PenGate
import de.malkiste.app.ui.PhotoScreen
import de.malkiste.app.ui.ShelfKind
import de.malkiste.app.ui.ShelfScreen
import de.malkiste.app.ui.TrashScreen
import de.malkiste.app.ui.NumbersScreen
import de.malkiste.app.ui.NumbersState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Art.load(this)
        ResourcesCompat.getFont(this, R.font.figtree)?.let { PaintDoc.typeface = it }
    }
}

sealed class Screen {
    data object Gallery : Screen()
    /** Auswahl der Vorlagen. */
    class Shelf(val kind: ShelfKind) : Screen()
    data object Trash : Screen()
    class Photo(val picture: Bitmap, val coloring: Boolean) : Screen()
    class Dots(val state: DotsState) : Screen()
    class Draw(val state: DrawState) : Screen()
    class Numbers(val state: NumbersState) : Screen()
}

class AppState(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val store = Store(app)
    val updater = Updater(app, viewModelScope)
    val scope get() = viewModelScope
    private var screenS by mutableStateOf<Screen>(Screen.Gallery)
    var screen: Screen
        get() = screenS
        private set(v) { from = (screenS as? Screen.Shelf)?.kind; screenS = v; PenGate.opened(v is Screen.Shelf) }
    /** Aus dieser Auswahl geöffnet: Zurück führt wieder dorthin. */
    private var from: ShelfKind? = null
    private var opening = false
    /** Das im Hauptmenü gewählte Album, neue Bilder kommen dort hinein. */
    var album by mutableStateOf<String?>(null)

    /** Blattgröße: genau der Bildschirm im Querformat, damit das Blatt ihn ganz ausfüllt. */
    private var sheet = 1920 to 1200
    fun measure(wm: WindowManager) {
        val b = wm.maximumWindowMetrics.bounds
        val l = maxOf(b.width(), b.height()); val s = minOf(b.width(), b.height())
        val k = minOf(1f, 2200f / l)
        sheet = (l * k).toInt() to (s * k).toInt()
    }

    fun newDrawing(photo: Bitmap? = null, start: Bitmap? = null, name: String? = null, paper: Paper = Paper.WHITE, lines: Bitmap? = null, lesson: LessonMark? = null, flip: Boolean = false) {
        val doc = PaintDoc(sheet.first, sheet.second)
        if (start == null) doc.start(emptyList())
        else {
            val b = Bitmap.createBitmap(doc.w, doc.h, Bitmap.Config.ARGB_8888)
            val k = maxOf(doc.w / start.width.toFloat(), doc.h / start.height.toFloat())
            val m = android.graphics.Matrix().apply { setScale(k, k); postTranslate((doc.w - start.width * k) / 2, (doc.h - start.height * k) / 2) }
            android.graphics.Canvas(b).drawBitmap(start, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            doc.base = b.copy(Bitmap.Config.ARGB_8888, false)
            doc.start(listOf(b))
        }
        if (photo != null) doc.changePhoto(photo)
        if (lines != null) doc.changeLines(lines)
        doc.changePaper(paper)
        val s = DrawState(this, store.newId(), name ?: store.nextName(if (flip) "Daumenkino" else "Bild"), doc, if (flip) Flip(listOf(store.newId()), 6) else null, lesson)
        s.fitColor(paper)
        screen = Screen.Draw(s)
    }

    fun newLesson(f: Sticker) { newDrawing(name = f.name, lesson = LessonMark(f.id, 0)) }

    /** Ausmalbild aus einer Szene oder Figur. Die Linien werden im Hintergrund gezeichnet. */
    fun newColoring(name: String, lines: (Int, Int) -> Bitmap) = scope.launch {
        if (opening) return@launch
        opening = true
        val b = withContext(Dispatchers.Default) { lines(sheet.first, sheet.second) }
        opening = false
        newDrawing(lines = b, name = name)
    }

    fun newFromPhoto(uri: Uri, failed: () -> Unit) = scope.launch {
        val b = store.photo(uri, sheet.first, sheet.second)
        if (b == null) failed() else newDrawing(photo = b)
    }

    /** Foto in Felder zerlegen: als Ausmalbild oder zum Malen nach Zahlen. */
    fun photoFields(uri: Uri, coloring: Boolean, failed: () -> Unit) = scope.launch {
        val b = store.photo(uri, 1600, 1600)
        if (b == null) failed() else screen = Screen.Photo(b, coloring)
    }

    fun newNumbers(m: Motif, own: String? = null) {
        val name = if (own == null) m.name else store.nextName("Mein Foto")
        screen = Screen.Numbers(NumbersState(this, Picture(store.newId(), name, System.currentTimeMillis(), if (own == null) m.id else Picture.OWN, emptySet(), m.regions.size, album), m, own))
    }

    fun newDots(f: Sticker, count: Int) {
        val dots = f.dots(count)
        screen = Screen.Dots(DotsState(this, Picture(store.newId(), store.nextName("Rätsel"), System.currentTimeMillis(), Picture.DOTS + f.id + ":" + count, emptySet(), dots.size, album), f, dots))
    }

    fun open(p: Picture, failed: () -> Unit = {}) {
        if (opening) return
        val r = p.riddle?.split(":")
        if (r != null) { val f = Art.sticker(r[0]); screen = Screen.Dots(DotsState(this, p, f, f.dots(r[1].toInt()))); return }
        opening = true
        scope.launch {
            val next: Screen? = if (p.motif != null) store.motif(p)?.let { Screen.Numbers(NumbersState(this@AppState, p, it)) }
            else if (p.flip) store.pages(p.id)?.let { pg -> store.load(p.id, pg.ids.first())?.let { Screen.Draw(DrawState(this@AppState, p.id, p.name, it, Flip(pg.ids, pg.speed))) } }
            else store.load(p.id)?.let { Screen.Draw(DrawState(this@AppState, p.id, p.name, it, null, store.lesson(p.id))) }
            opening = false
            if (next == null) failed() else screen = next
        }
    }

    fun shelf(k: ShelfKind) { screen = Screen.Shelf(k) }
    fun trash() { screen = Screen.Trash }
    fun home() { save(); screen = Screen.Gallery }
    /** Eine Seite zurück. */
    fun back() { val k = from; if (k != null) { save(); shelf(k) } else home() }

    fun save() = when (val s = screen) {
        is Screen.Draw -> s.state.save()
        is Screen.Numbers -> s.state.save()
        is Screen.Dots -> s.state.save()
        else -> Unit
    }

    val currentId get() = when (val s = screen) { is Screen.Draw -> s.state.id; is Screen.Numbers -> s.state.picture.id; is Screen.Dots -> s.state.picture.id; else -> null }

    /** Nach einem Neustart durch das System wieder beim offenen Bild landen. */
    fun reopen(id: String) = scope.launch {
        androidx.compose.runtime.snapshotFlow { store.pictures }.first { it != null }
        if (screen == Screen.Gallery) store.find(id)?.let { open(it) }
    }
}

class MainActivity : ComponentActivity() {
    private val app: AppState by viewModels()
    private val gate by lazy { PenGate(resources.displayMetrics) { super.dispatchTouchEvent(it) } }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean { gate.touch(e); return true }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean { gate.hover(e); return super.dispatchGenericMotionEvent(e) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideBars()
        app.measure(windowManager)
        savedInstanceState?.getString("open")?.let { if (app.screen == Screen.Gallery) app.reopen(it) }
        setContent {
            // Auf langsamen Tablets zählt die Ruhezeit erst, wenn die neue Seite wirklich zu sehen ist
            LaunchedEffect(app.screen) { repeat(2) { withFrameNanos {} }; PenGate.opened(app.screen is Screen.Shelf) }
            MalkisteTheme(app.prefs.theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Crossfade(app.screen, animationSpec = tween(180), label = "screen") { s ->
                        when (s) {
                            Screen.Gallery -> GalleryScreen(app)
                            is Screen.Shelf -> ShelfScreen(app, s.kind)
                            Screen.Trash -> TrashScreen(app)
                            is Screen.Photo -> PhotoScreen(app, s.picture, s.coloring)
                            is Screen.Dots -> DotsScreen(s.state)
                            is Screen.Draw -> DrawScreen(s.state)
                            is Screen.Numbers -> NumbersScreen(s.state)
                        }
                    }
                }
            }
        }
    }

    private fun hideBars() = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) hideBars() }
    override fun onStart() { super.onStart(); app.updater.check() }
    override fun onStop() { super.onStop(); app.save() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); app.currentId?.let { outState.putString("open", it) } }
}
