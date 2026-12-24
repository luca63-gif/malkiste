package de.malkiste.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.FillPattern
import de.malkiste.app.engine.Op
import de.malkiste.app.engine.PaintDoc
import de.malkiste.app.engine.Paper
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Kleines Fenster neben einer Leiste, wird mit dem X geschlossen. */
@Composable
private fun BoxScope.Popup(visible: Boolean, onClose: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    LaunchedEffect(visible) { if (visible) PenGate.opened() }
    BackHandler(visible, onClose)
    if (visible) Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) {})
    AnimatedVisibility(visible, modifier, enter = fadeIn() + scaleIn(initialScale = .94f), exit = fadeOut() + scaleOut(targetScale = .96f)) {
        Surface(Modifier.clickable(MutableInteractionSource(), null) {}, RoundedCornerShape(32.dp), MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp) { content() }
    }
}

@Composable
private fun PopupTitle(text: String, modifier: Modifier, onClose: () -> Unit) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f).padding(start = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    RoundButton(Icons.close, "Schließen", onClose)
}

@Composable
fun BoxScope.PensPopup(s: DrawState, visible: Boolean, onClose: () -> Unit) = Popup(visible, onClose, Modifier.align(Alignment.CenterStart).padding(start = 124.dp)) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(8.dp)) {
        PopupTitle("Welcher Stift soll hierher?", Modifier.width(592.dp), onClose)
        for (row in Tool.entries.filter { it.isPen }.chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in row) {
                val on = s.tool == t
                Column(
                    Modifier.width(112.dp).clip(RoundedCornerShape(24.dp)).background(if (on) cs.primary else Color.Transparent).clickable { s.swapPen(t); onClose() }.padding(top = 14.dp, bottom = 12.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
                ) {
                    PenArt(t, Color(s.prefs.color), Modifier.size(52.dp, 116.dp).clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)))
                    Text(t.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (on) cs.onPrimary else cs.onSurface)
                }
            }
        }
    }
}

@Composable
fun BoxScope.LayersPopup(s: DrawState, visible: Boolean, onClose: () -> Unit) = Popup(visible, onClose, Modifier.align(Alignment.TopEnd).padding(top = 100.dp, end = 24.dp)) {
    val cs = MaterialTheme.colorScheme
    val doc = s.doc
    Column(Modifier.width(372.dp).padding(20.dp), Arrangement.spacedBy(12.dp)) {
        PopupTitle("Ebenen", Modifier.fillMaxWidth(), onClose)
        for (i in doc.layers.indices.reversed()) {
            val l = doc.layers[i]; val on = i == doc.active
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (on) cs.primaryContainer else cs.surfaceContainerHigh).clickable { doc.active = i }.padding(8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                val pic = remember(l, l.rev) { Bitmap.createScaledBitmap(l.bmp, 176, 176 * doc.h / doc.w, true).asImageBitmap() }
                Image(pic, null, Modifier.size(88.dp, 55.dp).clip(RoundedCornerShape(12.dp)).background(Color(doc.paper.color)), contentScale = ContentScale.Crop)
                Text("Ebene ${i + 1}", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                RoundButton(if (l.visible) Icons.eye else Icons.eyeOff, if (l.visible) "Ausblenden" else "Einblenden", { doc.toggle(l) })
                RoundButton(Icons.trash, "Ebene löschen", { doc.removeLayer(i) }, enabled = doc.layers.size > 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("Neue", { doc.addLayer() }, Modifier.weight(1f), Icons.plus, enabled = doc.layers.size < PaintDoc.MAX_LAYERS)
            BigButton("Leeren", { doc.clear() }, Modifier.weight(1f), Icons.trash, tonal = true)
        }
    }
}

private class Tile(val icon: ImageVector, val title: String, val text: String, val on: Boolean = false, val go: () -> Unit)

@Composable
fun BoxScope.MoreSheet(s: DrawState, visible: Boolean, onClose: () -> Unit, pickPhoto: () -> Unit) = BottomSheet(visible, "Funktionen", onClose) {
    val dark = LocalDark.current
    val tint = if (dark) listOf(0xFF24456B, 0xFF5C4712, 0xFF63313A, 0xFF1F5040) else listOf(0xFFD9E5FF, 0xFFFFE7A8, 0xFFFFD9DC, 0xFFC9F0DB)
    val p = s.prefs
    val tiles = listOf(
        Tile(Icons.mirror, "Spiegeln", if (s.symmetry == Symmetry.OFF) "Malt auf beiden Seiten gleichzeitig" else "An: ${s.symmetry.label}", s.symmetry != Symmetry.OFF) { s.overlay = Overlay.SYMMETRY },
        Tile(Icons.shapes, "Glatte Formen", if (p.snapping) "An: am Ende still halten, dann wird die Form sauber" else "Aus: Striche bleiben, wie sie sind", p.snapping) { p.snapping = !p.snapping },
        Tile(Icons.sticker, "Sticker", "Aufkleben, antippen und verändern") { s.overlay = Overlay.STICKERS },
        Tile(Icons.photo, "Foto abpausen", "Foto blass unterlegen und nachmalen", s.doc.photo != null) { if (s.doc.photo == null) { onClose(); pickPhoto() } else s.overlay = Overlay.PHOTO },
        Tile(Icons.pipette, "Pipette", "Eine Farbe direkt aus dem Bild nehmen") { s.use(Tool.PIPETTE); onClose() },
        Tile(Icons.lasso, "Auswählen", "Umkreisen, dann schieben, drehen oder kopieren") { s.use(Tool.SELECT); onClose() },
        Tile(Icons.ruler, "Lineal", if (s.ruler == null) "Gerade Linien an der Kante" else "An: liegt auf dem Blatt", s.ruler != null) { s.toggleRuler(); onClose() },
        Tile(Icons.play, "Film ansehen", "Zeigt, wie das Bild entstanden ist") { if (s.doc.ops.isEmpty()) { s.note = Note("Male erst etwas, dann gibt es einen Film."); onClose() } else s.overlay = Overlay.FILM },
        Tile(Icons.paper, "Papier", "Bunt, liniert, Comic, Weltraum und mehr", s.doc.paper != Paper.WHITE) { s.overlay = Overlay.PAPER },
        Tile(Icons.text, "Text", "Wörter ins Bild schreiben") { s.overlay = Overlay.TEXT },
        Tile(Icons.share, "Teilen", "Als Bild speichern oder verschicken") { s.overlay = Overlay.SHARE },
    )
    val cs = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
        tiles.chunked(4).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEachIndexed { c, t ->
                    Row(
                        Modifier.weight(1f).height(112.dp).clip(RoundedCornerShape(28.dp)).background(if (t.on) cs.primaryContainer else cs.surfaceContainer).clickable(onClick = t.go).padding(horizontal = 18.dp),
                        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(60.dp).background(Color(tint[(r + c) % 4]), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) { Icon(t.icon, null, Modifier.size(32.dp), cs.onSurface) }
                        Column {
                            Text(t.title, fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(t.text, fontSize = 15.sp, lineHeight = 20.sp, color = if (t.on) cs.onPrimaryContainer else cs.onSurfaceVariant, maxLines = 3)
                        }
                    }
                }
                if (row.size < 4) androidx.compose.foundation.layout.Spacer(Modifier.weight((4 - row.size).toFloat()))
            }
        }
    }
}

@Composable
fun BoxScope.ToolDialogs(s: DrawState, close: () -> Unit, pickPhoto: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val o = s.overlay
    Dialog(o == Overlay.SYMMETRY, "Spiegeln", close, 640.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (m in Symmetry.entries) Choice(m.label, s.symmetry == m, { s.symmetry = m; close() }, Modifier.weight(1f)) {
                androidx.compose.foundation.Canvas(Modifier.size(84.dp)) {
                    val n = when (m) { Symmetry.OFF -> 1; Symmetry.MIRROR -> 2; Symmetry.FOUR -> 4; Symmetry.MANDALA -> 12 }
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas; val st = Art.sticker("herz"); val r = size.width / 2
                        when (n) {
                            1 -> st.draw(nc, r, r, r)
                            2 -> { st.draw(nc, r * .5f, r, r * .8f); st.draw(nc, r * 1.5f, r, r * .8f) }
                            4 -> for (x in listOf(.5f, 1.5f)) for (y in listOf(.5f, 1.5f)) st.draw(nc, r * x, r * y, r * .75f)
                            else -> for (i in 0 until 8) { nc.save(); nc.rotate(i * 45f, r, r); st.draw(nc, r, r * .3f, r * .5f); nc.restore() }
                        }
                    }
                }
            }
        }
    }
    PaperDialog(o == Overlay.PAPER, "Papier", s.doc.paper, close) { s.usePaper(it); close() }
    Dialog(o == Overlay.PATTERNS, "Wie soll der Farbeimer füllen?", close, 1000.dp) {
        LazyVerticalGrid(GridCells.Fixed(6), Modifier.height(520.dp).clip(RoundedCornerShape(24.dp)), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(FillPattern.entries) { p ->
                Choice(p.label, s.prefs.pattern == p, { s.prefs.pattern = p; s.choose(Tool.BUCKET); close() }, Modifier) {
                    val pic = remember(p, s.prefs.color) {
                        val c = s.prefs.color; val light = FillPattern.light(c)
                        Bitmap.createBitmap(IntArray(200 * 120) { if (p == FillPattern.SOLID) c else p.color(it % 200, it / 200, c, light, 0, 0, 200, 120) }, 200, 120, Bitmap.Config.ARGB_8888).asImageBitmap()
                    }
                    Image(pic, null, Modifier.size(124.dp, 74.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp)))
                }
            }
        }
    }
    Dialog(o == Overlay.STICKERS, "Sticker", close, 980.dp) {
        var cat by remember { mutableStateOf(Art.sticker(s.sticker).cat) }
        PillRow(Art.categories, cat, { it }) { cat = it }
        LazyVerticalGrid(GridCells.Fixed(8), Modifier.height(400.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Art.stickers.filter { it.cat == cat }, key = { it.id }) { st ->
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(if (s.special == Tool.STICKER && s.sticker == st.id) cs.primaryContainer else cs.surfaceContainer)
                        .clickable { s.sticker = st.id; s.use(Tool.STICKER); close() }.semantics { contentDescription = st.name }.padding(10.dp),
                ) { StickerArt(st, Modifier.fillMaxSize()) }
            }
        }
    }
    Dialog(o == Overlay.PAGE_DELETE, "Blatt löschen?", close, 480.dp) {
        Text("Dieses Blatt ist danach für immer weg. Die anderen Blätter bleiben.", fontSize = 18.sp, lineHeight = 26.sp)
        Row(Modifier.align(Alignment.End), Arrangement.spacedBy(12.dp)) {
            BigButton("Behalten", close, tonal = true)
            BigButton("Löschen", { close(); s.removePage() }, danger = true)
        }
    }
    Dialog(o == Overlay.TEXT, "Was soll im Bild stehen?", close, 600.dp) {
        var text by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
        val go = { if (text.isNotBlank()) { s.startText(text.trim()); close() } }
        OutlinedTextField(
            text, { text = it.take(40) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, shape = RoundedCornerShape(20.dp), textStyle = TextStyle(fontSize = 24.sp, fontFamily = Figtree),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }),
        )
        BigButton("Ins Bild", go, Modifier.align(Alignment.End), Icons.check, enabled = text.isNotBlank())
    }
    Dialog(o == Overlay.PHOTO, "Foto abpausen", close, 480.dp) {
        val doc = s.doc
        ActionRow(if (doc.photoVisible) Icons.eyeOff else Icons.eye, if (doc.photoVisible) "Foto verstecken" else "Foto zeigen", { doc.changePhoto(doc.photo, !doc.photoVisible); close() })
        ActionRow(Icons.photo, "Anderes Foto", { close(); pickPhoto() })
        ActionRow(Icons.trash, "Foto entfernen", { doc.changePhoto(null); close() }, cs.error)
    }
    val ctx = LocalContext.current
    Dialog(o == Overlay.SHARE, "Teilen", close, 480.dp) { ShareRows(s.app, { s.app.store.find(s.id)?.name ?: s.name }, { s.doc.flatten() }, ctx, { s.note = it }, close) }
}

@Composable
fun ShareRows(app: de.malkiste.app.AppState, name: () -> String, picture: () -> Bitmap, ctx: android.content.Context, say: (Note) -> Unit, close: () -> Unit) {
    ActionRow(Icons.save, "In der Galerie speichern", {
        close()
        app.scope.launch { say(Note(if (app.store.toGallery(picture(), name())) "Gespeichert in der Galerie, Ordner Malkiste." else "Speichern hat nicht geklappt.")) }
    })
    ActionRow(Icons.share, "Verschicken", {
        close()
        app.scope.launch { app.store.shareIntent(picture(), name())?.let(ctx::startActivity) ?: say(Note("Teilen hat nicht geklappt.")) }
    })
}

/** Papierauswahl, vor einem neuen Blatt und im Funktionsmenü. */
@Composable
fun BoxScope.PaperDialog(visible: Boolean, title: String, now: Paper?, onClose: () -> Unit, onPick: (Paper) -> Unit) = Dialog(visible, title, onClose, 1000.dp) {
    val cs = MaterialTheme.colorScheme
    LazyVerticalGrid(GridCells.Fixed(6), Modifier.height(540.dp).clip(RoundedCornerShape(24.dp)), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (g in Paper.entries.map { it.group }.distinct()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(g, Modifier.padding(start = 8.dp, top = 6.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
            items(Paper.entries.filter { it.group == g }) { p ->
                Choice(p.label, now == p, { onPick(p) }, Modifier) {
                    val pic by produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.Default) { p.preview(248, 155) }.asImageBitmap() }
                    Box(Modifier.size(124.dp, 78.dp).clip(RoundedCornerShape(12.dp)).background(Color(p.color)).border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp))) { pic?.let { Image(it, null, Modifier.fillMaxSize()) } }
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier, art: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(if (on) cs.primaryContainer else cs.surfaceContainer).clickable(onClick = onClick).padding(vertical = 16.dp, horizontal = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        art()
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, color = if (on) cs.onPrimaryContainer else cs.onSurface)
    }
}

/** Malt das Bild Schritt für Schritt noch einmal. */
@Composable
fun BoxScope.Film(s: DrawState, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var run by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    val film = remember(run) {
        PaintDoc(s.doc.w, s.doc.h, undoable = false).apply {
            prepare(s.doc)
        }
    }
    BackHandler { onClose() }
    LaunchedEffect(film) {
        val ops = s.doc.ops.toList()
        val total = ops.sumOf { if (it is Op.Stroke) it.pts.count else 30 }.coerceAtLeast(1)
        val perFrame = maxOf(2, total / (60 * 14)) // höchstens rund 14 Sekunden
        var seen = 0
        suspend fun frames(n: Int) = repeat(n) { withFrameNanos { } }
        progress = 0f
        frames(20)
        val skip = PaintDoc.lifted(ops)
        for ((n, op) in ops.withIndex()) {
            if (n in skip || op is Op.Lift) { seen += 30; continue }
            when (op) {
                is Op.Stroke -> {
                    film.begin(Op.Stroke(op.layer, op.tool, op.color, op.size, op.symmetry, op.seed))
                    for (i in 0 until op.pts.count) {
                        film.add(op.pts.x(i), op.pts.y(i), op.pts.p(i))
                        if (++seen % perFrame == 0) { progress = seen / total.toFloat(); frames(1) }
                    }
                    film.end()
                }
                else -> film.play(op)
            }
            if (op !is Op.Stroke) { seen += 30; progress = seen / total.toFloat(); frames(12) }
        }
        progress = 1f
    }
    Box(Modifier.matchParentSize().background(cs.surfaceContainerHighest).clickable(MutableInteractionSource(), null) {}) {
        AndroidView({ CanvasView(it) }, Modifier.fillMaxSize(), onRelease = { it.doc = null }) { v -> v.backdrop = cs.surfaceContainerHighest.toArgb(); if (v.doc !== film) v.doc = film }
        Row(Modifier.align(Alignment.BottomCenter).padding(24.dp).height(80.dp).background(cs.surfaceContainer, CircleShape).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            RoundButton(Icons.replay, "Noch einmal", { run++ }, size = 52.dp)
            Box(Modifier.width(360.dp).height(12.dp).clip(CircleShape).background(cs.surfaceVariant)) { Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(12.dp).background(cs.primary, CircleShape)) }
            BigButton("Fertig", onClose, icon = Icons.check)
        }
    }
}
