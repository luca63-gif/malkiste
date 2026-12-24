package de.malkiste.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color.WHITE
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.malkiste.app.AppState
import de.malkiste.app.data.Picture
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Motif
import de.malkiste.app.engine.PhotoMotif
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class ShelfKind(val title: String) { NUMBERS("Malen nach Zahlen"), COLOR("Ausmalbilder"), LEARN("Zeichnen lernen"), DOTS("Punkte verbinden") }

private class Card(val key: String, val name: String, val text: String, val art: () -> Bitmap, val go: () -> Unit)

private fun sheet(draw: (Canvas) -> Unit) = Bitmap.createBitmap(480, 300, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.drawColor(WHITE); draw(c) }

private fun cards(app: AppState, kind: ShelfKind): List<Pair<String, List<Card>>> = when (kind) {
    ShelfKind.NUMBERS -> listOf(1 to "Leicht", 2 to "Mittel", 3 to "Schwer").map { (l, t) ->
        t to Art.motifs.filter { it.level == l }.map { m -> Card("n/${m.id}", m.name, "${m.regions.size} Felder, ${m.palette.size} Farben", { m.render(640, m.regions.indices.toSet()) }) { app.newNumbers(m) } }
    }
    ShelfKind.COLOR -> listOf("Szenen" to Art.motifs.map { m -> Card("a/${m.id}", m.name, "Große Szene", { m.render(640, emptySet(), true) }) { app.newColoring(m.name) { w, h -> m.lineSheet(w, h) } } }) +
        Art.categories.map { k -> k to Art.stickers.filter { it.cat == k }.map { f -> Card("f/${f.id}", f.name, "Einzelne Figur", { sheet { f.drawLines(it, 240f, 150f, 270f) } }) { app.newColoring(f.name) { w, h -> f.lineSheet(w, h, w * .53f, h * .45f, h * .8f) } } } }
    ShelfKind.LEARN -> Art.categories.map { k -> k to Art.lessons.filter { it.cat == k }.map { f -> Card("l/${f.id}", f.name, "${f.steps.size} Schritte", { sheet { f.draw(it, 240f, 150f, 260f) } }) { app.newLesson(f) } } }.filter { it.second.isNotEmpty() }
    ShelfKind.DOTS -> { var i = 0; Art.riddles.map { (t, l) -> t to l.map { (id, n) -> i++; val f = Art.sticker(id); val d = f.dots(n); Card("p/$id", "Rätsel $i", "${d.size} Punkte", { sheet { drawDots(it, f, d, 0, 0f, .4f, false) } }) { app.newDots(f, n) } } } }
}

@Composable
private fun Header(app: AppState, title: String, extra: @Composable () -> Unit = {}) = Row(verticalAlignment = Alignment.CenterVertically) {
    RoundButton(Icons.back, "Zurück", { app.home() }, color = MaterialTheme.colorScheme.surfaceContainer, size = 56.dp)
    Spacer(Modifier.width(20.dp))
    Text(title, Modifier.weight(1f), fontSize = 40.sp, lineHeight = 52.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp)
    extra()
}

/** Auswahl aller Vorlagen einer Art, oben nach Gruppen filterbar. */
@Composable
fun ShelfScreen(app: AppState, kind: ShelfKind) {
    BackHandler { app.home() }
    val cs = MaterialTheme.colorScheme
    val groups = remember(kind) { cards(app, kind) }
    var only by remember(kind) { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<Note?>(null) }
    LaunchedEffect(note) { if (note != null) { delay(3500); note = null } }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) app.photoFields(uri, kind == ShelfKind.COLOR) { note = Note("Dieses Foto lässt sich nicht öffnen.") } }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(240.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Header(app, kind.title) { if (kind == ShelfKind.NUMBERS || kind == ShelfKind.COLOR) BigButton("Eigenes Foto", { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, icon = Icons.photo) }
                    PillRow(listOf<String?>(null) + groups.map { it.first }, only, { it ?: "Alle" }) { only = it }
                }
            }
            for ((title, list) in groups) if (only == null || only == title) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text(title, Modifier.padding(top = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
                items(list, key = { it.key }) { c ->
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = c.go), Arrangement.spacedBy(10.dp)) {
                        val pic by produceState(thumbs[c.key], c.key) { if (value == null) value = withContext(Dispatchers.Default) { c.art() }.also { thumbs.put(c.key, it) } }
                        Box(Modifier.fillMaxWidth().height(172.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh)) { pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                        Column(Modifier.padding(bottom = 4.dp)) {
                            Text(c.name, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(c.text, fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        NoteBar(note, 40.dp)
    }
}

/** Papierkorb: antippen, dann zurückholen oder endgültig löschen. */
@Composable
fun TrashScreen(app: AppState) {
    BackHandler { app.home() }
    val cs = MaterialTheme.colorScheme
    val list = app.store.trash
    var chosen by remember { mutableStateOf<Picture?>(null) }
    var all by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(240.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Header(app, "Papierkorb") { if (list.isNotEmpty()) BigButton("Alles leeren", { all = true }, icon = Icons.trash, tonal = true) }
                    Text("Bilder bleiben hier 30 Tage und verschwinden dann von selbst.", fontSize = 18.sp, color = cs.onSurfaceVariant)
                }
            }
            items(list, key = { it.id }) { p ->
                Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { sure = false; chosen = p }, Arrangement.spacedBy(12.dp)) {
                    Thumb(app, p, Modifier.fillMaxWidth().height(208.dp))
                    Column(Modifier.padding(bottom = 4.dp)) {
                        Text(p.name, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        val d = app.store.daysLeft(p)
                        Text(if (d == 1L) "Noch 1 Tag" else "Noch $d Tage", fontSize = 15.sp, lineHeight = 22.sp, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
        if (list.isEmpty()) Text("Der Papierkorb ist leer.", Modifier.align(Alignment.Center), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        var last by remember { mutableStateOf<Picture?>(null) }
        if (chosen != null) last = chosen
        val p = last
        if (p != null) Dialog(chosen != null, if (sure) "Für immer löschen?" else p.name, { chosen = null }, 500.dp) {
            if (!sure) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionRow(Icons.restore, "Zurückholen", { app.store.restore(p); chosen = null })
                ActionRow(Icons.trash, "Für immer löschen", { sure = true }, cs.error)
            } else {
                Text("„${p.name}“ lässt sich danach nicht mehr zurückholen.", fontSize = 18.sp, lineHeight = 26.sp)
                Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
                    BigButton("Behalten", { chosen = null }, tonal = true)
                    BigButton("Löschen", { app.store.erase(listOf(p)); chosen = null }, danger = true)
                }
            }
        }
        Dialog(all, "Papierkorb leeren?", { all = false }, 500.dp) {
            Text("Alle Bilder darin sind danach für immer weg.", fontSize = 18.sp, lineHeight = 26.sp)
            Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
                BigButton("Behalten", { all = false }, tonal = true)
                BigButton("Leeren", { app.store.erase(app.store.trash); all = false }, danger = true)
            }
        }
    }
}

// ---------- Eigenes Malen nach Zahlen ----------

/** Rechnet das Foto in ein Motiv um. Liefert die Beschreibung zum Speichern und das Motiv selbst. */
private fun convert(photo: Bitmap, level: PhotoMotif.Level): Pair<String, Motif> {
    val w = 320; val h = 200
    val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    // Mittigen Ausschnitt nehmen und in Stufen verkleinern, damit nichts flimmert
    val k = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
    var src = photo
    while (src.width * k * (photo.width.toFloat() / src.width) < src.width / 2) src = Bitmap.createScaledBitmap(src, src.width / 2, maxOf(1, src.height / 2), true)
    val q = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
    Canvas(small).apply { drawColor(WHITE); translate((w - src.width * q) / 2, (h - src.height * q) / 2); scale(q, q); drawBitmap(src, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
    val px = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
    val r = PhotoMotif.make(px, w, h, level)
    val o = JSONObject().put("id", Picture.OWN).put("name", "Mein Foto").put("level", 0).put("deco", JSONArray())
        .put("pal", JSONArray(r.palette.map { "#%06X".format(it and 0xFFFFFF) })).put("names", JSONArray(r.names))
        .put("regions", JSONArray(r.fields.map { JSONObject().put("n", it.color).put("d", it.path).put("eo", 1) }))
    return o.toString() to Art.motifFrom(o)
}

@Composable
fun PhotoScreen(app: AppState, photo: Bitmap, coloring: Boolean) {
    BackHandler { app.home() }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 40.dp)) {
        Header(app, if (coloring) "Dein Foto als Ausmalbild" else "Dein Foto nach Zahlen")
        Text("Such dir aus, wie schwer es sein soll. Das Foto bleibt auf dem Tablet.", Modifier.padding(top = 12.dp, bottom = 32.dp), fontSize = 19.sp, color = cs.onSurfaceVariant)
        Row(Modifier.weight(1f), Arrangement.spacedBy(24.dp)) {
            for (l in PhotoMotif.levels) {
                val made by produceState<Triple<String, Motif, Bitmap>?>(null) { value = withContext(Dispatchers.Default) { convert(photo, l).let { (s, m) -> Triple(s, m, m.render(800, if (coloring) emptySet() else m.regions.indices.toSet())) } } }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainer).clickable(enabled = made != null) { made?.let { if (coloring) app.newColoring(app.store.nextName("Mein Foto")) { w, h -> it.second.lineSheet(w, h) } else app.newNumbers(it.second, it.first) } }.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(18.dp)).background(cs.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        made?.let { Image(it.third.asImageBitmap(), null, Modifier.fillMaxSize()) } ?: CircularProgressIndicator()
                    }
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.label, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Text(made?.let { if (coloring) "${it.second.regions.size} Felder" else "${it.second.regions.size} Felder, ${it.second.palette.size} Farben" } ?: "Einen Moment …", fontSize = 16.sp, color = cs.onSurfaceVariant)
                        }
                        Icon(Icons.next, null, Modifier.size(28.dp), cs.primary)
                    }
                }
            }
        }
    }
}
