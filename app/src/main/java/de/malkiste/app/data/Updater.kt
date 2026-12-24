package de.malkiste.app.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Ist Version [a] neuer als [b]? Vergleicht Zahl für Zahl, „2.10“ ist also neuer als „2.9“. */
fun newerVersion(a: String, b: String): Boolean {
    fun parts(s: String) = s.trim().removePrefix("v").split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val x = parts(a); val y = parts(b)
    for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
    return false
}

/**
 * Fragt beim Start auf GitHub nach einer neuen Version. Dabei wird nichts über das Tablet oder die Bilder verschickt.
 * Ohne Internet passiert einfach nichts.
 */
class Updater(private val ctx: Context, private val scope: CoroutineScope) {
    enum class Step { ASK, PERMIT, LOAD, READY, FAILED }
    class Offer(val version: String, val url: String, val size: Long, val sha: String?)

    private val mine = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    var offer by mutableStateOf<Offer?>(null)
        private set
    var step by mutableStateOf(Step.ASK)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    private var askedAt = 0L
    private var asking = false
    private val dir = File(ctx.cacheDir, "update")
    private val file = File(dir, "Malkiste.apk")

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000; readTimeout = 15000
        setRequestProperty("User-Agent", "Malkiste") // sonst stünde hier das Gerätemodell
    }

    /** Bei jedem Start, und wenn die App lange offen war, beim Zurückkommen. */
    fun check() {
        val now = SystemClock.elapsedRealtime()
        if (asking || offer != null || askedAt != 0L && now - askedAt < 3 * 3600_000L) return
        asking = true
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    val c = open(LATEST)
                    try {
                        if (c.responseCode != 200) return@runCatching null
                        val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                        val v = o.getString("tag_name").removePrefix("v")
                        val list = o.getJSONArray("assets")
                        val a = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") }
                        askedAt = now
                        if (a == null || !newerVersion(v, mine.versionName ?: "0") || !a.getString("browser_download_url").startsWith(DOWNLOADS)) null
                        else Offer(v, a.getString("browser_download_url"), a.getLong("size"), a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
                    } finally { c.disconnect() }
                }.getOrNull()
            }
            asking = false
            if (found == null) withContext(Dispatchers.IO) { dir.deleteRecursively() } // Reste des letzten Updates
            else { step = Step.ASK; offer = found }
        }
    }

    fun later() { offer = null }

    private val allowed get() = ctx.packageManager.canRequestPackageInstalls()

    /** Einstellungsseite, auf der Android einmalig um Erlaubnis fragt. */
    fun permitPage() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    /** Zurück von der Einstellungsseite. */
    fun permitted() { if (allowed) load() }

    fun load() {
        val o = offer ?: return
        if (!allowed) { step = Step.PERMIT; return }
        if (step == Step.LOAD) return
        step = Step.LOAD; progress = 0f
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { fetch(o) }.getOrDefault(false) }
            if (offer !== o) return@launch // inzwischen geschlossen
            if (ok) { step = Step.READY; install() } else step = Step.FAILED
        }
    }

    private suspend fun fetch(o: Offer): Boolean = withContext(Dispatchers.IO) {
        dir.deleteRecursively(); dir.mkdirs()
        val c = open(o.url); val sum = MessageDigest.getInstance("SHA-256"); var n = 0L
        try {
            if (c.responseCode != 200) return@withContext false
            c.inputStream.use { i ->
                file.outputStream().use { out ->
                    val b = ByteArray(64 * 1024)
                    while (true) {
                        val k = i.read(b); if (k < 0) break
                        ensureActive()
                        out.write(b, 0, k); sum.update(b, 0, k); n += k
                        progress = (n / o.size.toFloat()).coerceAtMost(1f)
                    }
                }
            }
        } finally { c.disconnect() }
        // Vollständig, unverändert, und wirklich eine neuere Malkiste? Die Unterschrift prüft Android beim Installieren.
        val sha = sum.digest().joinToString("") { "%02x".format(it) }
        val info = ctx.packageManager.getPackageArchiveInfo(file.path, 0)
        n == o.size && (o.sha == null || o.sha.equals(sha, true)) && info?.packageName == ctx.packageName && info.longVersionCode > mine.longVersionCode
    }

    /** Übergibt an Android, das vor dem Installieren selbst noch einmal fragt. */
    fun install() {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".teilen", file)
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK).apply { clipData = ClipData.newRawUri(null, uri) })
        }.onFailure { step = Step.FAILED }
    }

    private companion object {
        const val LATEST = "https://api.github.com/repos/luca63-gif/malkiste/releases/latest"
        const val DOWNLOADS = "https://github.com/luca63-gif/malkiste/releases/download/"
    }
}
