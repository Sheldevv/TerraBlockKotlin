package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.Cfg
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.data.Rgb
import terrablock.core.network.NetClient
import terrablock.core.systems.Content

/** Title screen, multiplayer join modal and the "Touch Grass" easter egg. */
object MenuUi {

    enum class Sub { MAIN, TOUCH_GRASS, MULTIPLAYER }

    var substate = Sub.MAIN
        private set
    var status = ""
    var onQuit: (() -> Unit)? = null

    private var appeared = 0f
    private var clock = 0.0

    fun showMain() {
        substate = Sub.MAIN
        appeared = 0f
        Widgets.clearAll()
    }

    fun draw(sw: Float, sh: Float) {
        appeared = Math.min(1f, appeared + 0.06f)
        clock += 0.033
        Menus.background(sw, sh)

        if (substate == Sub.TOUCH_GRASS) {
            drawTouchGrass(sw, sh)
            return
        }

        drawTitleBlock(sw, sh)
        if (substate == Sub.MULTIPLAYER) {
            drawMultiplayerModal(sw, sh)
        } else {
            drawButtons(sw, sh)
        }
        drawBottomBar(sw, sh)
    }

    private fun drawTitleBlock(sw: Float, sh: Float) {
        val left = Math.max(sw * 0.10f, Theme.XXL * 2)
        // A phone needs the room for bigger buttons, so the title moves up.
        val top = if (terrablock.client.input.Touch.enabled) sh * 0.13f else sh * 0.24f
        val ease = appeared * appeared

        // Kicker + title with an accent rule under it.
        Draw.text("SANDBOX SURVIVAL", left + 2f, top + ease * -6f, TextRole.CAPTION, Draw.c(Theme.textDim))
        val title = "TERRABLOCK"
        Draw.text(title, left, top + Theme.LG + (1f - ease) * 10f, TextRole.DISPLAY, Draw.c(Theme.text))
        val titleW = Fonts.width(title, TextRole.DISPLAY)
        Draw.round(left + 2f, top + Theme.LG + Fonts.size(TextRole.DISPLAY) + Theme.SM, titleW * 0.42f * ease, Theme.px(3f), 2f, Draw.c(Theme.accent))
        Draw.text(
            "a sandbox that keeps growing",
            left + 2f, top + Theme.LG + Fonts.size(TextRole.DISPLAY) + Theme.MD + Theme.XS,
            TextRole.CAPTION, Draw.c(Theme.textMuted),
        )

        // Wireframe blocks drift over the right half, well behind the buttons.
        val bob = Math.sin(clock * 0.6).toFloat()
        Menus.isoCube(sw * 0.74f, sh * 0.30f + bob * Theme.px(4f), Theme.px(62f), 0.16f)
        Menus.isoCube(sw * 0.88f, sh * 0.49f - bob * Theme.px(3f), Theme.px(34f), 0.12f, Theme.gold)
        Menus.isoCube(sw * 0.66f, sh * 0.57f + bob * Theme.px(2f), Theme.px(22f), 0.10f)
        Menus.isoCube(sw * 0.81f, sh * 0.15f, Theme.px(16f), 0.14f, Theme.info)
    }

    private fun drawButtons(sw: Float, sh: Float) {
        val left = Math.max(sw * 0.10f, Theme.XXL * 2)
        val bw = Theme.px(340f)
        // Bigger rows for a thumb, with the whole column still on screen.
        val touch = terrablock.client.input.Touch.enabled
        val bh = Theme.controlH + if (touch) 0f else Theme.px(6f)
        val gap = if (touch) Theme.XS else Theme.SM
        val by = if (touch) sh * 0.38f else sh * 0.50f
        val mods = Content.entries.size

        if (Widgets.button(left, by, bw, bh, "Single Player", Widgets.Kind.PRIMARY)) {
            S.gameState = GameState.WORLD_SELECT
            WorldSelectUi.enter()
            Widgets.clearAll()
        }
        if (Widgets.button(left, by + (bh + gap), bw, bh, "Multiplayer")) {
            substate = Sub.MULTIPLAYER
            Widgets.setField("host", "127.0.0.1")
            Widgets.setField("port", "22120")
            Widgets.setField("name", "Player")
            status = ""
            Widgets.focusReset()
        }
        if (Widgets.button(
                left, by + (bh + gap) * 2, bw, bh,
                if (mods > 0) "Mods & Packs  ($mods)" else "Mods & Packs",
            )
        ) {
            S.gameState = GameState.MODS
            ModsUi.enter()
            Widgets.clearAll()
        }
        if (Widgets.button(left, by + (bh + gap) * 3, bw, bh, "Settings", Widgets.Kind.SECONDARY, hint = "")) {
            S.gameState = GameState.SETTINGS
            SettingsUi.enter()
            Widgets.clearAll()
        }
        if (Widgets.button(left, by + (bh + gap) * 4, bw, bh * 0.8f, "Touch Grass", Widgets.Kind.GHOST)) {
            substate = Sub.TOUCH_GRASS
        }
    }

    private fun drawBottomBar(sw: Float, sh: Float) {
        val y = sh - Theme.XXL
        Draw.rect(0f, y - Theme.SM, sw, 1f, Draw.c(Theme.border, 0.45f))
        val seedCount = S.blockDefs.size
        Draw.text(
            "v0.4.1  -  $seedCount blocks  -  ${Content.entries.size} packs",
            Theme.XXL, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.textRight(
            if (terrablock.client.input.Touch.enabled) "tap to choose" else "TAB / ARROWS select   ENTER play",
            Theme.XXL, y, sw - Theme.XXL * 2, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    private fun drawMultiplayerModal(sw: Float, sh: Float) {
        val pw = Theme.px(540f)
        val ph = Theme.px(430f)
        val content = Layout.modal(sw, sh, pw, ph, "Join server")
        val fieldW = content.w
        var y = content.y + Theme.XS

        Draw.text("Server address", content.x, y, TextRole.CAPTION, Draw.c(Theme.textMuted))
        val host = Widgets.textField("host", content.x, y + Fonts.size(TextRole.CAPTION) + Theme.XS, fieldW, Theme.controlH, "127.0.0.1")

        y += Theme.controlH + Fonts.size(TextRole.CAPTION) + Theme.LG
        Draw.text("Port", content.x, y, TextRole.CAPTION, Draw.c(Theme.textMuted))
        val port = Widgets.textField("port", content.x, y + Fonts.size(TextRole.CAPTION) + Theme.XS, fieldW, Theme.controlH, "22120")

        y += Theme.controlH + Fonts.size(TextRole.CAPTION) + Theme.LG
        Draw.text("Player name", content.x, y, TextRole.CAPTION, Draw.c(Theme.textMuted))
        val name = Widgets.textField("name", content.x, y + Fonts.size(TextRole.CAPTION) + Theme.XS, fieldW, Theme.controlH, "Player")

        y += Theme.controlH + Fonts.size(TextRole.CAPTION) + Theme.LG
        if (NetClient.status.isNotEmpty()) status = NetClient.status
        if (status.isNotEmpty()) {
            val good = NetClient.connected
            Draw.text(status, content.x, y, TextRole.CAPTION, Draw.c(if (good) Theme.accent else Theme.danger))
        }

        val footerY = content.bottom - Theme.controlH
        if (Widgets.button(content.x, footerY, Theme.px(130f), Theme.controlH, "Back", Widgets.Kind.GHOST)) {
            if (NetClient.active) NetClient.disconnect()
            substate = Sub.MAIN
            Widgets.clearAll()
        }
        if (Layout.closeTapped() || Layout.outsideTapped()) {
            if (NetClient.active) NetClient.disconnect()
            substate = Sub.MAIN
            Widgets.clearAll()
            return
        }
        if (Widgets.button(
                content.right - Theme.px(150f), footerY, Theme.px(150f), Theme.controlH,
                if (NetClient.connected) "Disconnect" else "Join server",
                Widgets.Kind.PRIMARY,
            )
        ) {
            if (NetClient.connected) {
                NetClient.disconnect()
                status = "Disconnected"
            } else {
                val (ok, error) = NetClient.connect(host, port.toIntOrNull() ?: 22120, name)
                status = if (ok) "Connecting..." else (error ?: "Could not connect")
                if (ok) {
                    S.gameState = GameState.PLAYING
                    S.inventoryOpen = false
                    S.stationOpen = false
                    S.paused = false
                    substate = Sub.MAIN
                    Widgets.clearAll()
                }
            }
        }
    }

    private fun drawTouchGrass(sw: Float, sh: Float) {
        Draw.verticalGradient(0f, 0f, sw, sh, Rgb(0.055f, 0.145f, 0.086f), 1f, Rgb(0.016f, 0.055f, 0.039f), 1f, 20)
        for (i in 1..90) {
            val x = ((i * 137) % sw.toInt()).toFloat()
            val y = sh * 0.55f + ((i * 53) % (sh * 0.45f).toInt()).toFloat()
            val h = 10f + (i % 4) * 6f
            Draw.rect(x, y - h, 3f, h, Draw.c(Rgb(0.16f, 0.44f, 0.22f), 0.5f))
        }

        val cardW = Theme.px(560f)
        val cardH = Theme.px(300f)
        val box = Layout.centered(sw, sh, cardW, cardH)
        Layout.panel(box, "", "", Theme.accent)
        val cx = box.cx
        Draw.textCentered("TOUCH GRASS", box.x, box.y + Theme.XXL, cardW, TextRole.HEADING, Draw.c(Theme.accent))
        val lines = listOf(
            "You chose the fourth option.",
            "",
            "Step outside. Feel the sun. Pet a dog.",
            "The blocks will still be here when you get back.",
        )
        for ((index, line) in lines.withIndex()) {
            Draw.textCentered(
                line, box.x, box.y + Theme.XXL + Theme.px(46f) + index * (Fonts.size(TextRole.BODY) + Theme.SM),
                cardW, TextRole.BODY, Draw.c(Theme.textMuted),
            )
        }
        val by = box.bottom - Theme.XXL - Theme.controlH
        if (Widgets.button(cx - Theme.px(210f), by, Theme.px(200f), Theme.controlH, "Quit Game", Widgets.Kind.DANGER)) {
            onQuit?.invoke()
        }
        if (Widgets.button(cx + Theme.px(10f), by, Theme.px(200f), Theme.controlH, "Back to Menu", Widgets.Kind.PRIMARY)) {
            substate = Sub.MAIN
        }
    }

    /** Escape inside the menu/substate screens. Returns true when handled. */
    fun keyPressed(key: Int): Boolean {
        if (key == Raylib.KEY_ESCAPE) {
            when (substate) {
                Sub.MULTIPLAYER -> {
                    if (NetClient.active) NetClient.disconnect()
                    substate = Sub.MAIN
                    Widgets.clearAll()
                    return true
                }

                Sub.TOUCH_GRASS -> {
                    substate = Sub.MAIN
                    return true
                }

                Sub.MAIN -> Unit
            }
        }
        return false
    }
}
