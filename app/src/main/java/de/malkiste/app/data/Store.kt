package de.malkiste.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import de.malkiste.app.engine.Motif
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Paper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** Eintrag im Hauptmenü. [motif] ist gesetzt, wenn es ein Malen-nach-Zahlen-Bild ist. */
data class Picture(
    val id: String,
    val name: String,
    val modified: Long,
    val motif: String? = null,
    val filled: Set<Int> = emptySet(),
    val total: Int = 0,
)

/** Legt alle Bilder im privaten App-Speicher ab, je Bild ein Ordner. Schreibt der Reihe nach im Hintergrund. */
class Store(private val ctx: Context) {
    private val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val root = File(ctx.filesDir, "bilder").apply { mkdirs() }

    var pictures by mutableStateOf<List<Picture>?>(null)
        private set

    init { scope.launch { pictures = withContext(io) { root.listFiles().orEmpty().mapNotNull(::readPicture).sortedByDescending { it.modified } } } }

    private fun dir(id: String) = File(root, id)
    fun thumb(p: Picture) = File(dir(p.id), "thumb.webp")
    fun find(id: String) = pictures?.firstOrNull { it.id == id }

    private fun put(p: Picture) { pictures = (listOf(p) + pictures.orEmpty().filter { it.id != p.id }).sortedByDescending { it.modified } }

    fun newId() = UUID.randomUUID().toString()

    fun nextName(): String {
        val used = pictures.orEmpty().map { it.name }.toSet()
        return generateSequence(1) { it + 1 }.map { "Bild $it" }.first { it !in used }
    }

    // ---------- Lesen und Schreiben ----------

    private fun File.replace(write: (java.io.OutputStream) -> Unit) {
        val a = AtomicFile(this)
        val o = a.startWrite()
        try { write(o); a.finishWrite(o) } catch (e: Exception) { a.failWrite(o); throw e }
    }

    private fun Bitmap.saveTo(f: File, fmt: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG, q: Int = 100) = f.replace { compress(fmt, q, it) }

    private fun decode(f: File): Bitmap? = if (f.exists()) BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inMutable = true; inScaled = false }) else null

    private fun meta(id: String) = File(dir(id), "bild.json")

    private fun readPicture(d: File): Picture? = try {
        val o = JSONObject(File(d, "bild.json").readText())
        val f = o.optJSONArray("filled") ?: JSONArray()
        Picture(d.name, o.getString("name"), o.getLong("modified"), o.optString("motif").ifEmpty { null }, List(f.length()) { f.getInt(it) }.toSet(), o.optInt("total"))
    } catch (e: Exception) { Log.w("Malkiste", "Bild ${d.name} nicht lesbar", e); null }

    private fun writeMeta(p: Picture, extra: JSONObject.() -> Unit = {}) {
        val f = meta(p.id)
        val o = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        o.put("name", p.name).put("modified", p.modified).put("total", p.total).put("filled", JSONArray(p.filled.toList()))
        p.motif?.let { o.put("motif", it) }
        o.extra()
        f.replace { it.write(o.toString().toByteArray()) }
    }

    /** Sichert ein gemaltes Bild. Unveränderte Ebenen werden nicht noch einmal geschrieben. */
    fun save(id: String, name: String, doc: PaintDoc) {
        if (doc.busy || doc.drawing) return
        val p = Picture(id, name, System.currentTimeMillis())
        put(p)
        class Shot(val index: Int, val copy: Bitmap?)
        val shots = doc.layers.mapIndexed { i, l ->
            val key = l.rev * 8 + i
            Shot(i, if (l.savedRev == key) null else l.bmp.copy(Bitmap.Config.ARGB_8888, false).also { l.savedRev = key })
        }
        val ops = ArrayList(doc.ops)
        val visible = doc.layers.map { it.visible }
        val active = doc.active; val paper = doc.paper; val photo = doc.photo; val photoVisible = doc.photoVisible; val base = doc.base
        val flat = doc.flatten()
        scope.launch(io) {
            try {
                val d = dir(id).apply { mkdirs() }
                for (s in shots) s.copy?.let { it.saveTo(File(d, "ebene${s.index}.png")); it.recycle() }
                File(d, "schritte.bin").replace { o -> DataOutputStream(o.buffered()).also { Op.write(it, ops); it.flush() } }
                val pf = File(d, "foto.png")
                if (photo == null) pf.delete() else if (!pf.exists() || photoStamp[id] !== photo) { photo.saveTo(pf); photoStamp[id] = photo }
                if (base != null && !File(d, "start.png").exists()) base.saveTo(File(d, "start.png"))
                writeMeta(p) {
                    put("w", doc.w).put("h", doc.h).put("paper", paper.name).put("active", active).put("photoVisible", photoVisible)
                    put("visible", JSONArray(visible))
                }
                val t = Bitmap.createScaledBitmap(flat, 640, 640 * flat.height / flat.width, true)
                t.saveTo(thumb(p), Bitmap.CompressFormat.WEBP_LOSSY, 88)
                flat.recycle()
                refresh(p)
            } catch (e: Exception) { Log.e("Malkiste", "Speichern fehlgeschlagen", e) }
        }
    }

    private val photoStamp = HashMap<String, Bitmap>()

    /** Stößt das Neuladen des Vorschaubilds an, sobald die Datei fertig ist. */
    private suspend fun refresh(p: Picture) = withContext(Dispatchers.Main) { thumbVersion[p.id] = (thumbVersion[p.id] ?: 0) + 1 }
    val thumbVersion = androidx.compose.runtime.mutableStateMapOf<String, Int>()

    suspend fun load(id: String): PaintDoc? = withContext(io) {
        try {
            val d = dir(id)
            val o = JSONObject(meta(id).readText())
            val vis = o.getJSONArray("visible")
            val doc = PaintDoc(o.getInt("w"), o.getInt("h"))
            doc.start(List(vis.length()) { decode(File(d, "ebene$it.png")) ?: Bitmap.createBitmap(doc.w, doc.h, Bitmap.Config.ARGB_8888) })
            doc.layers.forEachIndexed { i, l -> l.visible = vis.getBoolean(i); l.savedRev = l.rev * 8 + i }
            doc.active = o.optInt("active").coerceIn(0, doc.layers.lastIndex)
            doc.changePaper(Paper.entries.firstOrNull { it.name == o.optString("paper") } ?: Paper.WHITE)
            decode(File(d, "foto.png"))?.let { photoStamp[id] = it; doc.changePhoto(it, o.optBoolean("photoVisible", true)) }
            doc.base = decode(File(d, "start.png"))
            doc.ops = ArrayList(readOps(id))
            doc
        } catch (e: Exception) { Log.e("Malkiste", "Laden fehlgeschlagen", e); null }
    }

    private fun readOps(id: String): List<Op> = runCatching { DataInputStream(File(dir(id), "schritte.bin").inputStream().buffered()).use { Op.read(it) } }.getOrDefault(emptyList())

    fun saveNumbers(p: Picture, m: Motif) {
        put(p)
        scope.launch(io) {
            try {
                dir(p.id).mkdirs()
                writeMeta(p)
                val b = m.render(640, p.filled)
                b.saveTo(thumb(p), Bitmap.CompressFormat.WEBP_LOSSY, 88)
                refresh(p)
            } catch (e: Exception) { Log.e("Malkiste", "Speichern fehlgeschlagen", e) }
        }
    }

    fun rename(p: Picture, name: String) { val q = p.copy(name = name); put(q); scope.launch(io) { runCatching { writeMeta(q) } } }

    fun delete(p: Picture) {
        pictures = pictures.orEmpty().filter { it.id != p.id }
        scope.launch(io) { dir(p.id).deleteRecursively() }
    }

    fun duplicate(p: Picture) {
        val q = p.copy(id = newId(), name = p.name + " (Kopie)", modified = System.currentTimeMillis())
        scope.launch {
            withContext(io) { runCatching { dir(p.id).copyRecursively(dir(q.id)); writeMeta(q) } }
            put(q)
        }
    }

    // ---------- Fotos, Galerie, Teilen ----------

    /** Lädt ein Foto passend zur Blattgröße. */
    suspend fun photo(uri: Uri, maxW: Int, maxH: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                val k = minOf(1f, maxW / info.size.width.toFloat(), maxH / info.size.height.toFloat())
                d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (e: Exception) { Log.w("Malkiste", "Foto nicht lesbar", e); null }
    }

    suspend fun toGallery(b: Bitmap, name: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Malkiste")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return@withContext false
            ctx.contentResolver.openOutputStream(uri)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) { Log.e("Malkiste", "Export fehlgeschlagen", e); false }
    }

    suspend fun shareIntent(b: Bitmap, name: String): Intent? = withContext(Dispatchers.IO) {
        try {
            val f = File(File(ctx.cacheDir, "teilen").apply { deleteRecursively(); mkdirs() }, name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").ifBlank { "Bild" } + ".png")
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".teilen", f)
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, uri) }, "Bild teilen")
        } catch (e: Exception) { Log.e("Malkiste", "Teilen fehlgeschlagen", e); null }
    }
}
