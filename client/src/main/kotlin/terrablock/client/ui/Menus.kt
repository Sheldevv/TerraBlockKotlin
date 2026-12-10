package terrablock.client.ui

import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.data.Rgb

/**
 * The shared menu backdrop.
 *
 * Instead of a flat fill, the title-family screens sit on a slow parallax of
 * block silhouettes over a lit horizon — the same visual language as the game
 * world, so the first screen already looks like TerraBlock.
 */
object Menus {

    private val tile = 32f
    private var clock = 0f
    private var lastNanos = System.nanoTime()

    fun background(sw: Float, sh: Float) {
        val now = System.nanoTime()
        val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.1f)
        lastNanos = now
        clock += dt

        Draw.verticalGradient(0f, 0f, sw, sh, Rgb(0.035f, 0.055f, 0.098f), 1f, Rgb(0.070f, 0.095f, 0.115f), 1f, 30)

        // Starfield: only the sky, drifting very slowly.
        for (i in 0 until 90) {
            val sx = (hash(i * 7 + 3) % 4096) / 4096f * sw
            val sy = (hash(i * 13 + 11) % 4096) / 4096f * sh * 0.52f
            val twinkle = 0.35f + 0.35f * Math.sin((clock * 1.6 + i).toDouble()).toFloat()
            val size = if (i % 11 == 0) 2f else 1f
            Draw.rect(sx, sy, size, size, Draw.c(Rgb(0.80f, 0.88f, 1f), twinkle * 0.55f))
        }

        // Horizon glow behind the skyline.
        val glowY = sh * 0.62f
        for (i in 0..7) {
            val t = i / 7f
            val w = sw * (0.95f - t * 0.3f)
            val h = sh * (0.08f + t * 0.055f)
            Draw.round(
                (sw - w) / 2f, glowY - h / 2f, w, h, h / 2f,
                Draw.c(Theme.accentDark, 0.04f + t * 0.035f),
            )
        }

        // Three parallax layers of block silhouettes.
        val layers = 3
        for (layer in 0 until layers) {
            val depth = layer / (layers - 1f)
            val speed = 6f + depth * 26f
            val shift = (clock * speed) % tile
            val baseY = sh * (0.72f + depth * 0.08f)
            val shade = when (layer) {
                0 -> Theme.accentDark
                1 -> Rgb(0.086f, 0.153f, 0.153f)
                else -> Rgb(0.043f, 0.078f, 0.086f)
            }
            val color = Draw.c(shade)
            val columns = Math.ceil((sw / tile).toDouble()).toInt() + 3
            for (col in -1 until columns) {
                val wx = col * tile - shift
                val seed = hash(col + layer * 977)
                val height = (1 + (seed % 4)) * tile
                for (row in 0 until (height / tile).toInt()) {
                    val by = baseY - (row + 1) * tile
                    Draw.rect(wx, by, tile - 1f, tile - 1f, color)
                    if (row == 0) {
                        Draw.rect(wx, by, tile - 1f, 2f, Draw.c(shade, 0.35f))
                    }
                }
            }
        }

        // Solid ground under the farthest skyline, so the lower band reads as earth.
        // Ground: starts exactly at the sky's bottom colour so there is no seam.
        Draw.verticalGradient(0f, sh * 0.80f, sw, sh * 0.20f, Theme.bg, 1f, Rgb(0.014f, 0.021f, 0.026f), 1f, 16)

        // Dot grid + vignette, so the chrome reads as glass over the scene.
        Layout.speckle(0f, 0f, sw, sh, Rgb(1f, 1f, 1f), 0.03f, 28f)
        Draw.verticalGradient(0f, 0f, sw, sh * 0.18f, Rgb(0f, 0f, 0f), 0.20f, Rgb(0f, 0f, 0f), 0f, 12)
        Draw.verticalGradient(0f, sh * 0.88f, sw, sh * 0.12f, Rgb(0f, 0f, 0f), 0f, Rgb(0f, 0f, 0f), 0.30f, 10)
    }

    private fun hash(n: Int): Int {
        var x = n * 374761393 + 668265263
        x = (x xor (x shr 13)) * 1274126177
        return (x xor (x shr 16)) and 0x7FFFFFFF
    }

    /** Wireframe isometric cube: the menu's quiet decorative motif. */
    fun isoCube(cx: Float, cy: Float, radius: Float, alpha: Float, accent: Rgb = Theme.accent) {
        val col = Draw.c(accent, alpha)
        val xs = FloatArray(6)
        val ys = FloatArray(6)
        for (k in 0 until 6) {
            val angle = Math.toRadians((-90 + 60 * k).toDouble())
            xs[k] = cx + Math.cos(angle).toFloat() * radius
            ys[k] = cy + Math.sin(angle).toFloat() * radius * 0.86f
        }
        for (k in 0 until 6) {
            val n = (k + 1) % 6
            Draw.line(xs[k], ys[k], xs[n], ys[n], col)
        }
        // Inner spokes turn the hexagon into a cube.
        Draw.line(xs[1], ys[1], cx, cy, col)
        Draw.line(xs[5], ys[5], cx, cy, col)
        Draw.line(cx, cy, cx, ys[3], col)
    }

    fun heading(text: String, y: Float, sw: Float, size: Int = Draw.FONT) {
        Draw.textCentered(text, 0f, y, sw, TextRole.HEADING, Draw.c(Theme.accent))
    }

    fun modalShade(sw: Float, sh: Float) {
        Draw.rect(0f, 0f, sw, sh, Draw.c(0f, 0f, 0f, 0.6f))
    }

    fun dangerStyle() = Widgets.Style(kind = Widgets.Kind.DANGER)

    fun primaryStyle() = Widgets.Style(kind = Widgets.Kind.PRIMARY)

    fun panelAt(sw: Float, sh: Float, pw: Float, ph: Float): Pair<Float, Float> {
        Layout.panel(Layout.centered(sw, sh, pw, ph))
        return (sw - pw) / 2f to (sh - ph) / 2f
    }

    /**
     * Screen title used above a content panel: an accent rule, the title in
     * heading type and an optional right-aligned caption.
     */
    fun screenTitle(text: String, box: Box, caption: String = "") {
        Draw.round(box.x, box.y + Fonts.size(TextRole.HEADING) * 0.22f, Theme.px(4f), Fonts.size(TextRole.HEADING) * 0.86f, 2f, Draw.c(Theme.accent))
        Draw.text(text.uppercase(), box.x + Theme.MD, box.y, TextRole.HEADING, Draw.c(Theme.text))
        if (caption.isNotEmpty()) {
            Draw.textRight(
                caption, box.x, box.y + Fonts.size(TextRole.HEADING) - Fonts.size(TextRole.CAPTION),
                box.w, TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        }
    }
}
