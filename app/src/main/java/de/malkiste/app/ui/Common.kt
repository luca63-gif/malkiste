package de.malkiste.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp, enabled: Boolean = true, color: Color = Color.Transparent, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Box(
        modifier.size(size).clip(CircleShape).background(color).clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(28.dp).alpha(if (enabled) 1f else .32f), tint) }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, tonal: Boolean = false, danger: Boolean = false, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val bg = when { danger -> cs.error; tonal -> cs.primaryContainer; else -> cs.primary }
    val fg = when { danger -> cs.onError; tonal -> cs.onPrimaryContainer; else -> cs.onPrimary }
    Button(onClick, modifier.height(56.dp), enabled, CircleShape, ButtonDefaults.buttonColors(bg, fg), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp)) {
        if (icon != null) { Icon(icon, null, Modifier.size(26.dp)); Spacer(Modifier.width(12.dp)) }
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Abgedunkelter Hintergrund. Er fängt Tipper nur ab: Geschlossen wird mit dem X, sonst klappt ein aufgelegter Handballen alles zu. */
@Composable
private fun BoxScope.Scrim(visible: Boolean, onClose: () -> Unit) {
    LaunchedEffect(visible) { if (visible) PenGate.opened() }
    BackHandler(visible, onClose)
    AnimatedVisibility(visible, Modifier.matchParentSize(), fadeIn(tween(160)), fadeOut(tween(140))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .42f)).clickable(remember { MutableInteractionSource() }, null) {})
    }
}

@Composable
fun BoxScope.BottomSheet(visible: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scrim(visible, onClose)
    AnimatedVisibility(visible, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(240)) { it }, slideOutVertically(tween(180)) { it }) {
        Surface(Modifier.fillMaxWidth().clickable(MutableInteractionSource(), null) {}, RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(start = 40.dp, end = 40.dp, top = 16.dp, bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp, 6.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    RoundButton(Icons.close, "Schließen", onClose)
                }
                content()
            }
        }
    }
}

@Composable
fun BoxScope.Dialog(visible: Boolean, title: String?, onClose: () -> Unit, width: Dp = 520.dp, content: @Composable ColumnScope.() -> Unit) {
    Scrim(visible, onClose)
    // Auch wenn im offenen Fenster die nächste Frage erscheint
    LaunchedEffect(title) { if (visible) PenGate.opened() }
    AnimatedVisibility(visible, Modifier.align(Alignment.Center).imePadding(), fadeIn(tween(160)) + scaleIn(tween(200), .92f), fadeOut(tween(120)) + scaleOut(tween(140), .95f)) {
        Surface(Modifier.padding(24.dp).widthIn(max = width).fillMaxWidth().clickable(MutableInteractionSource(), null) {}, RoundedCornerShape(36.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(28.dp), Arrangement.spacedBy(20.dp)) {
                if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                    RoundButton(Icons.close, "Schließen", onClose)
                }
                content()
            }
        }
    }
}

/** Zeile zum Antippen in Dialogen. */
@Composable
fun ActionRow(icon: ImageVector, text: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) { Icon(icon, null, tint = tint); Text(text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = tint) }
}

/** Kurze Meldung am unteren Rand. */
class Note(val text: String, val action: String? = null, val onAction: () -> Unit = {})

@Composable
fun BoxScope.NoteBar(note: Note?, bottom: Dp) {
    androidx.compose.animation.AnimatedContent(note, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom), transitionSpec = {
        androidx.compose.animation.ContentTransform(fadeIn() + slideInVertically { it / 2 }, fadeOut())
    }, contentAlignment = Alignment.Center, label = "note") { n ->
        if (n != null) {
            Row(Modifier.background(MaterialTheme.colorScheme.inverseSurface, CircleShape).padding(start = 24.dp, end = if (n.action == null) 24.dp else 8.dp).height(56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(n.text, color = MaterialTheme.colorScheme.inverseOnSurface, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                if (n.action != null) Box(Modifier.clip(CircleShape).clickable(onClick = n.onAction).padding(horizontal = 16.dp, vertical = 10.dp)) { Text(n.action, color = MaterialTheme.colorScheme.inversePrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Eine Reihe von Pillen, von denen genau eine gewählt ist. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun <T> PillRow(list: List<T>, now: T, label: (T) -> String, modifier: Modifier = Modifier, icon: (T) -> ImageVector? = { null }, onHold: ((T) -> Unit)? = null, last: (@Composable () -> Unit)? = null, onPick: (T) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        for (t in list) {
            val on = t == now; val fg = if (on) cs.onPrimary else cs.onSurface
            Row(
                Modifier.height(48.dp).clip(CircleShape).background(if (on) cs.primary else cs.surfaceContainerHigh).combinedClickable(onLongClick = onHold?.let { { it(t) } }) { onPick(t) }.padding(horizontal = 20.dp).semantics { selected = on },
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                icon(t)?.let { Icon(it, null, Modifier.size(22.dp), fg) }
                Text(label(t), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
            }
        }
        last?.invoke()
    }
}

/** Eingabe eines Namens mit Knopf. Der alte Name ist markiert: einfach lostippen ersetzt ihn. */
@Composable
fun ColumnScope.NameField(start: String, button: String, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { focus.requestFocus() } }
    val go = { if (name.text.isNotBlank()) onDone(name.text.trim()) }
    OutlinedTextField(
        name, { if (it.text.length <= 40) name = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, shape = RoundedCornerShape(20.dp),
        textStyle = TextStyle(fontSize = 22.sp, fontFamily = Figtree), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }),
    )
    BigButton(button, go, Modifier.align(Alignment.End), Icons.check, enabled = name.text.isNotBlank())
}
