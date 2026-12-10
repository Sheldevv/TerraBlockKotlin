package terrablock.client.render

import com.raylib.Raylib
import terrablock.client.input.Gamepad
import terrablock.client.input.InputRouter
import terrablock.core.InputMode
import terrablock.core.S

/**
 * A small hint for controller players: which button does what, and where the
 * pad is aiming.
 *
 * The list is only shown for the first seconds after the pad takes over, so it
 * teaches without covering the world; after that a tiny badge stays in the
 * corner. A keyboard player never sees any of it.
 */
object PadHud {

    private val hints = listOf(
        "A" to "Jump",
        "X" to "Use",
        "Y" to "Mine",
        "B" to "Pick",
        "LB RB" to "Slot",
        "MENU" to "Pause",
    )

    private var hintUntil = 0L
    private var wasShown = false

    private const val HINT_MS = 9000L

    fun draw(sw: Float, sh: Float) {
        if (InputRouter.mode != InputMode.GAMEPAD || S.gameState != terrablock.core.GameState.PLAYING) {
            wasShown = false
            return
        }
        if (!wasShown) {
            wasShown = true
            hintUntil = System.currentTimeMillis() + HINT_MS
        }
        drawCrosshair()
        if (System.currentTimeMillis() < hintUntil) drawHints(sh) else drawBadge()
    }

    // -------------------------------------------------------------- hints --\
    private fun drawHints(sh: Float) {
        val pad = Theme.px(14f)
        val gap = Theme.px(10f)
        val rowH = Theme.px(30f)
        val capH = Fonts.size(TextRole.CAPTION)

        // Two short rows read faster than one long line, and stay clear of the hotbar.
        val rows = hints.chunked(3)
        var width = 0f
        for (row in rows) width = Math.max(width, rowWidth(row, gap))
        val x = Theme.px(18f)
        val y = sh - pad * 2 - rowH * rows.size - gap - Theme.px(96f)

        Draw.round(
            x - pad, y - pad, width + pad * 2, rowH * rows.size + gap + pad * 2,
            Theme.px(10f), Draw.c(Theme.bgDeep, 0.72f),
        )
        Draw.roundOutline(
            x - pad, y - pad, width + pad * 2, rowH * rows.size + gap + pad * 2,
            Theme.px(10f), Draw.c(Theme.border, 0.8f),
        )

        var rowY = y
        for (row in rows) {
            var chipX = x
            for ((key, label) in row) {
                chipX = chip(chipX, rowY + (rowH - Theme.px(22f)) / 2f, key) + gap
                Draw.text(label, chipX, rowY + (rowH - capH) / 2f + 1f, TextRole.CAPTION, Draw.c(Theme.textMuted))
                chipX += Draw.textWidth(label, TextRole.CAPTION) + gap * 1.6f
            }
            rowY += rowH + gap
        }
    }

    private fun rowWidth(row: List<Pair<String, String>>, gap: Float): Float {
        var width = 0f
        for ((key, label) in row) {
            width += Draw.textWidth(key, TextRole.CAPTION) + Theme.px(14f) + gap
            width += Draw.textWidth(label, TextRole.CAPTION) + gap * 1.6f
        }
        return width
    }

    /** One keycap: a small rounded box with the button name in it. */
    private fun chip(x: Float, y: Float, key: String): Float {
        val w = Draw.textWidth(key, TextRole.CAPTION) + Theme.px(14f)
        val h = Theme.px(22f)
        Draw.round(x, y, w, h, Theme.px(5f), Draw.c(Theme.surfaceHi, 0.95f))
        Draw.roundOutline(x, y, w, h, Theme.px(5f), Draw.c(Theme.borderHi, 0.9f))
        Draw.textCentered(key, x, y + (h - Fonts.size(TextRole.CAPTION)) / 2f, w, TextRole.CAPTION, Draw.c(Theme.text))
        return x + w
    }

    /** After the hint fades: one tiny pill, so the mode is still visible. */
    private fun drawBadge() {
        val w = Theme.px(46f)
        val h = Theme.px(24f)
        val x = Theme.px(18f)
        val y = Theme.px(18f)
        Draw.round(x, y, w, h, Theme.px(6f), Draw.c(Theme.bgDeep, 0.5f))
        Draw.roundOutline(x, y, w, h, Theme.px(6f), Draw.c(Theme.border, 0.7f))
        Draw.textCentered("PAD", x, y + (h - Fonts.size(TextRole.CAPTION)) / 2f, w, TextRole.CAPTION, Draw.c(Theme.textDim))
    }

    // ---------------------------------------------------------- crosshair --\
    private fun drawCrosshair() {
        val x = Gamepad.aimX
        val y = Gamepad.aimY
        if (x <= 0f && y <= 0f) return
        Draw.circleOutline(x, y, Theme.px(16f), Draw.c(Theme.accent, 0.7f))
        Draw.circle(x, y, Theme.px(3f), Draw.c(Theme.accent, 0.95f))
        for (d in 0 until 4) {
            val dx = if (d == 0) -1f else if (d == 1) 1f else 0f
            val dy = if (d == 2) -1f else if (d == 3) 1f else 0f
            Draw.line(
                x + dx * Theme.px(21f), y + dy * Theme.px(21f),
                x + dx * Theme.px(29f), y + dy * Theme.px(29f),
                Draw.c(Theme.accent, 0.5f),
            )
        }
    }
}
