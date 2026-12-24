package de.malkiste.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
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
import de.malkiste.app.data.Picture
import de.malkiste.app.data.ThemeMode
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

private val thumbs = object : LruCache<String, Bitmap>(40 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

private fun caption(p: Picture): String {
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
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) app.newFromPhoto(uri) { note = Note("Dieses Foto lässt sich nicht öffnen.") } }
    val list = app.store.pictures

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(240.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Meine Bilder", Modifier.weight(1f), fontSize = 40.sp, lineHeight = 52.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp)
                    RoundButton(Icons.tune, "Einstellungen", { settings = true }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Text("Noch keine Bilder", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Text("Tippe unten rechts auf das Plus.", Modifier.padding(top = 6.dp), fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        BackHandler(menu) { menu = false }
        if (menu) Box(Modifier.fillMaxSize().clickable(MutableInteractionSource(), null) { menu = false })
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 40.dp), Arrangement.spacedBy(12.dp), Alignment.End) {
            MenuPill(menu, 2, Icons.pencil, "Leeres Blatt") { menu = false; app.newDrawing() }
            MenuPill(menu, 1, Icons.numbers, "Malen nach Zahlen") { menu = false; app.motifs() }
            MenuPill(menu, 0, Icons.photo, "Foto abpausen") { menu = false; pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
            val turn by animateFloatAsState(if (menu) 45f else 0f, label = "plus")
            Box(
                Modifier.padding(top = 8.dp).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable { menu = !menu }.semantics { contentDescription = if (menu) "Auswahl schließen" else "Neues Bild" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.plus, null, Modifier.size(44.dp).rotate(turn), MaterialTheme.colorScheme.onPrimary) }
        }

        NoteBar(note, 40.dp)
        SettingsDialog(app, settings) { settings = false }
        PictureDialog(app, chosen, { note = it }) { chosen = null }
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
            Modifier.height(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(start = 22.dp, end = 28.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.SettingsDialog(app: AppState, visible: Boolean, onClose: () -> Unit) = Dialog(visible, "Einstellungen", onClose, 600.dp) {
    val prefs = app.prefs
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Aussehen", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(prefs.theme == m, { prefs.theme = m }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size), Modifier.height(52.dp)) { Text(m.label, fontSize = 17.sp) }
            }
        }
    }
    SwitchRow("Nur Stift", "Finger und Hand malen nicht mit.", prefs.stylusOnly) { prefs.stylusOnly = it; prefs.stylusKnown = true }
    SwitchRow("Glatte Formen", "Stift am Ende kurz still halten, dann wird der Kreis rund.", prefs.snapping) { prefs.snapping = it }
    Text("Tipp: Halte im Menü ein Bild lange gedrückt, um es umzubenennen, zu kopieren oder zu löschen.", fontSize = 16.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    var step by remember { mutableStateOf(0) } // 0 Auswahl, 1 Umbenennen, 2 Löschen
    LaunchedEffect(picture) { if (picture != null) { last = picture; step = 0 } }
    val p = picture ?: last ?: return
    Dialog(picture != null, when (step) { 1 -> "Neuer Name"; 2 -> "Bild löschen?"; else -> p.name }, onClose, 480.dp) {
        when (step) {
            0 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionRow(Icons.pencil, "Umbenennen", { step = 1 })
                ActionRow(Icons.copy, "Kopie machen", { app.store.duplicate(p); onClose() })
                ActionRow(Icons.trash, "Löschen", { step = 2 }, MaterialTheme.colorScheme.error)
            }
            1 -> {
                // Alter Name ist markiert: einfach lostippen ersetzt ihn
                var name by remember(p.id) { mutableStateOf(TextFieldValue(p.name, TextRange(0, p.name.length))) }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
                val save = { if (name.text.isNotBlank()) { app.store.rename(p, name.text.trim()); onClose() } }
                OutlinedTextField(
                    name, { if (it.text.length <= 40) name = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, shape = RoundedCornerShape(20.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, fontFamily = Figtree),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
                )
                BigButton("Speichern", save, Modifier.align(Alignment.End), Icons.check, enabled = name.text.isNotBlank())
            }
            else -> {
                Text("„${p.name}“ ist danach für immer weg.", fontSize = 18.sp, lineHeight = 26.sp)
                Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
                    BigButton("Behalten", onClose, tonal = true)
                    BigButton("Löschen", { app.store.delete(p); say(Note("Bild gelöscht.")); onClose() }, danger = true)
                }
            }
        }
    }
}

@Composable
fun MotifScreen(app: AppState) {
    BackHandler { app.home() }
    val levels = listOf(1 to "Leicht", 2 to "Mittel", 3 to "Schwer")
    LazyVerticalGrid(
        GridCells.Adaptive(240.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Icons.back, "Zurück", { app.home() }, color = MaterialTheme.colorScheme.surfaceContainer, size = 56.dp)
                Spacer(Modifier.width(20.dp))
                Text("Malen nach Zahlen", fontSize = 40.sp, lineHeight = 52.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp)
            }
        }
        for ((level, title) in levels) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(title, Modifier.padding(top = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
            items(Art.motifs.filter { it.level == level }, key = { it.id }) { m ->
                Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { app.newNumbers(m) }, Arrangement.spacedBy(10.dp)) {
                    val pic by produceState(thumbs["motif/${m.id}"]) {
                        if (value == null) value = withContext(Dispatchers.Default) { m.render(640, m.regions.indices.toSet()) }.also { thumbs.put("motif/${m.id}", it) }
                    }
                    Box(Modifier.fillMaxWidth().height(172.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                        pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(m.name, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                        Text("${m.regions.size} Felder, ${m.palette.size} Farben", fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
