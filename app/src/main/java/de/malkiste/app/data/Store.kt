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
import de.malkiste.app.engine.Art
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
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Ein Album im Hauptmenü. */
data class Album(val id: String, val name: String)

/** Lernvorlage, die zu einem Bild gehört, und der erreichte Schritt. */
class LessonMark(val id: String, val step: Int)

/** Daumenkino: die Blätter der Reihe nach und wie viele davon je Sekunde laufen. */
class Pages(val ids: List<String>, val speed: Int)

/**
 * Eintrag im Hauptmenü. [motif] ist gesetzt, wenn es ein Malen-nach-Zahlen-Bild ist: die Kennung des Motivs,
 * [OWN] für ein eigenes Foto, oder "punkte:" und die Figur für ein Punkte-Rätsel.
 */
data class Picture(
    val id: String,
    val name: String,
    val modified: Long,
    val motif: String? = null,
    val filled: Set<Int> = emptySet(),
    val total: Int = 0,
    val album: String? = null,
    /** Zeitpunkt, zu dem das Bild im Papierkorb gelandet ist, sonst 0. */
    val deleted: Long = 0,
    val flip: Boolean = false,
) {
    val riddle get() = motif?.takeIf { it.startsWith(DOTS) }?.removePrefix(DOTS)

    companion object { const val OWN = "eigen"; const val DOTS = "punkte:" }
}

/** Legt alle Bilder im privaten App-Speicher ab, je Bild ein Ordner. Schreibt der Reihe nach im Hintergrund. */
class Store(private val ctx: Context) {
    private val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val root = File(ctx.filesDir, "bilder").apply { mkdirs() }

    var pictures by mutableStateOf<List<Picture>?>(null)
        private set
    /** Papierkorb, zuletzt Gelöschtes zuerst. */
    var trash by mutableStateOf<List<Picture>>(emptyList())
        private set
    var albums by mutableStateOf<List<Album>>(emptyList())
        private set
    private val albumFile = File(ctx.filesDir, "alben.json")

    init { scope.launch { reload() } }

    private suspend fun reload() {
        val (all, al) = withContext(io) {
            val old = System.currentTimeMillis() - KEEP_DAYS * DAY
            root.listFiles().orEmpty().mapNotNull(::readPicture).filter { p -> (p.deleted == 0L || p.deleted > old).also { if (!it) dir(p.id).deleteRecursively() } } to readAlbums(albumFile)
        }
        albums = al
        trash = all.filter { it.deleted > 0 }.sortedByDescending { it.deleted }
        pictures = all.filter { it.deleted == 0L }.sortedByDescending { it.modified }
    }

    private fun dir(id: String) = File(root, id)
    fun thumb(p: Picture) = File(dir(p.id), "thumb.webp")
    fun find(id: String) = pictures?.firstOrNull { it.id == id }

    private fun put(p: Picture) { pictures = (listOf(p) + pictures.orEmpty().filter { it.id != p.id }).sortedByDescending { it.modified } }

    fun newId() = UUID.randomUUID().toString()

    fun nextName(what: String = "Bild"): String {
        val used = pictures.orEmpty().map { it.name }.toSet()
        return generateSequence(1) { it + 1 }.map { "$what $it" }.first { it !in used }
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
        Picture(d.name, o.getString("name"), o.getLong("modified"), o.optString("motif").ifEmpty { null }, List(f.length()) { f.getInt(it) }.toSet(), o.optInt("total"), o.optString("album").ifEmpty { null }, o.optLong("deleted"), o.optBoolean("flip"))
    } catch (e: Exception) { Log.w("Malkiste", "Bild ${d.name} nicht lesbar", e); null }

    private fun writeMeta(p: Picture, extra: JSONObject.() -> Unit = {}) {
        val f = meta(p.id)
        val o = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        o.put("name", p.name).put("modified", p.modified).put("total", p.total).put("filled", JSONArray(p.filled.toList()))
        p.motif?.let { o.put("motif", it) }
        o.put("album", p.album ?: "").put("deleted", p.deleted).put("flip", p.flip)
        o.extra()
        f.replace { it.write(o.toString().toByteArray()) }
    }

    /** Sichert ein gemaltes Bild. Unveränderte Ebenen werden nicht noch einmal geschrieben. Im Daumenkino ist [page] das offene Blatt. */
    fun save(id: String, name: String, doc: PaintDoc, lesson: LessonMark? = null, album: String? = null, pages: Pages? = null, page: String? = null) {
        if (doc.busy || doc.drawing) return
        val p = Picture(id, name, System.currentTimeMillis(), total = pages?.ids?.size ?: 0, album = find(id)?.album ?: album, flip = pages != null)
        put(p)
        class Shot(val index: Int, val copy: Bitmap?)
        val shots = doc.layers.mapIndexed { i, l ->
            val key = l.rev * 8 + i
            Shot(i, if (l.savedRev == key) null else l.bmp.copy(Bitmap.Config.ARGB_8888, false).also { l.savedRev = key })
        }
        val ops = ArrayList(doc.ops)
        val visible = doc.layers.map { it.visible }
        val active = doc.active; val paper = doc.paper; val photo = doc.photo; val photoVisible = doc.photoVisible; val base = doc.base; val lines = doc.lines
        val flat = doc.flatten()
        scope.launch(io) {
            try {
                val d = (if (page == null) dir(id) else pageDir(id, page)).apply { mkdirs() }
                for (s in shots) s.copy?.let { it.saveTo(File(d, "ebene${s.index}.png")); it.recycle() }
                File(d, "schritte.bin").replace { o -> DataOutputStream(o.buffered()).also { Op.write(it, ops); it.flush() } }
                val pf = File(d, "foto.png"); val key = d.path
                if (photo == null) pf.delete() else if (!pf.exists() || photoStamp[key] !== photo) { photo.saveTo(pf); photoStamp[key] = photo }
                if (base != null && !File(d, "start.png").exists()) base.saveTo(File(d, "start.png"))
                if (lines != null && !File(d, "linien.png").exists()) lines.saveTo(File(d, "linien.png"))
                val content: JSONObject.() -> Unit = {
                    put("w", doc.w).put("h", doc.h).put("paper", paper.name).put("active", active).put("photoVisible", photoVisible)
                    put("visible", JSONArray(visible))
                    lesson?.let { put("lesson", it.id).put("step", it.step) }
                }
                if (page == null) { writeMeta(p, content); thumbOf(flat, 640).saveTo(thumb(p), Bitmap.CompressFormat.WEBP_LOSSY, 88) }
                else {
                    File(d, "bild.json").replace { it.write(JSONObject().apply(content).toString().toByteArray()) }
                    thumbOf(flat, 1280).saveTo(File(d, SHEET), Bitmap.CompressFormat.WEBP_LOSSY, 90)
                    writePages(p, pages!!)
                }
                flat.recycle()
                refresh(p)
            } catch (e: Exception) { Log.e("Malkiste", "Speichern fehlgeschlagen", e) }
        }
    }

    private fun thumbOf(b: Bitmap, w: Int) = Bitmap.createScaledBitmap(b, w, w * b.height / b.width, true)

    // ---------- Daumenkino ----------

    private fun pageDir(id: String, page: String) = File(dir(id), "seiten/$page")

    private fun writePages(p: Picture, pages: Pages) {
        writeMeta(p) { put("pages", JSONArray(pages.ids)).put("speed", pages.speed) }
        decode(File(pageDir(p.id, pages.ids.first()), SHEET))?.let { thumbOf(it, 640).saveTo(thumb(p), Bitmap.CompressFormat.WEBP_LOSSY, 88) }
    }

    suspend fun pages(id: String): Pages? = withContext(io) {
        runCatching { JSONObject(meta(id).readText()).let { o -> val a = o.getJSONArray("pages"); Pages(List(a.length()) { a.getString(it) }, o.optInt("speed", 6)) } }.getOrNull()
    }

    fun savePages(id: String, pages: Pages) { val p = find(id)?.copy(total = pages.ids.size) ?: return; put(p); scope.launch(io) { runCatching { writePages(p, pages); refresh(p) } } }

    fun copyPage(id: String, from: String, to: String) { scope.launch(io) { runCatching { pageDir(id, from).copyRecursively(pageDir(id, to)) } } }
    fun deletePage(id: String, page: String) { scope.launch(io) { pageDir(id, page).deleteRecursively() } }

    /** Das fertige Blatt für den Film und als blasse Hilfe. */
    suspend fun sheet(id: String, page: String): Bitmap? = withContext(io) { decode(File(pageDir(id, page), SHEET)) }

    private val photoStamp = HashMap<String, Bitmap>()

    /** Stößt das Neuladen des Vorschaubilds an, sobald die Datei fertig ist. */
    private suspend fun refresh(p: Picture) = withContext(Dispatchers.Main) { thumbVersion[p.id] = (thumbVersion[p.id] ?: 0) + 1 }
    val thumbVersion = androidx.compose.runtime.mutableStateMapOf<String, Int>()

    suspend fun lesson(id: String): LessonMark? = withContext(io) { runCatching { JSONObject(meta(id).readText()).let { o -> o.optString("lesson").ifEmpty { null }?.let { LessonMark(it, o.optInt("step")) } } }.getOrNull() }

    suspend fun load(id: String, page: String? = null): PaintDoc? = withContext(io) {
        try {
            val d = if (page == null) dir(id) else pageDir(id, page)
            val o = JSONObject(File(d, "bild.json").readText())
            val vis = o.getJSONArray("visible")
            val doc = PaintDoc(o.getInt("w"), o.getInt("h"))
            doc.start(List(vis.length()) { decode(File(d, "ebene$it.png")) ?: Bitmap.createBitmap(doc.w, doc.h, Bitmap.Config.ARGB_8888) })
            doc.layers.forEachIndexed { i, l -> l.visible = vis.getBoolean(i); l.savedRev = l.rev * 8 + i }
            doc.active = o.optInt("active").coerceIn(0, doc.layers.lastIndex)
            doc.changePaper(Paper.entries.firstOrNull { it.name == o.optString("paper") } ?: Paper.WHITE)
            decode(File(d, "foto.png"))?.let { photoStamp[d.path] = it; doc.changePhoto(it, o.optBoolean("photoVisible", true)) }
            doc.base = decode(File(d, "start.png"))
            decode(File(d, "linien.png"))?.let(doc::changeLines)
            doc.ops = ArrayList(readOps(d))
            doc
        } catch (e: Exception) { Log.e("Malkiste", "Laden fehlgeschlagen", e); null }
    }

    private fun readOps(d: File): List<Op> = runCatching { DataInputStream(File(d, "schritte.bin").inputStream().buffered()).use { Op.read(it) } }.getOrDefault(emptyList())

    /** Das Motiv eines Malen-nach-Zahlen-Bilds, auch wenn es aus einem eigenen Foto stammt. */
    suspend fun motif(p: Picture): Motif? = if (p.motif == Picture.OWN) withContext(io) { runCatching { Art.motifFrom(JSONObject(File(dir(p.id), "motiv.json").readText())) }.getOrNull() } else p.motif?.let(Art::motif)

    /** [own] ist die Beschreibung eines eigenen Motivs, nur beim ersten Sichern nötig. */
    fun saveNumbers(p: Picture, own: String? = null, render: () -> Bitmap) {
        put(p)
        scope.launch(io) {
            try {
                dir(p.id).mkdirs()
                if (own != null) File(dir(p.id), "motiv.json").replace { it.write(own.toByteArray()) }
                writeMeta(p)
                val b = render()
                b.saveTo(thumb(p), Bitmap.CompressFormat.WEBP_LOSSY, 88)
                refresh(p)
            } catch (e: Exception) { Log.e("Malkiste", "Speichern fehlgeschlagen", e) }
        }
    }

    fun rename(p: Picture, name: String) { val q = p.copy(name = name); put(q); scope.launch(io) { runCatching { writeMeta(q) } } }

    private fun change(p: Picture) { scope.launch(io) { runCatching { writeMeta(p) } } }

    /** Legt das Bild in den Papierkorb. Dort bleibt es 30 Tage. */
    fun delete(p: Picture) {
        val q = p.copy(deleted = System.currentTimeMillis())
        pictures = pictures.orEmpty().filter { it.id != p.id }
        trash = listOf(q) + trash
        change(q)
    }

    fun restore(p: Picture) {
        val q = p.copy(deleted = 0, album = p.album?.takeIf { a -> albums.any { it.id == a } })
        trash = trash.filter { it.id != p.id }
        put(q); change(q)
    }

    fun erase(list: List<Picture>) {
        val ids = list.map { it.id }.toSet()
        trash = trash.filter { it.id !in ids }
        scope.launch(io) { ids.forEach { dir(it).deleteRecursively() } }
    }

    fun daysLeft(p: Picture) = (KEEP_DAYS - (System.currentTimeMillis() - p.deleted) / DAY).coerceAtLeast(1)

    // ---------- Alben ----------

    private fun readAlbums(f: File): List<Album> = runCatching { JSONArray(f.readText()).let { a -> List(a.length()) { a.getJSONObject(it).run { Album(getString("id"), getString("name")) } } } }.getOrDefault(emptyList())

    private fun keepAlbums(l: List<Album>) {
        albums = l
        scope.launch(io) { runCatching { albumFile.replace { it.write(JSONArray(l.map { a -> JSONObject().put("id", a.id).put("name", a.name) }).toString().toByteArray()) } } }
    }

    fun addAlbum(name: String) = Album(newId(), name).also { keepAlbums(albums + it) }
    fun renameAlbum(a: Album, name: String) = keepAlbums(albums.map { if (it.id == a.id) it.copy(name = name) else it })
    /** Löscht nur das Album. Die Bilder bleiben im Hauptmenü. */
    fun removeAlbum(a: Album) { pictures.orEmpty().filter { it.album == a.id }.forEach { move(it, null) }; keepAlbums(albums.filter { it.id != a.id }) }
    fun move(p: Picture, album: String?) { val q = p.copy(album = album); pictures = pictures.orEmpty().map { if (it.id == p.id) q else it }; change(q) }

    // ---------- Sicherung ----------

    /** Schreibt alle Bilder und Alben in eine Datei. Liefert die Zahl der Bilder oder null bei einem Fehler. */
    suspend fun backup(to: Uri): Int? = withContext(io) {
        try {
            val dirs = root.listFiles().orEmpty().filter { readPicture(it)?.deleted == 0L }
            ZipOutputStream(ctx.contentResolver.openOutputStream(to, "wt")!!.buffered()).use { z ->
                z.setLevel(1) // die Bilder sind schon gepackt
                fun add(name: String, f: File) { z.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
                z.putNextEntry(ZipEntry(MARK)); z.write("1".toByteArray()); z.closeEntry()
                if (albumFile.exists()) add("alben.json", albumFile)
                for (d in dirs) for (f in d.walk()) if (f.isFile) add("bilder/" + f.relativeTo(root).invariantSeparatorsPath, f)
            }
            dirs.size
        } catch (e: Exception) { Log.e("Malkiste", "Sicherung fehlgeschlagen", e); null }
    }

    /** Holt Bilder aus einer Sicherung. Neuere Fassungen auf dem Tablet bleiben. Liefert die Zahl der geholten Bilder. */
    suspend fun restoreBackup(from: Uri): Int? {
        val n = withContext(io) {
            val tmp = File(ctx.cacheDir, "sicherung").apply { deleteRecursively(); mkdirs() }
            try {
                var ours = false
                ZipInputStream(ctx.contentResolver.openInputStream(from)!!.buffered()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (e.name == MARK) ours = true
                        // Nur eigene Dateinamen annehmen, damit nichts außerhalb des Ordners landet
                        if (e.isDirectory || (e.name != "alben.json" && !ENTRY.matches(e.name))) continue
                        check(tmp.usableSpace > 200L * 1024 * 1024) { "Zu wenig Speicher" }
                        val f = File(tmp, e.name); f.parentFile!!.mkdirs(); f.outputStream().use { z.copyTo(it) }
                    }
                }
                check(ours) { "Keine Malkiste-Sicherung" }
                var count = 0
                for (d in File(tmp, "bilder").listFiles().orEmpty()) {
                    val p = readPicture(d) ?: continue
                    val here = dir(p.id); val mine = if (here.exists()) readPicture(here) else null
                    if (mine != null && mine.deleted == 0L && mine.modified >= p.modified) continue
                    here.deleteRecursively(); d.copyRecursively(here); count++
                }
                val add = readAlbums(File(tmp, "alben.json")); val have = readAlbums(albumFile)
                val all = have + add.filter { a -> have.none { it.id == a.id } }
                if (all != have) albumFile.replace { it.write(JSONArray(all.map { a -> JSONObject().put("id", a.id).put("name", a.name) }).toString().toByteArray()) }
                count
            } catch (e: Exception) { Log.e("Malkiste", "Zurückholen fehlgeschlagen", e); null } finally { tmp.deleteRecursively() }
        }
        if (n != null) { reload(); pictures.orEmpty().forEach { thumbVersion[it.id] = (thumbVersion[it.id] ?: 0) + 1 } }
        return n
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

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val KEEP_DAYS = 30L
        const val SHEET = "blatt.webp"
        const val MARK = "malkiste-sicherung"
        val ENTRY = Regex("bilder/[0-9a-f-]{36}/(seiten/[0-9a-f-]{36}/)?[a-z0-9]+\\.(json|png|bin|webp)")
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
