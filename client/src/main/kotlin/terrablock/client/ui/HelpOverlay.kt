package terrablock.client.ui

import terrablock.client.Game
import terrablock.client.input.KeyBinds
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme

/** F1 cheat sheet: every binding, in two columns, with keycap chips. */
object HelpOverlay {

    private val labels = linkedMapOf(
        "left" to "Move left", "right" to "Move right", "up" to "Climb up", "down" to "Climb down",
        "jump" to "Jump / swim", "inventory" to "Inventory", "station" to "Open station",
        "interact" to "Interact", "drop" to "Drop item", "eat" to "Eat held food", "layer" to "Background layer",
        "save" to "Save", "load" to "Load", "pause" to "Pause",
        "debug" to "Debug readout", "ghost" to "No-clip (with F3)", "commands" to "Commands",
        "chat" to "Server chat", "resetWorld" to "New world", "quitToMenu" to "Quit to title",
    )

    fun draw(sw: Float, sh: Float) {
        Draw.rect(0f, 0f, sw, sh, Draw.c(0f, 0f, 0f, 0.55f))
        val pw = Math.min(Theme.px(760f), sw - Theme.XXL * 2)
        val ph = Math.min(Theme.px(520f), sh - Theme.XXL * 2)
        val content = Layout.panel(Layout.centered(sw, sh, pw, ph), "Controls", "F1 / Esc close")

        if (Layout.closeTapped() || Layout.outsideTapped()) {
            Game.helpOpen = false
            return
        }

        val rows = labels.entries.toList()
        val perColumn = Math.ceil(rows.size / 2.0).toInt()
        val colW = (content.w - Theme.XL) / 2f
        val rowH = Theme.rowHeight + Theme.XS

        for ((index, entry) in rows.withIndex()) {
            val col = index / perColumn
            val row = index % perColumn
            val x = content.x + col * (colW + Theme.XL)
            val y = content.y + row * rowH
            Draw.text(
                entry.value, x, y + Fonts.baseline(Fonts.size(TextRole.BODY), Theme.rowHeight),
                TextRole.BODY, Draw.c(Theme.textMuted),
            )
            val keyName = KeyBinds.nameFor(KeyBinds.actions.getValue(entry.key)()).uppercase()
            val capW = Fonts.width(keyName, TextRole.CAPTION) + Theme.LG
            Layout.keycap(keyName, x + colW - capW, y + (Theme.rowHeight - (Fonts.size(TextRole.CAPTION) + Theme.SM)) / 2f)
        }

        Draw.text(
            "Mouse: LMB use / mine   RMB place / use   wheel hotbar   Q drop   F1 help",
            content.x, content.bottom - Fonts.size(TextRole.CAPTION) * 2 - Theme.SM,
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.text(
            "Logic: F toggles a lever or inspects a circuit   Wrench + F rotates a gate, lamp or display",
            content.x, content.bottom - Fonts.size(TextRole.CAPTION) - Theme.XS,
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }
}
