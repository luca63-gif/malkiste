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

/** Kleines Fenster neben einer Leiste. Tippen daneben schließt. */
@Composable
private fun BoxScope.Popup(visible: Boolean, onClose: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    BackHandler(visible, onClose)
    if (visible) Box(Modifier.matchParentSize().clickable(MutableInteractionSource(), null, onClick = onClose))
    AnimatedVisibility(visible, modifier, enter = fadeIn() + scaleIn(initialScale = .94f), exit = fadeOut() + scaleOut(targetScale = .96f)) {
        Surface(Modifier.clickable(MutableInteractionSource(), null) {}, RoundedCornerShape(32.dp), MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp) { content() }
    }
}

@Composable
fun BoxScope.PensPopup(s: DrawState, visible: Boolean, onClose: () -> Unit) = Popup(visible, onClose, Modifier.align(Alignment.CenterStart).padding(start = 124.dp)) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(8.dp)) {
        Text("Alle Stifte", Modifier.padding(start = 8.dp, bottom = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        for (row in Tool.entries.filter { it.isPen }.chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in row) {
                val on = s.tool == t
                Column(
                    Modifier.width(112.dp).clip(RoundedCornerShape(24.dp)).background(if (on) cs.primary else Color.Transparent).clickable { s.choose(t); onClose() }.padding(top = 14.dp, bottom = 12.dp),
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
        Text("Ebenen", Modifier.padding(start = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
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
fun BoxScope.MoreSheet(s: DrawState, visible: Boolean, onClose: () -> Unit, pickPhoto: () -> Unit) = BottomSheet(visible, "Mehr", onClose) {
    val dark = LocalDark.current
    val tint = if (dark) listOf(0xFF24456B, 0xFF5C4712, 0xFF63313A, 0xFF1F5040) else listOf(0xFFD9E5FF, 0xFFFFE7A8, 0xFFFFD9DC, 0xFFC9F0DB)
    val p = s.prefs
    val tiles = listOf(
        Tile(Icons.mirror, "Spiegeln", if (s.symmetry == Symmetry.OFF) "Malt auf beiden Seiten gleichzeitig" else "An: ${s.symmetry.label}", s.symmetry != Symmetry.OFF) { s.overlay = Overlay.SYMMETRY },
        Tile(Icons.shapes, "Glatte Formen", if (p.snapping) "An: kurz still halten, dann wird der Kreis rund" else "Aus: Striche bleiben, wie sie sind", p.snapping) { p.snapping = !p.snapping },
        Tile(Icons.sticker, "Sticker", "Sterne, Herzen und Tiere aufkleben") { s.overlay = Overlay.STICKERS },
        Tile(Icons.photo, "Foto abpausen", "Foto blass unterlegen und nachmalen", s.doc.photo != null) { if (s.doc.photo == null) { onClose(); pickPhoto() } else s.overlay = Overlay.PHOTO },
        Tile(Icons.layers, "Ebenen", "Malen, ohne das Bild darunter zu ändern") { s.overlay = Overlay.LAYERS },
        Tile(Icons.pipette, "Pipette", "Eine Farbe direkt aus dem Bild nehmen") { s.special = Tool.PIPETTE; onClose() },
        Tile(Icons.pattern, "Muster füllen", if (p.pattern == FillPattern.SOLID) "Farbeimer mit Punkten und Streifen" else "An: ${p.pattern.label}", p.pattern != FillPattern.SOLID) { s.overlay = Overlay.PATTERNS },
        Tile(Icons.play, "Film ansehen", "Zeigt, wie das Bild entstanden ist") { if (s.doc.ops.isEmpty()) { s.note = Note("Male erst etwas, dann gibt es einen Film."); onClose() } else s.overlay = Overlay.FILM },
        Tile(Icons.paper, "Papier", "Weiß, bunt, schwarz, kariert oder liniert", s.doc.paper != Paper.WHITE) { s.overlay = Overlay.PAPER },
        Tile(Icons.text, "Text", "Wörter ins Bild schreiben") { s.overlay = Overlay.TEXT },
        Tile(Icons.stylus, "Nur Stift", if (p.stylusOnly) "An: Finger und Hand malen nicht mit" else "Aus: Finger malen auch", p.stylusOnly) { p.stylusOnly = !p.stylusOnly; p.stylusKnown = true },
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
    Dialog(o == Overlay.PAPER, "Papier", close, 640.dp) {
        for (row in Paper.entries.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (p in row) Choice(p.label, s.doc.paper == p, { s.usePaper(p); close() }, Modifier.weight(1f)) {
                androidx.compose.foundation.Canvas(Modifier.size(104.dp, 72.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp))) {
                    drawIntoCanvas { it.nativeCanvas.scale(.6f, .6f); p.draw(it.nativeCanvas, android.graphics.Rect(0, 0, (size.width / .6f).toInt() + 1, (size.height / .6f).toInt() + 1)) }
                }
            }
        }
    }
    Dialog(o == Overlay.PATTERNS, "Muster für den Farbeimer", close, 640.dp) {
        for (row in FillPattern.entries.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (p in row) Choice(p.label, s.prefs.pattern == p, { s.prefs.pattern = p; s.choose(Tool.BUCKET); close() }, Modifier.weight(1f)) {
                val pic = remember(p, s.prefs.color) {
                    val light = FillPattern.light(s.prefs.color)
                    Bitmap.createBitmap(IntArray(200 * 120) { if (p.strong(it % 200, it / 200)) s.prefs.color else light }, 200, 120, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
                Image(pic, null, Modifier.size(128.dp, 76.dp).clip(RoundedCornerShape(12.dp)))
            }
        }
    }
    Dialog(o == Overlay.STICKERS, "Sticker", close, 860.dp) {
        for (row in Art.stickers.chunked(8)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (st in row) Box(
                Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(if (s.special == Tool.STICKER && s.sticker == st.id) cs.primaryContainer else cs.surfaceContainer)
                    .clickable { s.sticker = st.id; s.placing = null; s.special = Tool.STICKER; close() }.semantics { contentDescription = st.name }.padding(10.dp),
            ) { StickerArt(st, Modifier.fillMaxSize()) }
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
            start(s.doc.base?.let { listOf(it.copy(Bitmap.Config.ARGB_8888, true)) } ?: emptyList())
            changePaper(s.doc.paper)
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
        for (op in ops) {
            when (op) {
                is Op.Stroke -> {
                    film.begin(Op.Stroke(op.layer, op.tool, op.color, op.size, op.symmetry, op.seed))
                    for (i in 0 until op.pts.count) {
                        film.add(op.pts.x(i), op.pts.y(i), op.pts.p(i))
                        if (++seen % perFrame == 0) { progress = seen / total.toFloat(); frames(1) }
                    }
                    film.end()
                }
                is Op.Fill -> film.fill(op)
                is Op.Stamp -> film.stamp(op)
                is Op.Text -> film.text(op)
                is Op.Clear -> { film.active = op.layer; film.clear() }
                is Op.AddLayer -> { film.active = op.index - 1; film.addLayer() }
                is Op.RemoveLayer -> film.removeLayer(op.index)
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
