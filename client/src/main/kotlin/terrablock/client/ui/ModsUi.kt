package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.Icons
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.DesktopHooks
import terrablock.core.GameDirs
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.systems.Content
import terrablock.core.systems.ContentEntry
import java.io.File
import java.nio.file.Path

/** Mods and data pack browser. */
object ModsUi {

    private var selected: ContentEntry? = null
    private var tab = 0
    private var scroll = 0

    private val tabs = listOf("Installed", "Mods", "Data packs")

    fun enter() {
        selected = null
        tab = 0
        scroll = 0
        Widgets.clearAll()
    }

    /**
     * Opens a folder in the desktop file manager.
     *
     * Deliberately does *not* use `java.awt.Desktop`: touching that class runs AWT's static
     * initialiser, which loads AWT's native libraries and aborts a GraalVM native image with
     * "Fatal error reported via JNI: Could not allocate set properties". Spawning the platform
     * opener instead works in both the jar and `build/native/TerraBlock`.
     */
    private fun openFolder(dir: Path) {
        File(dir.toString()).mkdirs()
        if (DesktopHooks.openFolder?.invoke(dir.toString()) == true) return
        S.showMsg("Could not open ${dir.fileName}: no file manager here", 3.0)
    }

    fun draw(sw: Float, sh: Float) {
        Menus.background(sw, sh)

        val errors = Content.errors.size
        val pw = Math.min(Theme.px(900f), sw - Theme.XXL * 2)
        val ph = sh - Theme.XXL * 3
        val content = Layout.panel(Layout.centered(sw, sh, pw, ph), "Mods & packs", if (errors > 0) "$errors issues" else "")

        val tabW = if (terrablock.client.input.Touch.enabled) content.w else Math.min(content.w * 0.62f, Theme.px(480f))
        val clicked = Widgets.tabs(content.x, content.y, tabW, Theme.px(34f), tabs, tab)
        if (clicked != null) {
            tab = clicked
            scroll = 0
        }
        if (errors > 0) {
            Layout.pill("$errors LOAD ISSUES", content.right - Theme.px(160f), content.y + Theme.SM, Theme.danger)
        }

        val listY = content.y + Theme.px(44f)
        val rowH = Theme.px(58f)
        val gap = Theme.SM
        val listH = content.h - Theme.px(44f) - Theme.controlH - Theme.LG
        val rows = Math.max(1, Math.floor(((listH + gap) / (rowH + gap)).toDouble()).toInt())
        val listBox = Box(content.x, listY, content.w, rows * (rowH + gap) - gap)

        val entries = Content.entries.filter {
            when (tab) {
                1 -> it.kind == Content.KIND_MOD
                2 -> it.kind != Content.KIND_MOD
                else -> true
            }
        }

        val wheel = Widgets.wheelDelta()
        if (wheel != 0) scroll -= wheel
        scroll = scroll.coerceIn(0, Math.max(0, entries.size - rows))

        if (entries.isEmpty()) {
            Draw.pushScissor(listBox.x, listBox.y, listBox.w, listBox.h)
            Draw.textCentered(
                "Nothing here yet.", listBox.x, listBox.y + listH * 0.35f, listBox.w,
                TextRole.BODY, Draw.c(Theme.textMuted),
            )
            Draw.textCentered(
                "Drop a pack folder into mods/ or data/ and press Rescan.",
                listBox.x, listBox.y + listH * 0.35f + Theme.px(26f), listBox.w,
                TextRole.CAPTION, Draw.c(Theme.textDim),
            )
            Draw.popScissor()
        } else {
            Draw.pushScissor(listBox.x, listBox.y, listBox.w, listBox.h)
            for ((index, entry) in entries.withIndex()) {
                val y = listBox.y + index * (rowH + gap) - scroll * (rowH + gap)
                if (y + rowH < listBox.y - 1f || y > listBox.bottom + 1f) continue
                drawEntry(entry, Box(listBox.x, y, listBox.w - Theme.SM, rowH))
            }
            Draw.popScissor()
            Layout.scrollRail(content.right - Theme.px(2f), listBox.y, listBox.h, scroll, rows, entries.size)
        }

        // Loaded jar mods sit under the tabs: these are code, not declarations.
        val jarMods = terrablock.core.modapi.ModLoader.loaded.map { it.id } +
            terrablock.client.modapi.ClientMods.loaded.map { "${it.mod.id} (client)" }
        if (jarMods.isNotEmpty()) {
            val line = "Jar mods: " + jarMods.joinToString(", ")
            Draw.text(
                Fonts.ellipsize(line, content.w, TextRole.CAPTION),
                content.x, content.bottom - Theme.controlH - Fonts.size(TextRole.CAPTION) * 2 - Theme.MD,
                TextRole.CAPTION, Draw.c(Theme.info),
            )
        }

        // Errors list under the tabs when the packs are broken.
        if (errors > 0) {
            val msg = Fonts.ellipsize(Content.errors.first(), content.w, TextRole.CAPTION)
            Draw.text(msg, content.x, content.bottom - Theme.controlH - Fonts.size(TextRole.CAPTION) - Theme.SM, TextRole.CAPTION, Draw.c(Theme.danger))
        }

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
        if (Widgets.button(content.x + Theme.px(146f), footerY, Theme.px(200f), Theme.controlH, "Open pack folder", Widgets.Kind.SECONDARY)) {
            ensureFolders()
            openFolder(GameDirs.mods)
        }
        if (Widgets.button(
                content.right - Theme.px(140f), footerY, Theme.px(140f), Theme.controlH,
                "Rescan", Widgets.Kind.PRIMARY,
            )
        ) {
            terrablock.core.modapi.ModLoader.shutdown()
            terrablock.core.modapi.ModLoader.prepare()
            Content.loadAll()
            terrablock.core.modapi.ModLoader.init()
            S.showMsg(
                "Rescanned ${Content.entries.size} packs, ${terrablock.core.modapi.ModLoader.loaded.size} jar mods",
                1.8,
            )
        }

        selected?.let { drawDetails(sw, sh, it) }
    }

    private fun drawEntry(entry: ContentEntry, box: Box) {
        val hovered = Widgets.over(box)
        if (hovered) Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.6f))

        val iconSize = Theme.px(34f)
        val iconX = box.x + Theme.SM
        val iconY = box.y + (box.h - iconSize) / 2f
        val icon = Icons.textureByPath(entry.path.resolve("icon.png").toString())
        if (icon != null) {
            Draw.texture(icon, iconX, iconY, iconSize, iconSize, Draw.shade(1f))
        } else {
            Draw.round(iconX, iconY, iconSize, iconSize, Theme.radiusSm, Draw.c(Theme.surfaceLo))
            Draw.roundOutline(iconX, iconY, iconSize, iconSize, Theme.radiusSm, Draw.c(Theme.border, 0.9f))
            Draw.textCentered(
                entry.name.take(1).uppercase(), iconX, iconY + Fonts.baseline(Fonts.size(TextRole.BODY), iconSize),
                iconSize, TextRole.BODY, Draw.c(Theme.textMuted),
            )
        }

        val textX = iconX + iconSize + Theme.MD
        val nameW = box.w * 0.52f
        Draw.text(
            Fonts.ellipsize(entry.name.ifEmpty { entry.folder }, nameW, TextRole.BODY),
            textX, box.y + Theme.SM,
            TextRole.BODY, Draw.c(if (hovered) Theme.text else Theme.text),
        )
        Draw.text(
            Fonts.ellipsize(entry.description.ifEmpty { "(no description)" }, nameW + Theme.px(60f), TextRole.CAPTION),
            textX, box.y + Theme.SM + Fonts.size(TextRole.BODY) + Theme.XS,
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        val isMod = entry.kind == Content.KIND_MOD
        Layout.pill(
            if (isMod) "JAR MOD" else "DATA PACK",
            box.x + box.w - Theme.px(250f), box.y + Theme.px(16f),
            if (isMod) Theme.info else Theme.gold,
        )
        Draw.textRight(
            "v${entry.version}", box.x, box.y + Theme.px(20f), box.w - Theme.px(20f),
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        val detailsW = Theme.px(96f)
        if (Widgets.button(
                box.right - detailsW - Theme.SM, box.y + (box.h - Theme.px(30f)) / 2f,
                detailsW, Theme.px(30f), "Details", Widgets.Kind.GHOST,
            )
        ) {
            selected = entry
        }
    }

    private fun drawDetails(sw: Float, sh: Float, entry: ContentEntry) {
        val content = Layout.modal(sw, sh, Theme.px(560f), Theme.px(340f), entry.name.ifEmpty { entry.folder })
        Layout.pill(
            if (entry.kind == Content.KIND_MOD) "JAR MOD" else "DATA PACK",
            content.x, content.y, if (entry.kind == Content.KIND_MOD) Theme.info else Theme.gold,
        )
        Draw.textRight(
            "v${entry.version}", content.x, content.y + Theme.XS, content.w,
            TextRole.CAPTION, Draw.c(Theme.textMuted),
        )

        val body = Box(content.x, content.y + Theme.XXL, content.w, content.h * 0.45f)
        Layout.paragraph(entry.description.ifEmpty { "(no description)" }, body, TextRole.BODY, Theme.text)

        var y = body.bottom + Theme.SM
        Draw.text("Folder", content.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        Draw.text(entry.folder, content.x, y + Fonts.size(TextRole.CAPTION) + Theme.XS, TextRole.CAPTION, Draw.c(Theme.textMuted))

        y += Fonts.size(TextRole.CAPTION) * 3 + Theme.SM
        Draw.text(
            "Edit the manifest inside the pack, then press Rescan.",
            content.x, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        if (Widgets.button(
                content.right - Theme.px(140f), content.bottom - Theme.controlH,
                Theme.px(140f), Theme.controlH, "Close", Widgets.Kind.PRIMARY,
            )
        ) {
            selected = null
        }
        if (Widgets.button(
                content.x, content.bottom - Theme.controlH,
                Theme.px(170f), Theme.controlH, "Open folder", Widgets.Kind.SECONDARY,
            )
        ) {
            openFolder(entry.path)
        }
    }

    fun keyPressed(key: Int): Boolean {
        if (key == Raylib.KEY_ESCAPE) {
            if (selected != null) {
                selected = null
                return true
            }
            S.gameState = GameState.MENU
            MenuUi.showMain()
            return true
        }
        return false
    }

    /** Makes sure the folders shown in the UI exist before opening them. */
    fun ensureFolders() {
        File(GameDirs.mods.toString()).mkdirs()
        File(GameDirs.dataPacks.toString()).mkdirs()
    }
}
