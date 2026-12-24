package de.malkiste.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.malkiste.app.engine.Art
import de.malkiste.app.engine.Paper
import de.malkiste.app.engine.Symmetry
import de.malkiste.app.engine.Tool
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Die sechs Farben der Farbleiste. */
private val quick = listOf("Schwarz" to 0xFF161D1D, "Rot" to 0xFFE5484D, "Gelb" to 0xFFFFC53D, "Grün" to 0xFF3FAE78, "Blau" to 0xFF3E8BE6, "Lila" to 0xFF8E5BD9).map { it.first to it.second.toInt() }

private const val WHITE = 0xFFFFFFFF.toInt()

@Composable
fun DrawScreen(s: DrawState) {
    val cs = MaterialTheme.colorScheme
    BackHandler { s.app.home() }
    LaunchedEffect(s.note) { if (s.note != null) { delay(4500); s.note = null } }
    // Automatisch sichern, sobald kurz nichts passiert
    LaunchedEffect(s.doc, s.doc.rev, s.step) { delay(6000); if (!s.doc.drawing && s.floating == null) s.save() }
    LaunchedEffect(Unit) { if (!s.prefs.holdShown) { delay(900); s.prefs.holdShown = true; s.note = Note("Tipp: Halte einen Stift oder den Farbeimer gedrückt.") } }
    Ghost(s)

    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) s.app.scope.launch { s.setPhoto(s.app.store.photo(uri, s.doc.w, s.doc.h)) }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            { CanvasView(it).apply { host = s; doc = s.doc; s.view = this } }, Modifier.fillMaxSize(),
            onRelease = { it.doc = null; it.host = null; if (s.view === it) s.view = null },
        ) { v ->
            v.backdrop = cs.surfaceContainerHighest.toArgb()
            // Änderungen, die der Zeichenfläche selbst nicht auffallen
            s.symmetry; s.floating; s.ruler; s.prefs.color; s.toolSize
            if (v.doc !== s.doc) v.doc = s.doc
            v.invalidate()
        }

        Rail(s, Modifier.align(Alignment.CenterStart).alpha(animateFloatAsState(if (s.underRail) .18f else 1f, label = "rail").value))

        Row(Modifier.align(Alignment.TopEnd).padding(24.dp).alpha(animateFloatAsState(if (s.underTop) .18f else 1f, label = "top").value), Arrangement.spacedBy(12.dp)) {
            AnimatedVisibility(s.zoom, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                RoundButton(Icons.fit, "Ganzes Bild zeigen", { s.view?.resetZoom() }, size = 64.dp, color = cs.surfaceContainer)
            }
            Row(Modifier.height(64.dp).background(cs.surfaceContainer, CircleShape).padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                RoundButton(Icons.undo, "Rückgängig", { s.undo() }, enabled = s.doc.canUndo || s.floating != null)
                RoundButton(Icons.redo, "Wiederholen", { s.doc.redo() }, enabled = s.doc.canRedo && s.floating == null)
                RoundButton(Icons.layers, "Ebenen", { s.settle(); s.overlay = Overlay.LAYERS })
            }
        }

        StatusChip(s, Modifier.align(Alignment.TopCenter).padding(top = 24.dp))
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).alpha(animateFloatAsState(if (s.underBar) .18f else 1f, label = "bar").value), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            s.flip?.let { FlipBar(s, it) }
            BottomBar(s, Modifier)
        }
        if (s.lesson != null) LessonCard(s, s.lesson, Modifier.align(Alignment.TopStart).padding(start = 128.dp, top = 24.dp).alpha(animateFloatAsState(if (s.underCard) .18f else 1f, label = "card").value))
        NoteBar(s.note, if (s.flip == null) 124.dp else 200.dp)

        Overlays(s) { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    }
}

/** Leistenform, rechts offen: der gewählte Stift darf über den Rand ragen, links bleibt alles in der Rundung. */
private val railClip = GenericShape { size, _ ->
    val r = size.width * 40f / 108f
    val left = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, size.width * 80f / 108f, size.height), CornerRadius(r))) }
    val right = Path().apply { addRect(Rect(r, 0f, size.width, size.height)) }
    addPath(Path().apply { op(left, right, PathOperation.Union) })
}

@Composable
private fun Rail(s: DrawState, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val color = Color(s.prefs.color)
    var bubble by remember { mutableStateOf<Pair<Tool, Float>?>(null) }
    LaunchedEffect(bubble) { if (bubble != null) { delay(1200); bubble = null } }

    BoxWithConstraints(modifier.padding(start = 24.dp, top = 24.dp, bottom = 24.dp).fillMaxHeight().width(260.dp)) {
        // Auf niedrigen Bildschirmen wird die Leiste scrollbar
        val slots = maxOf(maxHeight - 24.dp, 540.dp)
        Box(Modifier.fillMaxHeight().width(80.dp).background(cs.surfaceContainer, RoundedCornerShape(40.dp)).clickable(MutableInteractionSource(), null) {})
        Column(Modifier.fillMaxHeight().width(108.dp).clip(railClip).verticalScroll(rememberScrollState()).padding(vertical = 12.dp).height(slots), Arrangement.SpaceBetween) {
            RoundButton(Icons.back, "Zurück zum Menü", { s.app.home() }, Modifier.padding(start = 16.dp))
            s.prefs.rail.forEachIndexed { i, t -> PenSlot(t, color, s.tool == t, "Alle Stifte", { s.slot = i; s.overlay = Overlay.PENS }) { y -> s.choose(t); bubble = t to y } }
            Box(Modifier.padding(start = 20.dp).size(40.dp, 2.dp).background(cs.outlineVariant, CircleShape))
            PenSlot(Tool.BUCKET, color, s.tool == Tool.BUCKET, "Alle Füllstile", { s.choose(Tool.BUCKET); s.overlay = Overlay.PATTERNS }) { y -> s.choose(Tool.BUCKET); bubble = Tool.BUCKET to y }
            PenSlot(Tool.ERASER, color, s.tool == Tool.ERASER, null, null) { y -> s.choose(Tool.ERASER); bubble = Tool.ERASER to y }
            Box(Modifier.padding(start = 20.dp).size(40.dp, 2.dp).background(cs.outlineVariant, CircleShape))
            RoundButton(Icons.apps, "Funktionen", { s.settle(); s.overlay = Overlay.MORE }, Modifier.padding(start = 14.dp), size = 52.dp, color = cs.primaryContainer, tint = cs.onPrimaryContainer)
        }
        val shown = remember { mutableStateOf<Pair<Tool, Float>?>(null) }
        if (bubble != null) shown.value = bubble
        val dy = with(LocalDensity.current) { (shown.value?.second ?: 0f).toDp() }
        AnimatedVisibility(bubble != null, Modifier.offset(116.dp, dy + 10.dp), enter = fadeIn(), exit = fadeOut()) {
            // Kein Surface: das würde Striche schlucken, die genau hier beginnen
            Text(shown.value?.first?.label.orEmpty(), Modifier.background(cs.inverseSurface, CircleShape).padding(horizontal = 18.dp, vertical = 9.dp), color = cs.inverseOnSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PenSlot(t: Tool, color: Color, on: Boolean, holdLabel: String?, onHold: (() -> Unit)?, onClick: (Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var y by remember { mutableStateOf(0f) }
    val tip by animateDpAsState(if (on) 90.dp else 68.dp, label = "tip")
    val back by animateFloatAsState(if (on) 1f else 0f, label = "back")
    Box(
        Modifier.width(108.dp).height(58.dp).onGloballyPositioned { y = it.positionInParent().y }
            .combinedClickable(remember { MutableInteractionSource() }, null, onLongClickLabel = holdLabel, onLongClick = onHold) { onClick(y) }
            .semantics { contentDescription = t.label; selected = on },
    ) {
        Box(Modifier.offset(12.dp).size(56.dp, 60.dp).alpha(back).background(cs.primary, RoundedCornerShape(20.dp)))
        if (t == Tool.BUCKET) PenArt(t, color, Modifier.offset(if (on) 21.dp else 19.dp, if (on) 3.dp else 0.dp).size(if (on) 38.dp else 42.dp, 60.dp))
        else PenArt(t, color, Modifier.offset(y = 9.dp).size(tip, 42.dp), lying = true)
    }
}

@Composable
private fun BottomBar(s: DrawState, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val t = s.tool
    val drag = remember { MutableInteractionSource() }
    val dragging by drag.collectIsDraggedAsState()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(dragging && s.floating == null, enter = fadeIn(), exit = fadeOut()) { SizePreview(s) }
        Row(Modifier.height(80.dp).background(cs.surfaceContainer, CircleShape).clickable(MutableInteractionSource(), null) {}.padding(horizontal = 20.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
            Row(Modifier.alpha(if (t.max > 0) 1f else .32f), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(cs.onSurface, CircleShape))
                Slider(
                    s.prefs.size(t), { s.resize(it) }, Modifier.width(176.dp).semantics { contentDescription = "Größe" }, enabled = t.max > 0, interactionSource = drag,
                    colors = SliderDefaults.colors(thumbColor = cs.primary, activeTrackColor = cs.primary, inactiveTrackColor = cs.surfaceVariant, disabledThumbColor = cs.outline, disabledActiveTrackColor = cs.outline, disabledInactiveTrackColor = cs.outlineVariant),
                )
                Box(Modifier.size(24.dp).background(cs.onSurface, CircleShape))
            }
            Box(Modifier.size(2.dp, 40.dp).background(cs.outlineVariant))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // Auf dunklem Papier wäre Schwarz unsichtbar
                val shown = if (s.doc.paper.dark) listOf("Weiß" to WHITE) + quick.drop(1) else quick
                for ((label, c) in shown) Swatch(Color(c), label, s.prefs.color == c) { s.prefs.color = c }
                val own = shown.none { it.second == s.prefs.color }
                Box(
                    Modifier.size(52.dp).then(if (own) Modifier.border(3.dp, cs.onSurface, CircleShape).padding(5.dp) else Modifier).clip(CircleShape)
                        .background(Brush.sweepGradient(listOf(Color(0xFFFFC53D), Color(0xFF3FAE78), Color(0xFF35B6E0), Color(0xFF3E8BE6), Color(0xFFB45AF0), Color(0xFFE5484D), Color(0xFFFFC53D))))
                        .clickable { s.overlay = Overlay.COLORS }.semantics { contentDescription = "Farbrad" },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(24.dp).background(if (own) Color(s.prefs.color) else cs.surfaceContainer, CircleShape)) }
            }
        }
    }
}

@Composable
fun Swatch(c: Color, label: String, on: Boolean, size: Dp = 44.dp, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(size + 8.dp).semantics { contentDescription = label; selected = on }.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (on) Box(Modifier.size(size + 8.dp).border(3.dp, cs.onSurface, RoundedCornerShape(18.dp)).padding(6.dp).background(c, RoundedCornerShape(12.dp)))
        else Box(Modifier.size(size).background(c, CircleShape).border(1.dp, cs.onSurface.copy(alpha = if (LocalDark.current) .38f else .16f), CircleShape))
    }
}

@Composable
private fun SizePreview(s: DrawState) {
    val cs = MaterialTheme.colorScheme
    val d = with(LocalDensity.current) { (s.toolSize * (s.view?.scale ?: 1f)).toDp() }
    Box(Modifier.padding(bottom = 16.dp).size(maxOf(d + 40.dp, 96.dp)).background(cs.surfaceContainer, RoundedCornerShape(32.dp)), contentAlignment = Alignment.Center) {
        if (s.tool == Tool.STICKER) StickerArt(Art.sticker(s.sticker), Modifier.size(d))
        else Box(Modifier.size(d).background(if (s.tool == Tool.ERASER) cs.outline else Color(s.prefs.color), CircleShape))
    }
}

@Composable
private fun StatusChip(s: DrawState, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val f = s.floating
    val text = when {
        f != null -> "Schieben, an den Ecken drehen"
        s.special == Tool.STICKER -> "Tippe ins Bild: ${Art.sticker(s.sticker).name}"
        s.special == Tool.PIPETTE -> "Tippe auf eine Farbe im Bild"
        s.special == Tool.SELECT -> "Umkreise etwas im Bild"
        s.ruler != null -> "Male an der Kante entlang"
        s.symmetry != Symmetry.OFF -> "Spiegeln: ${s.symmetry.label}"
        else -> null
    }
    var last by remember { mutableStateOf("") }
    if (text != null) last = text
    AnimatedVisibility(text != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        Row(Modifier.height(64.dp).background(cs.primaryContainer, CircleShape).padding(start = 26.dp, end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(last, color = cs.onPrimaryContainer, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            if (f != null) {
                RoundButton(Icons.copy, "Kopieren", { s.copyFloating() }, tint = cs.onPrimaryContainer)
                RoundButton(Icons.trash, "Wegwerfen", { s.deleteFloating() }, tint = cs.onPrimaryContainer)
                RoundButton(Icons.check, "Einsetzen", { s.settle() }, color = cs.primary, tint = cs.onPrimary)
            } else {
                if (s.special == Tool.STICKER) RoundButton(Icons.sticker, "Anderer Sticker", { s.overlay = Overlay.STICKERS }, tint = cs.onPrimaryContainer)
                RoundButton(Icons.close, "Beenden", { if (s.special != null) s.special = null else if (s.ruler != null) s.toggleRuler() else s.symmetry = Symmetry.OFF }, tint = cs.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun BoxScope.Overlays(s: DrawState, pickPhoto: () -> Unit) {
    val close = { s.overlay = Overlay.NONE }
    LaunchedEffect(s.overlay) { if (s.overlay != Overlay.NONE) PenGate.opened() }
    PensPopup(s, s.overlay == Overlay.PENS, close)
    LayersPopup(s, s.overlay == Overlay.LAYERS, close)
    MoreSheet(s, s.overlay == Overlay.MORE, close, pickPhoto)
    ToolDialogs(s, close, pickPhoto)
    ColorPanel(s.prefs, s.overlay == Overlay.COLORS, close)
    if (s.overlay == Overlay.FILM) Film(s, close)
    if (s.overlay == Overlay.FLIP && s.flip != null) FlipPlayer(s, s.flip, close)
}
