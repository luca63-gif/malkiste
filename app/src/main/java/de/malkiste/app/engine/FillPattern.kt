package de.malkiste.app.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Stile für den Farbeimer. Reihenfolge nicht ändern: sie wird gespeichert. Neue Stile hinten anfügen. */
enum class FillPattern(val label: String) {
    SOLID("Einfarbig"), DOTS("Punkte"), STRIPES("Streifen"), CHECKS("Karos"), HEARTS("Herzen"), WAVES("Wellen"),
    STARS("Sterne"), RAINBOW("Regenbogen"), RAINBOW_ROUND("Runder Bogen"), FADE("Verlauf"), FADE_SIDE("Verlauf quer"), GLOW("Leuchten"),
    BRICKS("Ziegel"), SCALES("Schuppen"), CONFETTI("Konfetti"), GLITTER("Glitzer"), ZIGZAG("Zickzack"), DIAMONDS("Rauten"),
    HONEY("Waben"), TRIANGLES("Dreiecke"), FLOWERS("Blumen"), LINES("Linien"), BARS("Balken"), PLAID("Schottenkaro"),
    GRID("Gitter"), CAMO("Tarnfarbe"), CLOUDS("Wolken"), WOOD("Holz"), GRASS("Gras"), LEOPARD("Leopard"),
    ZEBRA("Zebra"), RINGS("Ringe"), RAYS("Strahlen"), SPRINKLES("Streusel"), SNOW("Schnee"), CROSSES("Kreuzchen"),
    SPIRAL("Spirale"), GALAXY("Weltall"), PUZZLE("Puzzle"), WATER("Wasser");

    /** Farbe an der Stelle (x, y). [l], [t], [r], [b] sind die Grenzen der gefüllten Fläche. */
    fun color(x: Int, y: Int, c: Int, light: Int, l: Int, t: Int, r: Int, b: Int): Int =
        // Weiße Flocken auf Weiß sieht niemand: dort ist der dunklere Ton der Grund
        if (this >= STARS && this != FADE && this != FADE_SIDE && this != GLOW && minOf(c shr 16 and 255, c shr 8 and 255, c and 255) > 205) tint(x, y, light, c, l, t, r, b) else tint(x, y, c, light, l, t, r, b)

    private fun tint(x: Int, y: Int, c: Int, light: Int, l: Int, t: Int, r: Int, b: Int): Int = when (this) {
        SOLID -> c
        RAINBOW -> hue(((y - t) * 330f / max(1, b - t)))
        RAINBOW_ROUND -> hue(hypot(x - (l + r) / 2f, y - b.toFloat()) * 330f / max(1f, hypot((r - l) / 2f, (b - t).toFloat())))
        FADE -> mix(c, light, (y - t) / max(1f, (b - t).toFloat()))
        FADE_SIDE -> mix(c, light, (x - l) / max(1f, (r - l).toFloat()))
        GLOW -> mix(light, c, min(1f, hypot(x - (l + r) / 2f, y - (t + b) / 2f) * 2 / max(1f, hypot((r - l).toFloat(), (b - t).toFloat()) * .8f)))
        CONFETTI -> speck(x, y, 30, .85f) { h, dx, dy -> if (dx * dx + dy * dy < 64) hue((h % 330).toFloat()) else 0 } ?: light
        SPRINKLES -> speck(x, y, 34, .95f) { h, dx, dy ->
            val a = (h % 180) * RAD; val u = dx * cos(a) + dy * sin(a); val v = -dx * sin(a) + dy * cos(a)
            if (abs(u) < 10 && abs(v) < 3.4f) hue((h / 7 % 330).toFloat()) else 0
        } ?: light
        GLITTER -> {
            val h = hash(x / 3, y / 3)
            when { h % 23 == 0 -> mix(c, WHITE, .85f); h % 7 == 0 -> mix(c, WHITE, .4f); h % 5 == 0 -> mix(c, BLACK, .22f); else -> c }
        }
        SNOW -> speck(x, y, 36, .8f) { h, dx, dy -> val q = 3f + h % 5; if (dx * dx + dy * dy < q * q) WHITE else 0 } ?: c
        GALAXY -> speck(x, y, 26, .5f) { h, dx, dy -> val q = 1.2f + h % 3; if (dx * dx + dy * dy < q * q) mix(WHITE, 0xFFFFE58A.toInt(), (h % 5) / 5f) else 0 }
            ?: mix(mix(c, BLACK, .72f), c, (noise(x / 90f, y / 90f) - .35f).coerceIn(0f, .6f))
        CLOUDS -> mix(c, WHITE, ((noise(x / 70f, y / 44f) * .7f + noise(x / 26f, y / 18f) * .3f - .38f) * 3f).coerceIn(0f, .85f))
        WOOD -> mix(light, c, (.5f + .5f * sin((y + 22 * noise(x / 120f, y / 34f)) * .42f)).let { it * it })
        GRASS -> { // schräge Halme
            val k = Math.floorMod(x + (6 * sin(y * .11f)).toInt() + hash(x / 14, 3) % 9, 14); val q = Math.floorMod(y + hash(x / 14, 5) % 40, 40) / 40f
            if (k < 7 * q + 1) mix(c, BLACK, .2f) else if (k > 10) mix(c, light, .5f) else c
        }
        CAMO -> { val n = noise(x / 46f, y / 38f); val m = noise(x / 40f + 50, y / 46f); if (n > .6f) mix(c, BLACK, .35f) else if (m > .58f) light else if (n < .33f) mix(c, WHITE, .3f) else c }
        LEOPARD -> speck(x, y, 40, .95f) { h, dx, dy ->
            val q = hypot(dx, dy * 1.2f) + 2.5f * sin(atan2(dy, dx) * 3 + h % 7)
            if (q < 6) mix(c, BLACK, .25f) else if (q < 11 && atan2(dy, dx) * 10 % 7 > -5) mix(c, BLACK, .7f) else 0
        } ?: mix(c, light, .35f)
        PLAID -> { val u = Math.floorMod(x, 72); val v = Math.floorMod(y, 72); val n = (if (u < 30) 1 else 0) + (if (v < 30) 1 else 0); if (u in 48..52 || v in 48..52) mix(c, WHITE, .85f) else mix(light, c, n / 2f) }
        WATER -> { val n = sin(x * .045f + 3 * noise(x / 60f, y / 40f)) + sin(y * .11f + 4 * noise(x / 80f + 9, y / 50f)); mix(c, WHITE, if (abs(n) < .14f) .75f else if (n > 0) .16f else 0f) }
        else -> if (strong(x, y, l, t, r, b)) c else light
    }

    /** Muster aus zwei Tönen: true = kräftig, false = hell. */
    private fun strong(x: Int, y: Int, l: Int, t: Int, r: Int, b: Int): Boolean = when (this) {
        DOTS -> { val row = Math.floorDiv(y, 44); val dx = Math.floorMod(x + (row and 1) * 22, 44) - 22; val dy = Math.floorMod(y, 44) - 22; dx * dx + dy * dy < 13 * 13 }
        STRIPES -> Math.floorMod(x + y, 52) < 26
        CHECKS -> (Math.floorDiv(x, 32) + Math.floorDiv(y, 32)) and 1 == 0
        HEARTS -> {
            val row = Math.floorDiv(y, 56)
            val u = (Math.floorMod(x + (row and 1) * 28, 56) - 28) / 15f; val v = -(Math.floorMod(y, 56) - 30) / 15f
            val q = u * u + v * v - 1
            q * q * q - u * u * v * v * v < 0
        }
        WAVES -> Math.floorMod((y + 9 * sin(x / 13f)).toInt(), 44) < 22
        STARS -> cell(x, y, 60) { dx, dy -> val a = atan2(dx, -dy); val k = 2 * PI.toFloat() / 5; val f = abs(((a % k) + k) % k - k / 2) / (k / 2); hypot(dx, dy) < 9 + 13 * f * f }
        FLOWERS -> cell(x, y, 62) { dx, dy -> val q = hypot(dx, dy); q > 5 && q < 13 + 8 * cos(atan2(dy, dx) * 5) }
        BRICKS -> { val row = Math.floorDiv(y, 30); Math.floorMod(y, 30) > 3 && Math.floorMod(x + (row and 1) * 32, 64) > 3 }
        SCALES -> {
            val row = Math.floorDiv(y, 22); var hit = false
            for (k in 0..1) { val q = row - k; val dx = Math.floorMod(x + (q and 1) * 26, 52) - 26f; val dy = y - q * 22f; val d = hypot(dx, dy); if (d < 27) { hit = d < 23; break } }
            hit
        }
        ZIGZAG -> Math.floorMod(y + abs(Math.floorMod(x, 48) - 24), 44) < 22
        DIAMONDS -> (Math.floorDiv(x + y * 2, 60) + Math.floorDiv(x - y * 2, 60)) and 1 == 0
        TRIANGLES -> { val u = Math.floorMod(x, 52); val v = Math.floorMod(y, 44); val e = abs(u - 26) * 44 / 26; v > e }
        HONEY -> { // Abstand zu den zwei nächsten Wabenmitten
            var d0 = 1e9f; var d1 = 1e9f; val row = Math.floorDiv(y, 36)
            for (j in row - 1..row + 2) for (i in -1..1) {
                val cx = (Math.floorDiv(x - (j and 1) * 21, 42) + i) * 42 + 21 + (j and 1) * 21; val d = hypot(x - cx.toFloat(), y - j * 36f)
                if (d < d0) { d1 = d0; d0 = d } else if (d < d1) d1 = d
            }
            d1 - d0 > 4
        }
        LINES -> Math.floorMod(y, 24) < 8
        BARS -> Math.floorMod(x, 44) < 22
        GRID -> Math.floorMod(x, 36) < 5 || Math.floorMod(y, 36) < 5
        ZEBRA -> Math.floorMod((y + 26 * sin(x / 60f) + 30 * noise(x / 60f, y / 90f)).toInt(), 40) < 20
        RINGS -> hypot(x - (l + r) / 2f, y - (t + b) / 2f).toInt() % 44 < 22
        RAYS -> Math.floorMod(((atan2(y - (t + b) / 2f, x - (l + r) / 2f) + PI) * 24 / (2 * PI)).toInt(), 2) == 0
        SPIRAL -> { val dx = x - (l + r) / 2f; val dy = y - (t + b) / 2f; Math.floorMod((hypot(dx, dy) + atan2(dy, dx) * 48 / (2 * PI)).toInt(), 48) < 24 }
        CROSSES -> { val row = Math.floorDiv(y, 40); val dx = abs(Math.floorMod(x + (row and 1) * 20, 40) - 20); val dy = abs(Math.floorMod(y, 40) - 20); (dx < 4 && dy < 13) || (dy < 4 && dx < 13) }
        PUZZLE -> {
            val s = 64; val i = Math.floorDiv(x, s); val j = Math.floorDiv(y, s); val u = Math.floorMod(x, s) - s / 2f; val v = Math.floorMod(y, s) - s / 2f
            var on = (i + j) and 1 == 0
            // Nasen ragen abwechselnd in das Nachbarfeld
            if ((hypot(abs(u) - 22, v) < 9) == ((i + j) and 1 == 0) && hypot(abs(u) - 22, v) < 9) on = false
            if (hypot(u, abs(v) - 22) < 9 && (i + j) and 1 == 1) on = true
            on
        }
        else -> true
    }

    private inline fun cell(x: Int, y: Int, s: Int, f: (Float, Float) -> Boolean): Boolean {
        val row = Math.floorDiv(y, s)
        return f(Math.floorMod(x + (row and 1) * s / 2, s) - s / 2f, Math.floorMod(y, s) - s / 2f)
    }

    /** Je Kästchen ein zufällig verschobener Fleck. Liefert null, wo keiner ist. */
    private inline fun speck(x: Int, y: Int, s: Int, chance: Float, f: (Int, Float, Float) -> Int): Int? {
        val i = Math.floorDiv(x, s); val j = Math.floorDiv(y, s); val h = hash(i, j)
        if (h % 100 >= chance * 100) return null
        val free = s * .4f
        val dx = Math.floorMod(x, s) - s / 2f - ((h / 100 % 11) / 10f - .5f) * free; val dy = Math.floorMod(y, s) - s / 2f - ((h / 1300 % 11) / 10f - .5f) * free
        return f(h / 17, dx, dy).takeIf { it != 0 }
    }

    companion object {
        private const val WHITE = -1
        private const val BLACK = 0xFF000000.toInt()
        private const val RAD = (PI / 180).toFloat()

        fun light(c: Int): Int {
            val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            // Bei fast weißer Farbe wäre das Muster unsichtbar, dann lieber leicht abdunkeln
            return if (minOf(r, g, b) > 205) mix(c or BLACK, BLACK, .16f) else mix(c or BLACK, WHITE, .62f)
        }

        fun mix(a: Int, b: Int, k: Float): Int {
            val q = (k.coerceIn(0f, 1f) * 256).toInt()
            fun ch(s: Int) = (a shr s and 255) + (((b shr s and 255) - (a shr s and 255)) * q shr 8)
            return BLACK or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        private fun hash(x: Int, y: Int): Int { var h = x * 374761393 + y * 668265263; h = (h xor (h ushr 13)) * 1274126177; return (h xor (h ushr 16)) and 0x7FFFFFFF }

        private fun noise(x: Float, y: Float): Float {
            val i = Math.floor(x.toDouble()).toInt(); val j = Math.floor(y.toDouble()).toInt()
            fun s(t: Float) = t * t * (3 - 2 * t)
            fun v(a: Int, b: Int) = (hash(a, b) and 1023) / 1023f
            val u = s(x - i); val w = s(y - j)
            val p = v(i, j) + (v(i + 1, j) - v(i, j)) * u; val q = v(i, j + 1) + (v(i + 1, j + 1) - v(i, j + 1)) * u
            return p + (q - p) * w
        }

        /** Freundliche Regenbogenfarbe zum Winkel [h]. */
        private fun hue(h: Float): Int {
            val q = ((h % 360) + 360) % 360 / 60; val f = 1 - abs(q % 2 - 1)
            val (r, g, b) = when (q.toInt()) { 0 -> Triple(1f, f, 0f); 1 -> Triple(f, 1f, 0f); 2 -> Triple(0f, 1f, f); 3 -> Triple(0f, f, 1f); 4 -> Triple(f, 0f, 1f); else -> Triple(1f, 0f, f) }
            fun ch(v: Float) = ((.36f + .6f * v) * 255).toInt()
            return BLACK or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
        }
    }
}
