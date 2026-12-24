package de.malkiste.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.malkiste.app.engine.Sticker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val TEAL = 0xFF00858A.toInt()

/** Legt die blasse Hilfe unter das Bild: den nächsten Lernschritt oder das vorige Blatt. */
@Composable
fun Ghost(s: DrawState) {
    val f = s.lesson; val k = s.flip
    if (f != null) LaunchedEffect(s.step, s.guide) {
        s.doc.changeGhost(if (!s.guide || s.step >= f.steps.size) null else withContext(Dispatchers.Default) {
            f.lineSheet(s.doc.w, s.doc.h, s.doc.w * .55f, s.doc.h * .45f, s.doc.h * .78f, f.steps[s.step], if (s.step == 0) 0 else f.steps[s.step - 1], TEAL, 0xFFB4C2C2.toInt(), .5f)
        })
    }
    if (k != null) LaunchedEffect(s.doc, k.index, k.onion, k.ids.size) { s.doc.changeGhost(if (k.onion && k.index > 0) s.app.store.sheet(s.id, k.ids[k.index - 1]) else null) }
}

/** Karte mit der Vorlage: Neues ist farbig, Bekanntes grau. */
@Composable
fun LessonCard(s: DrawState, f: Sticker, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val done = s.step >= f.steps.size
    Column(modifier.width(248.dp).background(cs.surfaceContainer, RoundedCornerShape(32.dp)).clickable(remember { MutableInteractionSource() }, null) {}.padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(224.dp, 190.dp).background(Color.White, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(176.dp)) {
                drawIntoCanvas {
                    val q = size.width / 2
                    if (done) f.draw(it.nativeCanvas, q, q, size.width)
                    else f.drawLines(it.nativeCanvas, q, q, size.width, f.steps[s.step], if (s.step == 0) 0 else f.steps[s.step - 1], TEAL, 0xFFA3ADAD.toInt())
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundButton(Icons.back, "Voriger Schritt", { s.goStep(s.step - 1) }, enabled = s.step > 0)
            Text(if (done) "Fertig! Male es an" else "Schritt ${s.step + 1} von ${f.steps.size}", Modifier.weight(1f), fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            RoundButton(Icons.next, "Nächster Schritt", { s.goStep(s.step + 1) }, enabled = !done, color = if (done) Color.Transparent else cs.primary, tint = if (done) cs.onSurface else cs.onPrimary)
        }
        if (!done) Row(Modifier.clip(CircleShape).clickable { s.guide = !s.guide }.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            androidx.compose.material3.Icon(if (s.guide) Icons.eye else Icons.eyeOff, null, Modifier.size(22.dp))
            Text(if (s.guide) "Hilfslinien an" else "Hilfslinien aus", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        BigButton("Andere Figur", { s.save(); s.app.shelf(ShelfKind.LEARN) }, Modifier.fillMaxWidth(), tonal = true)
    }
}

/** Blätter umschlagen, hinzufügen und abspielen. */
@Composable
fun FlipBar(s: DrawState, f: Flip) {
    val cs = MaterialTheme.colorScheme
    val free = !f.loading
    Row(Modifier.height(64.dp).background(cs.surfaceContainer, CircleShape).clickable(remember { MutableInteractionSource() }, null) {}.padding(horizontal = 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        RoundButton(Icons.back, "Voriges Blatt", { s.turnTo(f.index - 1) }, enabled = free && f.index > 0)
        Text("Blatt ${f.index + 1} von ${f.ids.size}", Modifier.width(140.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        RoundButton(Icons.next, "Nächstes Blatt", { s.turnTo(f.index + 1) }, enabled = free && f.index < f.ids.lastIndex)
        Box(Modifier.padding(horizontal = 8.dp).size(2.dp, 32.dp).background(cs.outlineVariant))
        RoundButton(Icons.plus, "Neues Blatt", { s.addPage(false) }, enabled = free)
        RoundButton(Icons.copy, "Blatt kopieren", { s.addPage(true) }, enabled = free)
        RoundButton(Icons.trash, "Blatt löschen", { s.overlay = Overlay.PAGE_DELETE }, enabled = free && f.ids.size > 1)
        RoundButton(if (f.onion) Icons.eye else Icons.eyeOff, if (f.onion) "Voriges Blatt ausblenden" else "Voriges Blatt durchscheinen lassen", { f.onion = !f.onion })
        Box(Modifier.width(4.dp))
        RoundButton(Icons.play, "Abspielen", { s.playFlip() }, enabled = free && f.ids.size > 1, color = cs.primary, tint = cs.onPrimary)
    }
}

/** Spielt alle Blätter in einer Schleife ab. */
@Composable
fun BoxScope.FlipPlayer(s: DrawState, f: Flip, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var sheets by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { sheets = f.ids.toList().mapNotNull { s.app.store.sheet(s.id, it) } }
    LaunchedEffect(sheets, f.speed) { while (sheets.isNotEmpty()) { delay(1000L / f.speed); at = (at + 1) % sheets.size } }
    BackHandler { onClose() }
    Box(Modifier.matchParentSize().background(cs.surfaceContainerHighest).clickable(remember { MutableInteractionSource() }, null) {}) {
        val b = sheets.getOrNull(at)
        if (b == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
        else Image(remember(b) { b.asImageBitmap() }, "Daumenkino", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Row(Modifier.align(Alignment.BottomCenter).padding(24.dp).height(80.dp).background(cs.surfaceContainer, CircleShape).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            PillRow(listOf(3, 6, 12), listOf(3, 6, 12).minBy { kotlin.math.abs(it - f.speed) }, { when (it) { 3 -> "Langsam"; 6 -> "Mittel"; else -> "Schnell" } }) { s.setSpeed(it) }
            BigButton("Fertig", onClose, icon = Icons.check)
        }
    }
}
