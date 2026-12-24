package de.malkiste.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.malkiste.app.AppState
import de.malkiste.app.data.Album
import de.malkiste.app.data.Picture
import de.malkiste.app.data.ThemeMode
import de.malkiste.app.data.Updater
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.material3.LinearProgressIndicator
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Sticker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val thumbs = object : LruCache<String, Bitmap>(40 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

private fun caption(p: Picture): String {
    if (p.flip) return if (p.total == 1) "Daumenkino, 1 Blatt" else "Daumenkino, ${p.total} Blätter"
    if (p.riddle != null) return if (p.filled.size == p.total) "Punkte verbunden" else "Punkte, ${p.filled.size} von ${p.total}"
    if (p.motif != null) return if (p.filled.size == p.total) "Nach Zahlen, fertig" else "Nach Zahlen, ${p.filled.size} von ${p.total}"
    val d = Instant.ofEpochMilli(p.modified).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (val n = ChronoUnit.DAYS.between(d, LocalDate.now())) {
        0L -> "Heute"
        1L -> "Gestern"
        else -> d.format(DateTimeFormatter.ofPattern(if (n < 7) "EEEE" else "d. MMMM yyyy", Locale.GERMAN))
    }
}

@Composable
fun StickerArt(s: Sticker, modifier: Modifier) = androidx.compose.foundation.Canvas(modifier) {
    drawIntoCanvas { s.draw(it.nativeCanvas, size.width / 2, size.height / 2, size.minDimension) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(app: AppState) {
    var menu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Picture?>(null) }
    var note by remember { mutableStateOf<Note?>(null) }
    LaunchedEffect(note) { if (note != null) { delay(3500); note = null } }
    var paper by remember { mutableStateOf(false) }
    var newAlbum by remember { mutableStateOf(false) }
    var editAlbum by remember { mutableStateOf<Album?>(null) }
    var photo by remember { mutableStateOf(false) }
    var use by rememberSaveable { mutableStateOf(0) } // 0 Ausmalbild, 1 nach Zahlen, 2 abpausen
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        val failed = { note = Note("Dieses Foto lässt sich nicht öffnen.") }
        if (uri != null) { if (use == 2) app.newFromPhoto(uri, failed) else app.photoFields(uri, use == 0, failed) }
    }
    fun choose(what: Int) { photo = false; use = what; pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    val albums = app.store.albums
    val album = albums.firstOrNull { it.id == app.album }
    LaunchedEffect(albums) { if (app.store.pictures != null && album == null) app.album = null }
    BackHandler(album != null) { app.album = null }
    val list = app.store.pictures?.filter { album == null || it.album == album.id }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(240.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(album?.name ?: "Meine Bilder", Modifier.weight(1f), fontSize = 40.sp, lineHeight = 52.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        RoundButton(Icons.trash, "Papierkorb", { app.trash() }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        RoundButton(Icons.tune, "Einstellungen", { settings = true }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    PillRow(listOf<Album?>(null) + albums, album, { it?.name ?: "Alle" }, icon = { if (it == null) null else Icons.folder }, onHold = { if (it != null) editAlbum = it }, last = {
                        RoundButton(Icons.plus, "Neues Album", { newAlbum = true }, color = MaterialTheme.colorScheme.surfaceContainerHigh)
                    }) { app.album = it?.id }
                }
            }
            items(list.orEmpty(), key = { it.id }) { p ->
                Column(
                    Modifier.animateItem().clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClickLabel = "Mehr", onLongClick = { chosen = p }) { app.open(p) { note = Note("Dieses Bild lässt sich nicht öffnen.") } },
                    Arrangement.spacedBy(12.dp),
                ) {
                    Thumb(app, p, Modifier.fillMaxWidth().height(208.dp))
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(p.name, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(caption(p), fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (list != null && list.isEmpty()) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            StickerArt(Art.sticker("schmetterling"), Modifier.size(200.dp))
            Spacer(Modifier.height(20.dp))
            Text(if (album == null) "Noch keine Bilder" else "Dieses Album ist noch leer", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Text("Tippe unten rechts auf das Plus.", Modifier.padding(top = 6.dp), fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        LaunchedEffect(menu) { if (menu) PenGate.opened() }
        BackHandler(menu) { menu = false }
        if (menu) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {})
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 40.dp), Arrangement.spacedBy(10.dp), Alignment.End) {
            MenuPill(menu, 6, Icons.pencil, "Leeres Blatt") { menu = false; paper = true }
            MenuPill(menu, 5, Icons.learn, "Zeichnen lernen") { menu = false; app.shelf(ShelfKind.LEARN) }
            MenuPill(menu, 4, Icons.numbers, "Malen nach Zahlen") { menu = false; app.shelf(ShelfKind.NUMBERS) }
            MenuPill(menu, 3, Icons.palette, "Ausmalbild") { menu = false; app.shelf(ShelfKind.COLOR) }
            MenuPill(menu, 2, Icons.dots, "Punkte verbinden") { menu = false; app.shelf(ShelfKind.DOTS) }
            MenuPill(menu, 1, Icons.film, "Daumenkino") { menu = false; app.newDrawing(flip = true) }
            MenuPill(menu, 0, Icons.photo, "Eigenes Foto") { menu = false; photo = true }
            val turn by animateFloatAsState(if (menu) 45f else 0f, label = "plus")
            Box(
                Modifier.padding(top = 8.dp).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable { menu = !menu; PenGate.opened() }.semantics { contentDescription = if (menu) "Auswahl schließen" else "Neues Bild" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.plus, null, Modifier.size(44.dp).rotate(turn), MaterialTheme.colorScheme.onPrimary) }
        }

        NoteBar(note, 40.dp)
        SettingsDialog(app, settings, { note = it }) { settings = false }
        PaperDialog(paper, "Welches Papier möchtest du?", null, { paper = false }) { paper = false; app.newDrawing(paper = it) }
        Dialog(photo, "Was möchtest du mit deinem Foto machen?", { photo = false }, 620.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionRow(Icons.palette, "Ein Ausmalbild daraus machen", { choose(0) })
                ActionRow(Icons.numbers, "Nach Zahlen malen", { choose(1) })
                ActionRow(Icons.pencil, "Abpausen", { choose(2) })
            }
        }
        Dialog(newAlbum, "Neues Album", { newAlbum = false }, 480.dp) { NameField("", "Anlegen") { app.album = app.store.addAlbum(it).id; newAlbum = false } }
        AlbumDialog(app, editAlbum) { editAlbum = null }
        PictureDialog(app, chosen, { note = it }) { chosen = null }
        // Nicht dazwischenfunken, wenn gerade etwas anderes offen ist
        UpdateDialog(app.updater, !menu && !settings && !paper && !newAlbum && !photo && editAlbum == null && chosen == null)
    }
}

@Composable
fun Thumb(app: AppState, p: Picture, modifier: Modifier) {
    val v = app.store.thumbVersion[p.id] ?: 0
    val key = "${p.id}/$v"
    // Das alte Vorschaubild bleibt stehen, bis das neue fertig ist
    var shown by remember(p.id) { mutableStateOf(thumbs[key]) }
    LaunchedEffect(key) {
        shown = thumbs[key] ?: withContext(Dispatchers.IO) { BitmapFactory.decodeFile(app.store.thumb(p).path) }?.also { thumbs.put(key, it) } ?: shown
    }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun MenuPill(open: Boolean, order: Int, icon: ImageVector, text: String, onClick: () -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(tween(160, order * 45)) + slideInVertically(tween(220, order * 45)) { it / 2 }, exit = fadeOut(tween(100)) + slideOutVertically(tween(120)) { it / 3 }) {
        Row(
            Modifier.height(60.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(start = 22.dp, end = 28.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.SettingsDialog(app: AppState, visible: Boolean, say: (Note) -> Unit, onClose: () -> Unit) {
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if (uri != null) app.scope.launch { say(Note("Wird gesichert …")); val n = app.store.backup(uri); say(Note(if (n == null) "Sichern hat nicht geklappt." else if (n == 1) "Ein Bild gesichert." else "$n Bilder gesichert.")) }
    }
    val load = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) app.scope.launch { say(Note("Wird zurückgeholt …")); val n = app.store.restoreBackup(uri); say(Note(if (n == null) "Das ist keine Sicherung von Malkiste." else if (n == 0) "Alle Bilder sind schon da." else if (n == 1) "Ein Bild zurückgeholt." else "$n Bilder zurückgeholt.")) }
    }
    Dialog(visible, "Einstellungen", onClose, 620.dp) {
    val prefs = app.prefs
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Aussehen", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(prefs.theme == m, { prefs.theme = m }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size), Modifier.height(52.dp)) { Text(m.label, fontSize = 17.sp) }
            }
        }
    }
    SwitchRow("Glatte Formen", "Stift am Ende still halten, dann wird aus dem Strich eine saubere Form.", prefs.snapping) { prefs.snapping = it }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Sicherung", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        ActionRow(Icons.box, "Alle Bilder in eine Datei sichern", { onClose(); save.launch("Malkiste-Sicherung-${LocalDate.now()}.zip") })
        ActionRow(Icons.restore, "Sicherung zurückholen", { onClose(); load.launch(arrayOf("application/zip", "application/octet-stream")) })
    }
    Text("Tipp: Halte ein Bild oder ein Album lange gedrückt, um es zu ändern.", fontSize = 16.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.AlbumDialog(app: AppState, album: Album?, onClose: () -> Unit) {
    var last by remember { mutableStateOf<Album?>(null) }
    var rename by remember { mutableStateOf(false) }
    LaunchedEffect(album) { if (album != null) { last = album; rename = false } }
    val a = album ?: last ?: return
    Dialog(album != null, if (rename) "Neuer Name" else a.name, onClose, 480.dp) {
        if (rename) NameField(a.name, "Speichern") { app.store.renameAlbum(a, it); onClose() }
        else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionRow(Icons.pencil, "Umbenennen", { rename = true })
            ActionRow(Icons.trash, "Album auflösen", { app.store.removeAlbum(a); onClose() }, MaterialTheme.colorScheme.error)
            Text("Die Bilder darin bleiben erhalten.", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, text: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(MutableInteractionSource(), null) { set(!on) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(text, fontSize = 16.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, set)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.PictureDialog(app: AppState, picture: Picture?, say: (Note) -> Unit, onClose: () -> Unit) {
    var last by remember { mutableStateOf<Picture?>(null) }
    var step by remember { mutableStateOf(0) } // 0 Auswahl, 1 Umbenennen, 2 Album, 3 neues Album
    LaunchedEffect(picture) { if (picture != null) { last = picture; step = 0 } }
    val p = picture ?: last ?: return
    Dialog(picture != null, when (step) { 1 -> "Neuer Name"; 2 -> "In welches Album?"; 3 -> "Neues Album"; else -> p.name }, onClose, 480.dp) {
        when (step) {
            0 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionRow(Icons.pencil, "Umbenennen", { step = 1 })
                ActionRow(Icons.copy, "Kopie machen", { app.store.duplicate(p); onClose() })
                ActionRow(Icons.folder, "In ein Album legen", { step = if (app.store.albums.isEmpty()) 3 else 2 })
                ActionRow(Icons.trash, "Löschen", { app.store.delete(p); say(Note("Liegt jetzt 30 Tage im Papierkorb.", "Zurückholen") { app.store.trash.firstOrNull { it.id == p.id }?.let(app.store::restore); say(Note("Wieder da.")) }); onClose() }, MaterialTheme.colorScheme.error)
            }
            1 -> NameField(p.name, "Speichern") { app.store.rename(p, it); onClose() }
            2 -> Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                for (a in app.store.albums) ActionRow(if (p.album == a.id) Icons.check else Icons.folder, a.name, { app.store.move(p, a.id); onClose() })
                if (p.album != null) ActionRow(Icons.close, "Aus dem Album nehmen", { app.store.move(p, null); onClose() })
                ActionRow(Icons.plus, "Neues Album", { step = 3 })
            }
            else -> NameField("", "Anlegen") { app.store.move(p, app.store.addAlbum(it).id); onClose() }
        }
    }
}

/** Fragt, ob eine neue Version installiert werden soll. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.UpdateDialog(u: Updater, free: Boolean) {
    val permit = rememberLauncherForActivityResult(StartActivityForResult()) { u.permitted() }
    var last by remember { mutableStateOf(u.offer) }
    var shown by remember { mutableStateOf(false) }
    if (u.offer != null) last = u.offer
    LaunchedEffect(u.offer, free) { if (u.offer == null) shown = false else if (free) shown = true }
    val o = last ?: return
    Dialog(shown, if (u.step == Updater.Step.FAILED) "Das hat nicht geklappt" else "Neue Version ${o.version}", { u.later() }, 560.dp) {
        val text = when (u.step) {
            Updater.Step.ASK -> "Es gibt ein Update für Malkiste. Soll es jetzt installiert werden? Deine Bilder bleiben erhalten."
            Updater.Step.PERMIT -> "Android möchte einmal wissen, ob Malkiste Updates installieren darf. Schalte das auf der nächsten Seite ein und geh dann zurück."
            Updater.Step.LOAD -> "Wird geladen …"
            Updater.Step.READY -> "Das Update ist geladen. Tippe im Fenster von Android auf „Aktualisieren“."
            Updater.Step.FAILED -> "Prüfe die Internetverbindung und versuch es noch einmal."
        }
        Text(text, fontSize = 19.sp, lineHeight = 27.sp)
        if (u.step == Updater.Step.LOAD) LinearProgressIndicator({ u.progress }, Modifier.fillMaxWidth().height(10.dp).clip(CircleShape))
        else Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
            BigButton("Später", { u.later() }, tonal = true)
            when (u.step) {
                Updater.Step.PERMIT -> BigButton("Weiter", { permit.launch(u.permitPage()) })
                Updater.Step.READY -> BigButton("Installieren", { u.install() })
                Updater.Step.FAILED -> BigButton("Noch einmal", { u.load() })
                else -> BigButton("Installieren", { u.load() })
            }
        }
    }
}
