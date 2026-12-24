package de.malkiste.app.ui

import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.malkiste.app.data.Prefs
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val boxes = listOf(
    "Dschungel" to listOf(0xFF1F6B45, 0xFF4BB58B, 0xFFA6D96A, 0xFFFFD24A, 0xFFD9822B, 0xFF8A5A3B, 0xFF4A2F1D),
    "Meer" to listOf(0xFF17355F, 0xFF2B62B8, 0xFF35A7D9, 0xFF8ED6EA, 0xFFD8F3F4, 0xFFF6DD9A, 0xFFFF8A3D),
    "Bonbon" to listOf(0xFFE4527A, 0xFFF59DB0, 0xFFFFD6E0, 0xFFC9A7F5, 0xFF7A5AF0, 0xFF8EE3D0, 0xFFFFE58A),
    "Haut und Haare" to listOf(0xFFFFE0C7, 0xFFF1BE94, 0xFFC98B5E, 0xFF8C5733, 0xFF4F2F1C, 0xFFE8B94A, 0xFF1E1A1A),
    "Grau" to listOf(0xFFFFFFFF, 0xFFE1E6E6, 0xFFB9C3C3, 0xFF8C9797, 0xFF5F6A6A, 0xFF3A4343, 0xFF161D1D),
).map { (n, l) -> n to l.map { it.toInt() } }

private const val MAX_FAVORITES = 16

@Composable
fun BoxScope.ColorPanel(prefs: Prefs, visible: Boolean, onClose: () -> Unit) {
    LaunchedEffect(visible) { if (visible) PenGate.opened() }
    BackHandler(visible, onClose)
    AnimatedVisibility(visible, Modifier.matchParentSize(), fadeIn(), fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .42f)).clickable(MutableInteractionSource(), null, onClick = onClose))
    }
    AnimatedVisibility(visible, Modifier.align(Alignment.Center), fadeIn() + scaleIn(initialScale = .94f), fadeOut() + scaleOut(targetScale = .96f)) { Panel(prefs, onClose) }
}

@Composable
private fun Panel(prefs: Prefs, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val start = remember { FloatArray(3).also { colorToHSV(prefs.color, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    fun push() { prefs.color = HSVToColor(floatArrayOf(hue, sat, value)) }
    fun take(c: Int) { val f = FloatArray(3); colorToHSV(c, f); hue = f[0]; sat = f[1]; value = f[2]; prefs.color = c }
    val color = Color(prefs.color)

    Surface(Modifier.padding(24.dp).sizeIn(maxWidth = 1180.dp, maxHeight = 720.dp).fillMaxSize().clickable(MutableInteractionSource(), null) {}, RoundedCornerShape(40.dp), cs.surfaceContainerLow) {
        Row(Modifier.padding(24.dp), Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(.46f).fillMaxHeight().background(cs.surfaceContainerLowest, RoundedCornerShape(28.dp)).padding(28.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                Text("Farbe aussuchen", Modifier.fillMaxWidth(), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                BoxWithConstraints(Modifier.weight(1f).padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                    Wheel(hue, sat, value, color, Modifier.size(min(maxWidth.value, maxHeight.value).dp)) { h, s ->
                        hue = h; sat = s
                        if (value < .35f) value = 1f // aus Schwarz heraus wäre sonst jede Farbe fast schwarz
                        push()
                    }
                }
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    Text("Hell oder dunkel", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    BrightnessBar(value, Color(HSVToColor(floatArrayOf(hue, sat, 1f)))) { value = it; push() }
                }
            }
            Column(Modifier.weight(.54f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.spacedBy(18.dp)) {
                Row(Modifier.fillMaxWidth().background(cs.surfaceContainerLowest, RoundedCornerShape(28.dp)).padding(20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(104.dp, 80.dp).background(color, RoundedCornerShape(24.dp)).border(1.dp, cs.onSurface.copy(alpha = .16f), RoundedCornerShape(24.dp)))
                    val fav = prefs.color in prefs.favorites
                    val full = prefs.favorites.size >= MAX_FAVORITES
                    BigButton(if (fav) "Entfernen" else if (full) "Alles voll" else "Merken", { prefs.favorites = if (fav) prefs.favorites - prefs.color else prefs.favorites + prefs.color }, icon = Icons.heart, tonal = true, enabled = fav || !full)
                    Box(Modifier.weight(1f))
                    BigButton("Fertig", onClose, icon = Icons.check)
                }
                Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLowest, RoundedCornerShape(28.dp)).padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(10.dp)) {
                    Text("Lieblingsfarben", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    for (r in 0 until 2) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        for (i in 0 until 8) {
                            val c = prefs.favorites.getOrNull(r * 8 + i)
                            if (c != null) Swatch(Color(c), "Lieblingsfarbe ${r * 8 + i + 1}", c == prefs.color, 44.dp) { take(c) }
                            else Box(Modifier.size(52.dp).padding(4.dp).drawBehind { drawCircle(cs.outlineVariant, style = Stroke(2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) })
                        }
                    }
                }
                if (prefs.recent.isNotEmpty()) Row(Modifier.fillMaxWidth().background(cs.surfaceContainerLowest, RoundedCornerShape(28.dp)).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Zuletzt", Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    for ((i, c) in prefs.recent.withIndex()) Swatch(Color(c), "Zuletzt ${i + 1}", c == prefs.color, 38.dp) { take(c) }
                }
                Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLowest, RoundedCornerShape(28.dp)).padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(4.dp)) {
                    Text("Fertige Farbkästen", Modifier.padding(bottom = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    for ((name, l) in boxes) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        for ((i, c) in l.withIndex()) Swatch(Color(c), "$name ${i + 1}", c == prefs.color, 36.dp) { take(c) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Wheel(hue: Float, sat: Float, value: Float, color: Color, modifier: Modifier, onPick: (Float, Float) -> Unit) {
    val pick by rememberUpdatedState(onPick)
    Canvas(modifier.aspectRatio(1f).semantics { contentDescription = "Farbrad" }.pointerInput(Unit) {
        fun at(p: Offset) {
            val x = p.x / size.width * 2 - 1; val y = p.y / size.height * 2 - 1
            pick(((atan2(x, -y) * 180 / PI + 360) % 360).toFloat(), min(1f, hypot(x, y) / WHEEL))
        }
        awaitEachGesture {
            val d = awaitFirstDown(); d.consume(); at(d.position)
            while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break; c.consume(); at(c.position) }
        }
    }) {
        val r = size.minDimension / 2 * WHEEL
        rotate(-90f) { drawCircle(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)), r) }
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = r), r)
        drawCircle(Color.Black.copy(alpha = min(1 - value, .5f)), r) // das Rad bleibt auch bei Schwarz lesbar
        val a = hue * PI / 180
        val p = center + Offset((sin(a) * sat * r).toFloat(), (-cos(a) * sat * r).toFloat())
        drawCircle(Color.Black.copy(alpha = .3f), 28.dp.toPx(), p)
        drawCircle(Color.White, 26.dp.toPx(), p)
        drawCircle(color, 20.dp.toPx(), p)
    }
}

/** Das Rad ist etwas kleiner als seine Fläche, damit der Griff am Rand nicht abgeschnitten wird. */
private const val WHEEL = .92f

@Composable
private fun BrightnessBar(value: Float, full: Color, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Canvas(Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = "Helligkeit" }.pointerInput(Unit) {
        val pad = 24.dp.toPx()
        fun at(x: Float) = change(((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f))
        awaitEachGesture {
            val d = awaitFirstDown(); d.consume(); at(d.position.x)
            while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break; c.consume(); at(c.position.x) }
        }
    }) {
        val h = 28.dp.toPx(); val pad = 24.dp.toPx()
        drawRoundRect(Brush.horizontalGradient(listOf(Color.Black, full), pad, size.width - pad), Offset(0f, (size.height - h) / 2), size.copy(height = h), CornerRadius(h / 2))
        val x = pad + value * (size.width - 2 * pad)
        drawCircle(Color.Black.copy(alpha = .3f), 24.dp.toPx(), Offset(x, center.y))
        drawCircle(Color.White, 22.dp.toPx(), Offset(x, center.y))
        drawCircle(Color(android.graphics.Color.rgb((full.red * value * 255).toInt(), (full.green * value * 255).toInt(), (full.blue * value * 255).toInt())), 16.dp.toPx(), Offset(x, center.y))
    }
}
