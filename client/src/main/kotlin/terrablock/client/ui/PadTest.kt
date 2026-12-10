package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.input.Gamepad
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme

/**
 * A controller check: which buttons and sticks reach the game.
 *
 * Every pad differs, so this screen shows the raw state instead of guessing.
 * If nothing lights up here, the game never saw the pad and no remapping would
 * help; if the wrong button lights up, the pad's own mapping is different.
 */
object PadTest {

    var open = false

    private val names = mapOf(
        Raylib.GAMEPAD_BUTTON_LEFT_FACE_UP to "D-up",
        Raylib.GAMEPAD_BUTTON_LEFT_FACE_RIGHT to "D-right",
        Raylib.GAMEPAD_BUTTON_LEFT_FACE_DOWN to "D-down",
        Raylib.GAMEPAD_BUTTON_LEFT_FACE_LEFT to "D-left",
        Raylib.GAMEPAD_BUTTON_RIGHT_FACE_UP to "Y",
        Raylib.GAMEPAD_BUTTON_RIGHT_FACE_RIGHT to "B",
        Raylib.GAMEPAD_BUTTON_RIGHT_FACE_DOWN to "A",
        Raylib.GAMEPAD_BUTTON_RIGHT_FACE_LEFT to "X",
        Raylib.GAMEPAD_BUTTON_LEFT_TRIGGER_1 to "LB",
        Raylib.GAMEPAD_BUTTON_LEFT_TRIGGER_2 to "LT",
        Raylib.GAMEPAD_BUTTON_RIGHT_TRIGGER_1 to "RB",
        Raylib.GAMEPAD_BUTTON_RIGHT_TRIGGER_2 to "RT",
        Raylib.GAMEPAD_BUTTON_MIDDLE_LEFT to "Back",
        Raylib.GAMEPAD_BUTTON_MIDDLE to "Guide",
        Raylib.GAMEPAD_BUTTON_MIDDLE_RIGHT to "Start",
        Raylib.GAMEPAD_BUTTON_LEFT_THUMB to "L-stick",
        Raylib.GAMEPAD_BUTTON_RIGHT_THUMB to "R-stick",
    )

    private val order = names.keys.toList()

    fun draw(sw: Float, sh: Float) {
        val card = Layout.modal(sw, sh, Theme.px(640f), Theme.px(400f), "Controller")

        if (!Gamepad.available()) {
            Draw.text(
                "No controller reached the game.",
                card.x, card.y, TextRole.BODY, Draw.c(Theme.text),
            )
            Layout.paragraph(
                "Connect the pad and press a button. On the web the browser gives a pad " +
                    "to the page only after it is used. If this stays empty, the game cannot " +
                    "see the pad at all.",
                Box(card.x, card.y + Theme.px(30f), card.w, card.h),
            )
            Draw.textRight("Esc closes", card.x, card.bottom - Theme.px(22f), card.w, TextRole.CAPTION, Draw.c(Theme.textDim))
            return
        }

        Draw.text(
            "Controller ${Gamepad.pad() + 1} is connected. Press the buttons below.",
            card.x, card.y, TextRole.BODY, Draw.c(Theme.accent),
        )

        // Two columns of keycaps, lit while the button is held.
        val cellW = (card.w - Theme.MD) / 2f
        val cellH = Theme.px(26f)
        var y = card.y + Theme.px(34f)
        for ((index, button) in order.withIndex()) {
            val col = index % 2
            val row = index / 2
            val x = card.x + col * (cellW + Theme.MD)
            val cy = y + row * (cellH + Theme.px(4f))
            val on = Gamepad.down(button)
            Draw.round(
                x, cy, cellW, cellH, Theme.px(6f),
                Draw.c(if (on) Theme.accentDark else Theme.surfaceLo),
            )
            Draw.roundOutline(
                x, cy, cellW, cellH, Theme.px(6f),
                Draw.c(if (on) Theme.accent else Theme.border, 0.9f),
            )
            Draw.text(
                names[button] ?: "?",
                x + Theme.MD, cy + Fonts.baseline(Fonts.size(TextRole.CAPTION), cellH),
                TextRole.CAPTION, Draw.c(if (on) Theme.text else Theme.textMuted),
            )
        }

        // Axes: a bar around a centre line, so drift is visible too.
        y += ((order.size + 1) / 2) * (cellH + Theme.px(4f)) + Theme.MD
        val labels = listOf("Left X", "Left Y", "Right X", "Right Y", "LT", "RT")
        for (axis in 0..5) {
            val value = if (axis == 4) Math.max(Gamepad.axis(4), if (Gamepad.down(Raylib.GAMEPAD_BUTTON_LEFT_TRIGGER_2)) 1f else 0f)
            else if (axis == 5) Math.max(Gamepad.axis(5), if (Gamepad.down(Raylib.GAMEPAD_BUTTON_RIGHT_TRIGGER_2)) 1f else 0f)
            else Gamepad.axis(axis)
            val barX = card.x + Theme.px(80f)
            val barW = card.w - Theme.px(140f)
            val barY = y + axis * (Theme.px(16f) + Theme.px(3f))
            Draw.text(labels[axis], card.x, barY, TextRole.CAPTION, Draw.c(Theme.textDim))
            Draw.round(barX, barY, barW, Theme.px(9f), Theme.px(4f), Draw.c(Theme.surfaceLo))
            val mid = barX + barW / 2f
            Draw.rect(mid, barY, 1f, Theme.px(9f), Draw.c(Theme.border, 0.9f))
            val half = (value.coerceIn(-1f, 1f)) * (barW / 2f)
            if (Math.abs(half) > 1f) {
                Draw.round(
                    Math.min(mid, mid + half), barY, Math.abs(half), Theme.px(9f),
                    Theme.px(4f), Draw.c(Theme.accent, 0.9f),
                )
            }
        }

        Draw.textRight(
            "A moves the pad, Esc or B closes this check",
            card.x, card.bottom - Theme.px(22f), card.w, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }
}
