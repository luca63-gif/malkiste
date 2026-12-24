package de.malkiste.app

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.malkiste.app.data.Picture
import de.malkiste.app.data.Prefs
import de.malkiste.app.data.Store
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Motif
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.ui.DrawScreen
import de.malkiste.app.ui.DrawState
import de.malkiste.app.ui.GalleryScreen
import de.malkiste.app.ui.MalkisteTheme
import de.malkiste.app.ui.MotifScreen
import de.malkiste.app.ui.NumbersScreen
import de.malkiste.app.ui.NumbersState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Art.load(this)
        ResourcesCompat.getFont(this, R.font.figtree)?.let { PaintDoc.typeface = it }
    }
}

sealed class Screen {
    data object Gallery : Screen()
    data object Motifs : Screen()
    class Draw(val state: DrawState) : Screen()
    class Numbers(val state: NumbersState) : Screen()
}

class AppState(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val store = Store(app)
    val scope get() = viewModelScope
    var screen by mutableStateOf<Screen>(Screen.Gallery)
        private set
    private var opening = false

    /** Blattgröße: genau der Bildschirm im Querformat, damit das Blatt ihn ganz ausfüllt. */
    private var sheet = 1920 to 1200
    fun measure(wm: WindowManager) {
        val b = wm.maximumWindowMetrics.bounds
        val l = maxOf(b.width(), b.height()); val s = minOf(b.width(), b.height())
        val k = minOf(1f, 2200f / l)
        sheet = (l * k).toInt() to (s * k).toInt()
    }

    fun newDrawing(photo: Bitmap? = null, start: Bitmap? = null, name: String? = null) {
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
        screen = Screen.Draw(DrawState(this, store.newId(), name ?: store.nextName(), doc))
    }

    fun newFromPhoto(uri: Uri, failed: () -> Unit) = scope.launch {
        val b = store.photo(uri, sheet.first, sheet.second)
        if (b == null) failed() else newDrawing(photo = b)
    }

    fun newNumbers(m: Motif) { screen = Screen.Numbers(NumbersState(this, Picture(store.newId(), m.name, System.currentTimeMillis(), m.id, emptySet(), m.regions.size), m)) }

    fun open(p: Picture, failed: () -> Unit = {}) {
        val m = p.motif?.let(Art::motif)
        if (m != null) { screen = Screen.Numbers(NumbersState(this, p, m)); return }
        if (opening) return
        opening = true
        scope.launch {
            val doc = store.load(p.id)
            opening = false
            if (doc == null) failed() else screen = Screen.Draw(DrawState(this@AppState, p.id, p.name, doc))
        }
    }

    fun motifs() { screen = Screen.Motifs }
    fun home() { save(); screen = Screen.Gallery }

    fun save() = when (val s = screen) {
        is Screen.Draw -> s.state.save()
        is Screen.Numbers -> s.state.save()
        else -> Unit
    }

    val currentId get() = when (val s = screen) { is Screen.Draw -> s.state.id; is Screen.Numbers -> s.state.picture.id; else -> null }

    /** Nach einem Neustart durch das System wieder beim offenen Bild landen. */
    fun reopen(id: String) = scope.launch {
        androidx.compose.runtime.snapshotFlow { store.pictures }.first { it != null }
        if (screen == Screen.Gallery) store.find(id)?.let { open(it) }
    }
}

class MainActivity : ComponentActivity() {
    private val app: AppState by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideBars()
        app.measure(windowManager)
        savedInstanceState?.getString("open")?.let { if (app.screen == Screen.Gallery) app.reopen(it) }
        setContent {
            MalkisteTheme(app.prefs.theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Crossfade(app.screen, animationSpec = tween(180), label = "screen") { s ->
                        when (s) {
                            Screen.Gallery -> GalleryScreen(app)
                            Screen.Motifs -> MotifScreen(app)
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
    override fun onStop() { super.onStop(); app.save() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); app.currentId?.let { outState.putString("open", it) } }
}
