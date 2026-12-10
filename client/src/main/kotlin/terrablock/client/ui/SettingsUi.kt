package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.Prefs
import terrablock.client.input.KeyBinds
import terrablock.client.input.ActionBinds
import terrablock.client.input.Touch
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.data.Rgb

/** Keybind table and display options — the screen [KeyBinds] never had. */
object SettingsUi {

    private const val TAB_CONTROLS = 0
    private const val TAB_VIDEO = 1
    private const val TAB_MOUSE = 2
    private const val TAB_TOUCH = 3

    private val tabs = listOf("Controls", "Display", "Mouse", "Touch")

    private var tab = TAB_CONTROLS
    private var capture: String? = null

    /** Action waiting for a key press on the Mouse tab. */
    private var actionCapture: String? = null

    private val labels = linkedMapOf(
        "left" to "Move left", "right" to "Move right", "up" to "Climb up", "down" to "Climb down",
        "jump" to "Jump", "inventory" to "Inventory", "station" to "Stations",
        "interact" to "Interact", "drop" to "Drop item", "eat" to "Eat", "layer" to "Background layer",
        "save" to "Save world", "load" to "Load world", "pause" to "Pause",
        "debug" to "Debug overlay", "ghost" to "Ghost mode", "commands" to "Commands",
        "chat" to "Chat", "resetWorld" to "New world", "quitToMenu" to "Quit to menu",
    )

    fun enter() {
        tab = TAB_CONTROLS
        capture = null
        actionCapture = null
        Widgets.clearAll()
    }

    fun draw(sw: Float, sh: Float) {
        Menus.background(sw, sh)
        val pw = Math.min(Theme.px(820f), sw - Theme.XXL * 2)
        val ph = sh - Theme.XXL * 3
        val content = Layout.panel(Layout.centered(sw, sh, pw, ph), "Settings", "Esc back")

        // Four labels need the whole width once the text grows for a finger.
        val tabW = if (Touch.enabled) content.w else Theme.px(360f)
        val clicked = Widgets.tabs(content.x, content.y, tabW, Theme.px(34f), tabs, tab)
        if (clicked != null) {
            tab = clicked
            capture = null
            actionCapture = null
        }
        Layout.divider(content.x, content.y + Theme.px(34f) + Theme.SM, content.w)

        val body = Box(content.x, content.y + Theme.px(34f) + Theme.MD, content.w, content.h - Theme.px(34f) - Theme.MD - Theme.controlH - Theme.SM)
        when (tab) {
            TAB_CONTROLS -> drawControls(body)
            TAB_MOUSE -> drawMouse(body)
            TAB_TOUCH -> drawTouch(body)
            else -> drawDisplay(body)
        }

        if (Widgets.button(content.x, content.bottom - Theme.controlH, Theme.px(140f), Theme.controlH, "Back", Widgets.Kind.GHOST)) {
            close()
        }
        if (tab == TAB_CONTROLS && Widgets.button(
                content.right - Theme.px(220f), content.bottom - Theme.controlH, Theme.px(220f), Theme.controlH,
                "Reset to defaults", Widgets.Kind.SECONDARY,
            )
        ) {
            KeyBinds.resetDefaults()
            Prefs.save()
            S.showMsg("Keybinds reset", 1.5)
        }

        if (Layout.closeTapped() || Layout.outsideTapped()) close()
    }

    /**
     * Touch layout: the choices a thumb cares about. Everything here is stored
     * in `config.json` under `ui.touch`, so a phone keeps its setup.
     */
    private fun drawTouch(body: Box) {
        // Two columns, because a phone is short and wide: the switches on the
        // left, the two sliders and the reset on the right.
        val gap = Theme.XL
        val colW = (body.w - gap) / 2f
        val left = Box(body.x, body.y, colW, body.h)
        val right = Box(body.x + colW + gap, body.y, colW, body.h)
        val rowH = Theme.rowHeight

        Draw.text(
            if (Touch.enabled) "Touch controls are on. A key brings the keyboard back."
            else "Touch controls appear when a finger touches the screen.",
            body.x, body.y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        val top = body.y + Fonts.size(TextRole.CAPTION) + Theme.MD

        var y = top
        val flipped = Widgets.toggle(
            Box(left.x, y, left.w, rowH), Touch.leftHanded, "Left-handed",
        )
        if (flipped != Touch.leftHanded) {
            Touch.setLeftHanded(flipped)
            Prefs.save()
        }
        y += rowH + Theme.XS

        val toggles = listOf(
            Triple("Mine button", Touch.showMine, { on: Boolean -> Touch.showMine = on }),
            Triple("Pick button", Touch.showPick, { on: Boolean -> Touch.showPick = on }),
            Triple("Jump button", Touch.showJump, { on: Boolean -> Touch.showJump = on }),
            Triple("Chat button", Touch.showChat, { on: Boolean -> Touch.showChat = on }),
        )
        for ((label, value, set) in toggles) {
            val next = Widgets.toggle(Box(left.x, y, left.w, rowH), value, label)
            if (next != value) {
                set(next)
                Prefs.save()
            }
            y += rowH + Theme.XS
        }

        var ry = top
        val sizeValue = ((Touch.scale - 0.75f) / 0.65f).coerceIn(0f, 1f)
        val newSize = Widgets.slider(
            Box(right.x, ry + Fonts.size(TextRole.CAPTION) + Theme.SM, right.w, Theme.px(20f)),
            sizeValue,
            "Control size  ${Math.round(Touch.scale * 100)}%",
        )
        if (Math.abs(newSize - sizeValue) > 0.01f) {
            Touch.scale = (0.75f + newSize * 0.65f).coerceIn(0.75f, 1.4f)
            Prefs.save()
        }
        ry += Fonts.size(TextRole.CAPTION) + Theme.SM + Theme.rowHeight

        val alphaValue = ((Touch.opacity - 0.25f) / 0.7f).coerceIn(0f, 1f)
        val newAlpha = Widgets.slider(
            Box(right.x, ry + Fonts.size(TextRole.CAPTION) + Theme.SM, right.w, Theme.px(20f)),
            alphaValue,
            "Opacity  ${Math.round(Touch.opacity * 100)}%",
        )
        if (Math.abs(newAlpha - alphaValue) > 0.01f) {
            Touch.opacity = (0.25f + newAlpha * 0.7f).coerceIn(0.25f, 0.95f)
            Prefs.save()
        }
        ry += Fonts.size(TextRole.CAPTION) + Theme.SM + Theme.rowHeight

        if (Widgets.button(
                right.x, ry, right.w, Theme.controlH,
                "Reset touch layout", Widgets.Kind.SECONDARY,
            )
        ) {
            Touch.scale = 1f
            Touch.opacity = 0.55f
            Touch.showMine = true
            Touch.showPick = true
            Touch.showJump = true
            Touch.showChat = true
            Touch.setLeftHanded(false)
            Prefs.save()
            S.showMsg("Touch layout reset", 1.5)
        }
        ry += Theme.controlH + Theme.SM

        if (Widgets.button(
                right.x, ry, right.w, Theme.controlH,
                "Test controller", Widgets.Kind.SECONDARY,
            )
        ) {
            PadTest.open = true
        }

        Draw.text(
            "Tap a hotbar slot to select it.",
            right.x, ry + Theme.controlH + Theme.MD, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    private fun drawControls(body: Box) {
        val rows = KeyBinds.actions.keys.toList()
        val perColumn = Math.ceil(rows.size / 2.0).toInt()
        val colW = (body.w - Theme.XL) / 2f
        val rowH = Theme.rowHeight + Theme.XS

        Draw.text(
            if (capture == null) "Click a key to rebind. Bindings apply immediately." else "Press a key, or Esc to cancel.",
            body.x, body.y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        for ((index, action) in rows.withIndex()) {
            val col = index / perColumn
            val row = index % perColumn
            val x = body.x + col * (colW + Theme.XL)
            val y = body.y + Theme.LG + row * rowH
            if (y + rowH > body.bottom) continue

            val box = Box(x, y, colW, Theme.rowHeight)
            val hovered = Widgets.over(box)
            if (hovered) Draw.round(x, y, colW, Theme.rowHeight, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.55f))
            Draw.text(
                labels[action] ?: action, x + Theme.SM, y + Fonts.baseline(Fonts.size(TextRole.BODY), Theme.rowHeight),
                TextRole.BODY, Draw.c(Theme.textMuted),
            )
            val capturing = capture == action
            val keyLabel = if (capturing) "..."
            else KeyBinds.nameFor(KeyBinds.actions.getValue(action)()).uppercase()
            val capW = Fonts.width(keyLabel, TextRole.CAPTION) + Theme.LG
            val capX = x + colW - capW - Theme.SM
            val capY = y + (Theme.rowHeight - (Fonts.size(TextRole.CAPTION) + Theme.SM)) / 2f
            Draw.round(capX, capY, capW, Fonts.size(TextRole.CAPTION) + Theme.SM, Theme.radiusSm, Draw.c(if (capturing) Theme.accent else Theme.surfaceLo))
            Draw.roundOutline(
                capX, capY, capW, Fonts.size(TextRole.CAPTION) + Theme.SM, Theme.radiusSm,
                Draw.c(if (capturing) Theme.accent else Theme.border, 0.9f),
            )
            Draw.textCentered(
                keyLabel, capX, capY + Theme.XS, capW, TextRole.CAPTION,
                Draw.c(if (capturing) Theme.accentInk else Theme.text),
            )
            if (Widgets.clicked(box)) capture = if (capturing) null else action
        }
    }

    private fun drawMouse(body: Box) {
        Draw.text(
            if (actionCapture == null) "Pick a mouse button or a key for each action."
            else "Press a key, or Esc to cancel.",
            body.x, body.y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        val rows = listOf(
            "place" to "Place / use block",
            "break" to "Break block",
            "pick" to "Pick block",
        )
        var y = body.y + Theme.LG + Fonts.size(TextRole.CAPTION)
        val segW = Math.min(Theme.px(430f), body.w * 0.62f)
        for ((action, label) in rows) {
            val bind = ActionBinds.actions.getValue(action)()
            val capturing = actionCapture == action
            val keyCell = when {
                capturing -> "..."
                ActionBinds.isMouse(bind) -> "Key..."
                else -> ActionBinds.label(bind)
            }
            val options = listOf("Left", "Right", "Middle", keyCell)
            val selected = if (ActionBinds.isMouse(bind)) ActionBinds.mouseCode(bind) else 3

            Draw.text(
                label, body.x, y + Fonts.baseline(Fonts.size(TextRole.BODY), Theme.controlH),
                TextRole.BODY, Draw.c(Theme.textMuted),
            )
            val chosen = Widgets.segmented(
                Box(body.x + body.w - segW, y, segW, Theme.controlH), options, selected,
            )
            if (chosen != selected) {
                if (chosen == 3) {
                    actionCapture = action
                } else {
                    ActionBinds.assign(action, ActionBinds.mouseNames[chosen])
                    Prefs.save()
                }
            }
            y += Theme.controlH + Theme.SM
        }

        y += Theme.SM
        Draw.text(
            "Hold to keep breaking or placing. Pick copies the block.",
            body.x, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        if (Widgets.button(
                body.x, body.bottom - Theme.controlH, Theme.px(220f), Theme.controlH,
                "Reset to defaults", Widgets.Kind.SECONDARY,
            )
        ) {
            ActionBinds.resetDefaults()
            actionCapture = null
            Prefs.save()
            S.showMsg("Mouse buttons reset", 1.5)
        }
    }

    private fun drawDisplay(body: Box) {
        var y = body.y + Theme.LG
        Draw.text("Interface scale", body.x, y, TextRole.LABEL, Draw.c(Theme.text))
        y += Fonts.size(TextRole.LABEL) + Theme.SM
        val modes = listOf("auto", "small", "normal", "large")
        val modeLabels = listOf("Auto", "Small", "Normal", "Large")
        val selected = modes.indexOf(Theme.scaleMode).coerceAtLeast(0)
        val chosen = Widgets.segmented(Box(body.x, y, Math.min(Theme.px(420f), body.w), Theme.controlH), modeLabels, selected)
        if (chosen != selected) {
            Theme.setScaleMode(modes[chosen])
            terrablock.client.render.Fonts.clear()
            Prefs.save()
        }
        Draw.text(
            "Scales text, slots and spacing together (${Math.round(Theme.uiScale * 100)}%).",
            body.x, y + Theme.controlH + Theme.SM, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        y += Theme.controlH + Theme.SM + Fonts.size(TextRole.CAPTION) + Theme.XL
        val fullscreen = Raylib.IsWindowFullscreen()
        val wantFullscreen = Widgets.toggle(Box(body.x, y, Math.min(Theme.px(420f), body.w), Theme.rowHeight), fullscreen, "Fullscreen")
        if (wantFullscreen != fullscreen) {
            Raylib.ToggleFullscreen()
            S.showMsg(if (wantFullscreen) "Fullscreen on" else "Windowed", 1.2)
        }

        y += Theme.rowHeight + Theme.SM
        val showFps = Widgets.toggle(Box(body.x, y, Math.min(Theme.px(420f), body.w), Theme.rowHeight), S.debugMode, "Debug readout (F3)")
        if (showFps != S.debugMode) {
            S.debugMode = showFps
            Prefs.save()
        }

        y += Theme.rowHeight + Theme.XL
        Draw.text("Window", body.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        Draw.text("${S.viewWidth} x ${S.viewHeight}", body.x, y + Fonts.size(TextRole.CAPTION) + Theme.XS, TextRole.BODY, Draw.c(Theme.textMuted))

        y += Fonts.size(TextRole.CAPTION) + Fonts.size(TextRole.BODY) + Theme.LG
        Draw.text(
            "Keybinds and other options also live in config.json.",
            body.x, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    /** Routes a key to the rebind capture; returns true when it consumed one. */
    fun keyPressed(key: Int): Boolean {
        val mouseAction = actionCapture
        if (mouseAction != null) {
            if (key == Raylib.KEY_ESCAPE) {
                actionCapture = null
                return true
            }
            val name = KeyBinds.nameFor(key)
            if (KeyBinds.codeFor(name) != null) {
                ActionBinds.assign(mouseAction, name)
                Prefs.save()
                val label = when (mouseAction) {
                    "place" -> "Place / use"
                    "break" -> "Break block"
                    else -> "Pick block"
                }
                S.showMsg("$label -> ${name.uppercase()}", 1.4)
            }
            actionCapture = null
            return true
        }

        val action = capture ?: return false
        if (key == Raylib.KEY_ESCAPE) {
            capture = null
            return true
        }
        KeyBinds.assign(action, key)
        Prefs.save()
        capture = null
        S.showMsg("${labels[action] ?: action} -> ${KeyBinds.nameFor(key).uppercase()}", 1.4)
        return true
    }

    private fun back() {
        S.gameState = GameState.MENU
        MenuUi.showMain()
        Widgets.clearAll()
    }

    /** Escape: leave the rebind capture first, then the screen. */
    fun escape() {
        if (actionCapture != null) {
            actionCapture = null
        } else if (capture != null) {
            capture = null
        } else {
            close()
        }
    }

    /** Settings opened from the pause menu returns to the game instead. */
    var returnToGame = false

    fun openFromGame() {
        returnToGame = true
        enter()
        S.gameState = GameState.SETTINGS
    }

    fun close() {
        if (returnToGame) {
            returnToGame = false
            S.gameState = GameState.PLAYING
            S.paused = true
            Widgets.clearAll()
        } else {
            back()
        }
    }

    /** Accent used for the section headings; kept for symmetry with other screens. */
    val accentColor: Rgb = Theme.info
}
