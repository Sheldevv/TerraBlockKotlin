package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.systems.SaveGame
import terrablock.core.systems.SaveInfo

/** Saved-world browser: a card list with a confirmed delete. */
object WorldSelectUi {

    private var worlds: List<SaveInfo> = emptyList()
    private var refresh = true
    private var scroll = 0
    private var pendingDelete: SaveInfo? = null
    private var renameTarget: SaveInfo? = null
    private var selected = 0

    fun enter() {
        refresh = true
        scroll = 0
        selected = 0
        pendingDelete = null
        renameTarget = null
        Widgets.clearAll()
    }

    fun draw(sw: Float, sh: Float) {
        if (refresh) {
            worlds = SaveGame.listWorlds()
            refresh = false
        }

        Menus.background(sw, sh)

        val pw = Math.min(Theme.px(900f), sw - Theme.XXL * 2)
        val ph = sh - Theme.XXL * 3
        val content = Layout.panel(Layout.centered(sw, sh, pw, ph), "Worlds", "Esc back")

        val rowH = Theme.px(76f)
        val gap = Theme.SM
        val listH = content.h - rowH - Theme.SM
        val rows = Math.max(1, Math.floor(((listH + gap) / (rowH + gap)).toDouble()).toInt())
        val listBox = Box(content.x, content.y, content.w, rows * (rowH + gap) - gap)

        if (worlds.isNotEmpty()) {
            val wheel = Widgets.wheelDelta()
            if (wheel != 0) scroll -= wheel
            scroll = scroll.coerceIn(0, Math.max(0, worlds.size - rows))

            Draw.pushScissor(listBox.x, listBox.y - 1f, listBox.w, listBox.h + 2f)
            for ((index, world) in worlds.withIndex()) {
                val y = listBox.y + index * (rowH + gap) - scroll * (rowH + gap)
                if (y + rowH < listBox.y - 1f || y > listBox.bottom + 1f) continue
                drawCard(world, Box(listBox.x, y, listBox.w - Theme.SM, rowH), index == selected)
            }
            Draw.popScissor()
            Layout.scrollRail(
                content.right - Theme.px(2f), listBox.y, listBox.h,
                scroll, rows, worlds.size,
            )
        } else {
            drawEmpty(listBox)
        }

        // Footer.
        val footerY = content.bottom - Theme.controlH
        if (Widgets.button(content.x, footerY, Theme.px(130f), Theme.controlH, "Back", Widgets.Kind.GHOST)) {
            S.gameState = GameState.MENU
            MenuUi.showMain()
            Widgets.clearAll()
            return
        }
        if (Layout.closeTapped() || Layout.outsideTapped()) {
            S.gameState = GameState.MENU
            MenuUi.showMain()
            Widgets.clearAll()
            return
        }
        if (Widgets.button(content.x + Theme.px(146f), footerY, Theme.px(150f), Theme.controlH, "Refresh", Widgets.Kind.SECONDARY)) {
            refresh = true
        }
        if (worlds.isNotEmpty() && Widgets.button(
                content.right - Theme.px(200f), footerY, Theme.px(200f), Theme.controlH,
                "New World", Widgets.Kind.PRIMARY,
            )
        ) {
            S.gameState = GameState.WORLD_CREATE
            WorldCreateUi.enter()
        }

        pendingDelete?.let { drawDeleteConfirm(sw, sh, it) }
        renameTarget?.let { drawRenameModal(sw, sh, it) }
    }

    private fun drawCard(world: SaveInfo, box: Box, isSelected: Boolean) {
        val hovered = Widgets.over(box)
        if (isSelected) {
            Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.surfaceHi))
            Draw.round(box.x, box.y + Theme.SM, Theme.px(3f), box.h - Theme.SM * 2, 2f, Draw.c(Theme.accent))
        } else if (hovered) {
            Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.55f))
        }

        // Name in heading type on top, then the mode pills, seed and date beneath.
        val nameY = box.y + Theme.SM
        Draw.text(
            fit(world.title, box.w - Theme.LG * 2f), box.x + Theme.LG, nameY,
            TextRole.DISPLAY, Draw.c(if (hovered || isSelected) Theme.text else Theme.textMuted),
        )

        val pillY = nameY + Fonts.size(TextRole.DISPLAY) + Theme.XS
        val modeColor = if (world.mode == "creative") Theme.info else Theme.gold
        val pillX = box.x + Theme.LG
        Layout.pill(world.mode.uppercase(), pillX, pillY, modeColor)
        val modeW = Fonts.width(world.mode.uppercase(), TextRole.CAPTION) + Theme.MD
        val hostileW = Layout.pill(
            if (world.hostiles) "HOSTILES" else "PEACEFUL",
            pillX + modeW + Theme.SM, pillY,
            if (world.hostiles) Theme.danger else Theme.accent,
        )
        Draw.text(
            "seed ${world.seed}  -  modified ${world.modified}",
            pillX + modeW + hostileW + Theme.LG, pillY + Theme.XS,
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        val playW = Theme.px(110f)
        val renameW = Theme.px(98f)
        val playY = box.y + (box.h - Theme.controlH) / 2f
        val playX = box.right - playW - Theme.px(56f)
        if (Widgets.button(playX, playY, playW, Theme.controlH, "Play", Widgets.Kind.PRIMARY)) {
            play(world)
        }
        if (Widgets.button(
                playX - renameW - Theme.SM, playY, renameW, Theme.controlH,
                "Rename", Widgets.Kind.GHOST,
            )
        ) {
            openRename(world)
        }
        if (Widgets.button(
                box.right - Theme.px(44f), playY, Theme.px(40f), Theme.controlH, "..",
                Widgets.Kind.GHOST,
            )
        ) {
            pendingDelete = world
        }

        // Clicking the card body plays it; the buttons consume their own clicks first.
        val body = Box(box.x, box.y, box.w - playW - renameW - Theme.px(160f), box.h)
        if (Widgets.clicked(body)) play(world)
    }

    /** Shortens a long name so it never runs under the buttons. */
    private fun fit(name: String, maxW: Float): String {
        if (Fonts.width(name, TextRole.DISPLAY) <= maxW) return name
        var cut = name
        while (cut.length > 2 && Fonts.width("$cut..", TextRole.DISPLAY) > maxW) cut = cut.dropLast(1)
        return "$cut.."
    }

    private fun openRename(world: SaveInfo) {
        resetRename()
        renameTarget = world
        Widgets.setField("rename_name", world.title)
        Widgets.focus("rename_name")
        Widgets.onSubmit("rename_name") { commitRename() }
    }

    private fun commitRename() {
        val world = renameTarget ?: return
        val name = Widgets.field("rename_name").trim().take(24)
        if (name.isEmpty()) {
            S.showMsg("A world needs a name", 1.8)
            return
        }
        if (SaveGame.rename(world.seed, name)) {
            resetRename()
            refresh = true
        }
    }

    private fun resetRename() {
        Widgets.blur()
        renameTarget = null
    }

    private fun drawRenameModal(sw: Float, sh: Float, world: SaveInfo) {
        val content = Layout.modal(sw, sh, Theme.px(480f), Theme.px(260f), "Rename world", Theme.accent)
        Layout.paragraph(
            "The name shows in this list and in the save. The seed and its contents do not change.",
            content,
        )
        Widgets.textField(
            "rename_name", content.x, content.y + Theme.px(64f), content.w, Theme.controlH,
            world.title, maxLength = 24,
        )
        val footerY = content.bottom - Theme.controlH
        if (Widgets.button(content.x, footerY, Theme.px(140f), Theme.controlH, "Cancel", Widgets.Kind.GHOST)) {
            resetRename()
            return
        }
        if (Widgets.button(
                content.right - Theme.px(160f), footerY, Theme.px(160f), Theme.controlH,
                "Save name", Widgets.Kind.PRIMARY,
            )
        ) {
            commitRename()
        }
    }

    private fun drawEmpty(box: Box) {
        // A tiny block skyline as the empty-state illustration.
        val cell = Theme.px(18f)
        val cols = 9
        val baseY = box.y + box.h * 0.55f
        val startX = box.cx - cols * cell / 2f
        for (col in 0 until cols) {
            val h = (2 + (col * 7 + 3) % 4)
            for (row in 0 until h) {
                val shade = 0.12f + row * 0.04f
                Draw.round(
                    startX + col * cell, baseY - (row + 1) * cell, cell - 2f, cell - 2f, 2f,
                    Draw.c(Theme.accent, shade),
                )
            }
        }
        Draw.textCentered(
            "No worlds yet", box.x, baseY + Theme.XL, box.w,
            TextRole.HEADING, Draw.c(Theme.textMuted),
        )
        Draw.textCentered(
            "Create one and it will show up here.", box.x, baseY + Theme.XL + Theme.px(30f), box.w,
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        if (Widgets.button(box.cx - Theme.px(100f), baseY + Theme.px(70f), Theme.px(200f), Theme.controlH, "Create a world", Widgets.Kind.PRIMARY)) {
            S.gameState = GameState.WORLD_CREATE
            WorldCreateUi.enter()
        }
    }

    private fun drawDeleteConfirm(sw: Float, sh: Float, world: SaveInfo) {
        val content = Layout.modal(sw, sh, Theme.px(460f), Theme.px(230f), "Delete world", Theme.danger)
        Layout.paragraph("Deleting \"${world.title}\" (seed ${world.seed}) removes its edits, chests and logic for good.", content)
        if (Widgets.button(content.x, content.bottom - Theme.controlH, Theme.px(140f), Theme.controlH, "Cancel", Widgets.Kind.GHOST)) {
            pendingDelete = null
        }
        if (Widgets.button(
                content.right - Theme.px(150f), content.bottom - Theme.controlH, Theme.px(150f), Theme.controlH,
                "Delete", Widgets.Kind.DANGER,
            )
        ) {
            if (SaveGame.deleteWorld(world.seed)) {
                refresh = true
            }
            pendingDelete = null
        }
    }

    private fun play(world: SaveInfo) {
        S.worldSettings.seed = world.seed
        S.worldSettings.mode = world.mode
        S.worldSettings.hostiles = world.hostiles
        S.currentSeed = world.seed
        S.creativeMode = world.mode == "creative"
        S.hostilesEnabled = world.hostiles
        if (SaveGame.load(world.seed)) {
            S.gameState = GameState.PLAYING
            Widgets.clearAll()
        }
    }

    fun keyPressed(key: Int): Boolean {
        if (renameTarget != null) {
            if (key == Raylib.KEY_ESCAPE) {
                resetRename()
                return true
            }
            return false
        }
        if (pendingDelete != null) {
            if (key == Raylib.KEY_ESCAPE) {
                pendingDelete = null
                return true
            }
            return false
        }
        when (key) {
            Raylib.KEY_ESCAPE -> {
                S.gameState = GameState.MENU
                Widgets.clearAll()
                return true
            }

            Raylib.KEY_DOWN -> {
                if (worlds.isNotEmpty()) selected = (selected + 1).coerceAtMost(worlds.lastIndex)
                return true
            }

            Raylib.KEY_UP -> {
                if (worlds.isNotEmpty()) selected = (selected - 1).coerceAtLeast(0)
                return true
            }
        }
        return false
    }
}
