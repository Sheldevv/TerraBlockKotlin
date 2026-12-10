package terrablock.client

import com.raylib.Raylib
import terrablock.client.input.KeyBinds
import terrablock.client.input.ActionBinds
import terrablock.client.input.Touch
import terrablock.client.render.ChatOverlay
import terrablock.client.render.Draw
import terrablock.client.render.Hud
import terrablock.client.render.MobileHud
import terrablock.client.render.Icons
import terrablock.client.render.WorldRenderer
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.client.ui.BoardEditor
import terrablock.client.ui.HelpOverlay
import terrablock.client.ui.InventoryUi
import terrablock.client.ui.Layout
import terrablock.client.ui.MenuUi
import terrablock.client.ui.ModsUi
import terrablock.client.ui.ProgramEditor
import terrablock.client.ui.SettingsUi
import terrablock.client.ui.SlotUi
import terrablock.client.ui.StationUi
import terrablock.client.ui.Widgets
import terrablock.client.ui.WrenchUi
import terrablock.client.ui.WorldCreateUi
import terrablock.client.ui.WorldSelectUi
import terrablock.core.Cfg
import terrablock.core.ClientHooks
import terrablock.core.GameDirs
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.data.Rgb
import terrablock.core.entities.PlayerSystem
import terrablock.core.network.NetClient
import terrablock.core.systems.Commands
import terrablock.core.systems.Content
import terrablock.core.systems.Logic
import terrablock.core.systems.Mining
import terrablock.core.systems.Registry
import terrablock.core.systems.SaveGame
import terrablock.core.systems.Ticks
import terrablock.core.systems.Water
import terrablock.core.world.Chunks

/**
 * The game shell: state machine, update order, rendering order and input
 * routing. Mirrors `main.lua`, which keeps the port easy to compare.
 */
object Game {

    private val controls = terrablock.core.entities.Controls()

    var quitRequested = false
        private set

    fun init() {
        Icons.init()
        terrablock.client.render.Fonts.init()
        KeyBinds.load(GameDirs.configFile)
        Prefs.load()
        // The host installs its touch screen before this point; this only reads it.
        Touch.reload()

        S.player = PlayerSystem.createPlayer()
        // Mod order: core mods pre-init -> packs -> core mods init -> vanilla tags.
        // Packs and mods write the same tables, so either can override the other.
        terrablock.core.modapi.ModLoader.prepare()
        Content.loadAll()
        terrablock.core.modapi.ModLoader.init()
        Registry.seedVanilla()
        PlayerSystem.contentLoaded()
        terrablock.client.modapi.ClientMods.init()

        // Block menus: a definition says `menu = "board"` and the client decides
        // what that screen is. Mods register their own names the same way.
        ClientHooks.menus["board"] = { block ->
            terrablock.core.systems.Logic.onPlace(block.x, block.y, block.type)
            terrablock.core.systems.Logic.get(block.x, block.y)?.let { BoardEditor.openFor(it) }
            true
        }
        ClientHooks.menus["program"] = { block ->
            terrablock.core.systems.Logic.onPlace(block.x, block.y, block.type)
            terrablock.core.systems.Logic.get(block.x, block.y)?.let { ProgramEditor.openFor(it) }
            true
        }

        Ticks.register { Mining.updateFallingBlocks() }
        Ticks.register { Water.tick() }

        PlayerSystem.pointer = object : PlayerSystem.PointProvider {
            override fun x(): Double = Raylib.GetMouseX() - S.viewWidth / 2.0
            override fun y(): Double = Raylib.GetMouseY() - S.viewHeight / 2.0
        }

        MenuUi.onQuit = { requestQuit() }

        ClientHooks.openBoardEditor = { cell -> BoardEditor.openFor(cell) }
        ClientHooks.openProgramEditor = { cell -> ProgramEditor.openFor(cell) }
        ClientHooks.setStationTab = { tab -> StationUi.activeTab = tab }
        ClientHooks.requestQuitToMenu = {
            NetClient.disconnect()
            S.gameState = GameState.MENU
            S.paused = false
            MenuUi.showMain()
            Widgets.clearAll()
        }

        Chunks.editListener = { x, y, background, type ->
            if (NetClient.connected && !NetClient.applyingRemote) {
                NetClient.blockEdit(x, y, background, type)
            }
        }

        S.gameState = GameState.MENU
        S.showMsg("TerraBlock ${Cfg.windowTitle}", 2.0)
    }

    fun shutdown() {
        NetClient.disconnect()
        Icons.shutdown()
    }

    // ---------------------------------------------------------------- update --
    fun update(dt: Double) {
        NetClient.update(dt)
        Ticks.update(dt)
        terrablock.client.input.Gamepad.poll()
        terrablock.client.input.InputRouter.update()
        Touch.update(dt)
        padInput()

        if (S.gameState != GameState.PLAYING) return
        if (S.paused) return

        S.timeOfDay = (S.timeOfDay + dt / Cfg.dayLength) % 1.0
        S.messageTimer = Math.max(0.0, S.messageTimer - dt)

        PlayerSystem.updateBloodMoon()

        val uiOpen = S.inventoryOpen || S.stationOpen || BoardEditor.isOpen() ||
            ProgramEditor.isOpen() || NetClient.chatOpen || helpOpen

        when (terrablock.client.input.InputRouter.mode) {
            terrablock.core.InputMode.TOUCH -> touchHud()
            terrablock.core.InputMode.GAMEPAD -> {
                padHud()
                terrablock.client.input.Gamepad.updateAim(dt)
            }

            terrablock.core.InputMode.KEYBOARD -> Unit
        }

        if (!uiOpen) {
            fillControls()
            PlayerSystem.updatePlayer(dt, controls)
        }

        val player = S.player
        if (player != null) {
            val follow = Math.min(1.0, 9 * dt)
            S.camera.x += (player.x + player.w / 2 - S.camera.x) * follow
            S.camera.y += (player.y + player.h / 2 - S.camera.y) * follow
        }

        Chunks.updateStreaming()
        terrablock.core.entities.Drops.updateDrops(dt)
        terrablock.core.entities.Drops.updateParts(dt)
        terrablock.core.entities.Drops.updateDamageNumbers(dt)
        if (!NetClient.connected) terrablock.core.entities.Enemies.updateEnemies(dt)
        terrablock.core.systems.Tnt.updateTnt(dt)

        // Alt+drag with the wrench: one configure step for every block in the box.
        if (!uiOpen) WrenchUi.update()

        if (!uiOpen && !WrenchUi.isActive()) {
            when (terrablock.client.input.InputRouter.mode) {
                terrablock.core.InputMode.TOUCH -> touchBlockActions(dt)
                terrablock.core.InputMode.GAMEPAD -> padBlockActions(dt)
                terrablock.core.InputMode.KEYBOARD -> {
                    S.blockActionTimer -= dt
                    worldMouseActions()
                }
            }
        }
    }

    /** Mouse-driven break and place; a touch screen uses [touchBlockActions]. */
    private fun worldMouseActions() {
        if (S.blockActionTimer > 0) return
        val mx = Raylib.GetMouseX().toDouble()
        val my = Raylib.GetMouseY().toDouble()
        if (ActionBinds.placeHeld()) {
            Mining.blockAction(mx, my, 1)
            S.blockActionTimer = 0.12
        } else if (ActionBinds.breakHeld()) {
            Mining.blockAction(mx, my, 2)
            S.blockActionTimer = 0.045
        } else {
            S.miningProgress = 0.0
            S.miningTarget = null
        }
    }

    /**
     * Touch break and place: the USE and MINE rings act at the aim point, and a
     * tap on the world uses the held item once.
     */
    private fun touchBlockActions(dt: Double) {
        S.blockActionTimer -= dt
        if (S.blockActionTimer > 0) return
        val ax = Touch.aimX.toDouble()
        val ay = Touch.aimY.toDouble()
        when {
            Touch.held("mine") -> {
                Mining.blockAction(ax, ay, 2)
                S.blockActionTimer = 0.045
            }

            Touch.held("use") -> {
                Mining.blockAction(ax, ay, 1)
                S.blockActionTimer = 0.12
            }

            else -> {
                val tap = Touch.takeAimTap()
                if (tap != null) {
                    Mining.blockAction(tap.first.toDouble(), tap.second.toDouble(), 1)
                    S.blockActionTimer = 0.12
                } else {
                    S.miningProgress = 0.0
                    S.miningTarget = null
                }
            }
        }
    }

    /** The four round buttons of the touch HUD. */
    private fun touchHud() {
        if (S.gameState != GameState.PLAYING) return
        // takePressed, not pressed: one tap must not act twice in one frame.
        if (Touch.takePressed("pause")) {
            S.paused = true
            confirmQuit = false
            Widgets.focusReset()
        }
        if (Touch.takePressed("bag")) toggleInventory()
        if (Touch.takePressed("craft")) openStations()
        if (Touch.takePressed("chat")) openChat()
        if (Touch.takePressed("jump") || Touch.jumpPushed()) {
            PlayerSystem.jumpOrDrop(terrablock.core.entities.Controls())
        }
        if (Touch.takePressed("pick")) {
            Mining.blockAction(Touch.aimX.toDouble(), Touch.aimY.toDouble(), 3)
        }
    }

    // ------------------------------------------------------------- gamepad --
    /**
     * Pad input that must also work in menus and while paused, so a controller
     * player can start, pause and walk a panel without reaching for the mouse.
     */
    private fun padInput() {
        if (terrablock.client.input.InputRouter.mode != terrablock.core.InputMode.GAMEPAD) return
        val g = terrablock.client.input.Gamepad

        if (terrablock.client.ui.PadTest.open) {
            if (g.pressed(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_RIGHT)) terrablock.client.ui.PadTest.open = false
            return
        }

        if (g.pressed(Raylib.GAMEPAD_BUTTON_MIDDLE_RIGHT)) {
            if (S.gameState == GameState.PLAYING) {
                S.paused = !S.paused
                if (S.paused) {
                    confirmQuit = false
                    Widgets.focusReset()
                }
            }
            return
        }

        val menu = S.gameState != GameState.PLAYING || S.paused || helpOpen ||
            S.inventoryOpen || S.stationOpen || NetClient.chatOpen || Commands.open
        if (menu) {
            // Panels already walk with the arrow keys and act on Enter, so the
            // pad only has to press them.
            when {
                g.pressed(Raylib.GAMEPAD_BUTTON_LEFT_FACE_UP) -> keyPressed(Raylib.KEY_UP)
                g.pressed(Raylib.GAMEPAD_BUTTON_LEFT_FACE_DOWN) -> keyPressed(Raylib.KEY_DOWN)
                g.pressed(Raylib.GAMEPAD_BUTTON_LEFT_FACE_LEFT) -> keyPressed(Raylib.KEY_LEFT)
                g.pressed(Raylib.GAMEPAD_BUTTON_LEFT_FACE_RIGHT) -> keyPressed(Raylib.KEY_RIGHT)
            }
            if (g.pressed(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_DOWN)) keyPressed(Raylib.KEY_ENTER)
            if (g.pressed(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_RIGHT)) keyPressed(Raylib.KEY_ESCAPE)
            return
        }
        if (g.pressed(Raylib.GAMEPAD_BUTTON_MIDDLE_LEFT)) toggleInventory()
    }

    /** In the world: jump with A, and step the hotbar with the bumpers. */
    private fun padHud() {
        if (S.gameState != GameState.PLAYING) return
        val g = terrablock.client.input.Gamepad
        if (g.pressed(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_DOWN) ||
            g.pressed(Raylib.GAMEPAD_BUTTON_LEFT_FACE_UP)
        ) {
            PlayerSystem.jumpOrDrop(terrablock.core.entities.Controls())
        }
        if (g.pressed(Raylib.GAMEPAD_BUTTON_RIGHT_TRIGGER_1)) hotbarStep(1)
        if (g.pressed(Raylib.GAMEPAD_BUTTON_LEFT_TRIGGER_1)) hotbarStep(-1)
    }

    /** Use, mine and pick, at the pad crosshair instead of the mouse pointer. */
    private fun padBlockActions(dt: Double) {
        S.blockActionTimer -= dt
        if (S.blockActionTimer > 0) return
        val g = terrablock.client.input.Gamepad
        val ax = g.aimX.toDouble()
        val ay = g.aimY.toDouble()
        when {
            g.trigger(right = true) || g.down(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_LEFT) -> {
                Mining.blockAction(ax, ay, 1)
                S.blockActionTimer = 0.12
            }

            g.trigger(right = false) || g.down(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_UP) -> {
                Mining.blockAction(ax, ay, 2)
                S.blockActionTimer = 0.045
            }

            g.pressed(Raylib.GAMEPAD_BUTTON_RIGHT_FACE_RIGHT) -> Mining.blockAction(ax, ay, 3)

            else -> {
                S.miningProgress = 0.0
                S.miningTarget = null
            }
        }
    }

    private fun hotbarStep(step: Int) {
        val inv = S.plr().inv
        inv.hot = ((inv.hot - 1 + step) % 10 + 10) % 10 + 1
    }

    private fun toggleInventory() {
        if (S.stationOpen) {
            S.returnHeldStack()
            S.stationOpen = false
            return
        }
        if (S.inventoryOpen) S.returnHeldStack()
        S.inventoryOpen = !S.inventoryOpen
    }

    private fun openStations() {
        if (S.stationOpen) {
            S.returnHeldStack()
            S.stationOpen = false
            return
        }
        val stations = StationUi.detectStations()
        if (!stations.craft && !stations.furnace && !stations.chest) {
            S.showMsg("No station nearby  (Workbench / Furnace / Chest / Anvil)", 2.0)
            return
        }
        S.stationOpen = true
        S.stationContext = terrablock.core.StationContext(stations.furnaceKey, stations.chestKey)
        StationUi.activeTab = when {
            stations.craft -> 1
            stations.furnace -> 2
            else -> 3
        }
        S.inventoryOpen = false
    }

    private fun openChat() {
        if (!NetClient.openChat()) S.showMsg("Join a server to use chat", 1.5)
    }

    private fun fillControls() {
        controls.left = Raylib.IsKeyDown(KeyBinds.left) || Raylib.IsKeyDown(Raylib.KEY_LEFT)
        controls.right = Raylib.IsKeyDown(KeyBinds.right) || Raylib.IsKeyDown(Raylib.KEY_RIGHT)
        controls.up = Raylib.IsKeyDown(KeyBinds.up) || Raylib.IsKeyDown(Raylib.KEY_UP)
        controls.down = Raylib.IsKeyDown(KeyBinds.down) || Raylib.IsKeyDown(Raylib.KEY_DOWN)
        Touch.applyStick(controls)
        applyPadStick()
    }

    /** The left stick and the D-pad walk; the stick is analog, so it has a dead zone. */
    private fun applyPadStick() {
        if (terrablock.client.input.InputRouter.mode != terrablock.core.InputMode.GAMEPAD) return
        val g = terrablock.client.input.Gamepad
        val ax = g.axis(Raylib.GAMEPAD_AXIS_LEFT_X)
        val ay = g.axis(Raylib.GAMEPAD_AXIS_LEFT_Y)
        if (ax > 0.35f || g.down(Raylib.GAMEPAD_BUTTON_LEFT_FACE_RIGHT)) controls.right = true
        if (ax < -0.35f || g.down(Raylib.GAMEPAD_BUTTON_LEFT_FACE_LEFT)) controls.left = true
        if (ay > 0.5f || g.down(Raylib.GAMEPAD_BUTTON_LEFT_FACE_DOWN)) controls.down = true
        if (ay < -0.5f || g.down(Raylib.GAMEPAD_BUTTON_LEFT_FACE_UP)) controls.up = true
    }

    // ------------------------------------------------------------------ draw --
    fun draw() {
        val sw = S.viewWidth.toFloat()
        val sh = S.viewHeight.toFloat()
        val mx = Raylib.GetMouseX()
        val my = Raylib.GetMouseY()

        terrablock.client.render.Theme.update(sw, sh)
        Widgets.beginFrame(mx, my)

        when (S.gameState) {
            GameState.MENU -> MenuUi.draw(sw, sh)
            GameState.WORLD_SELECT -> WorldSelectUi.draw(sw, sh)
            GameState.WORLD_CREATE -> WorldCreateUi.draw(sw, sh)
            GameState.MODS -> ModsUi.draw(sw, sh)
            GameState.SETTINGS -> SettingsUi.draw(sw, sh)
            GameState.PLAYING -> drawPlaying(sw, sh)
        }

        if (terrablock.client.ui.PadTest.open) terrablock.client.ui.PadTest.draw(sw, sh)

        // Only the keyboard shows the mouse arrow; a finger or a stick is its own pointer.
        if (terrablock.client.input.InputRouter.mode == terrablock.core.InputMode.KEYBOARD) {
            Icons.drawCursor(mx, my)
        }
        Widgets.endFrame()
        Touch.endFrame()
    }

    private fun drawPlaying(sw: Float, sh: Float) {
        if (BoardEditor.isOpen()) {
            BoardEditor.draw(sw, sh)
            return
        }
        if (ProgramEditor.isOpen()) {
            ProgramEditor.draw(sw, sh)
            return
        }

        WorldRenderer.draw(sw, sh)
        WrenchUi.draw(sw, sh)
        Hud.draw(sw, sh)
        MobileHud.draw(sw, sh)
        terrablock.client.render.PadHud.draw(sw, sh)
        terrablock.client.modapi.ClientMods.drawHud(sw, sh)
        if (S.stationOpen) StationUi.draw(sw, sh)
        if (S.inventoryOpen) InventoryUi.draw(sw, sh)
        Hud.drawTooltip()

        drawCommands(sw, sh)

        if (pausedGuard) drawPauseCard(sw, sh)
        if (helpOpen) HelpOverlay.draw(sw, sh)

        Icons.drawHeldStack()
        ChatOverlay.draw(sw, sh)
        Hud.multiplayerBadge(sw, sh)
    }

    // ------------------------------------------------------------------ pause --
    /** F1 cheat sheet. */
    var helpOpen = false

    private var confirmQuit = false

    private val pausedGuard: Boolean get() = S.paused

    private fun drawPauseCard(sw: Float, sh: Float) {
        Draw.rect(0f, 0f, sw, sh, Draw.c(0f, 0f, 0f, 0.55f))
        val pw = Theme.px(420f)
        // A thumb needs taller rows than a mouse pointer does.
        val touch = Touch.enabled
        val bh = Theme.controlH
        val ph = Theme.px(150f) + bh * 4 + Theme.px(40f)
        val content = Layout.panel(Layout.centered(sw, sh, pw, ph), "Paused", if (NetClient.connected) "server world" else "single player")

        val bw = content.w
        var y = content.y
        if (Widgets.button(content.x, y, bw, bh, "Resume", Widgets.Kind.PRIMARY, hint = "Esc")) {
            S.paused = false
        }
        y += bh + Theme.SM
        if (Widgets.button(content.x, y, bw, bh, "Settings")) {
            SettingsUi.openFromGame()
        }
        y += bh + Theme.SM
        if (Widgets.button(content.x, y, bw, bh, "Save world", enabled = !NetClient.connected, hint = "F5")) {
            saveWorld()
        }
        y += bh + Theme.SM
        if (Widgets.button(content.x, y, bw, bh, "Quit to title", Widgets.Kind.DANGER)) {
            confirmQuit = true
        }

        // A phone closes the pause card with the ✕ or a tap on the dimmed world.
        if (!confirmQuit && (Layout.closeTapped() || Layout.outsideTapped())) {
            S.paused = false
        }

        val statsY = content.bottom - Theme.px(26f)
        Draw.rect(content.x, statsY - Theme.SM, content.w, 1f, Draw.c(Theme.border, 0.7f))
        Draw.text(
            "seed ${S.currentSeed}  -  ${if (S.creativeMode) "creative" else "survival"}",
            content.x, statsY, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.textRight(
            when {
                NetClient.connected -> "progress is saved by the host"
                touch -> ""
                else -> "changes save with F5"
            },
            content.x, statsY, content.w, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        if (confirmQuit && Layout.closeTapped()) confirmQuit = false

        if (confirmQuit) {
            val card = Layout.modal(sw, sh, Theme.px(440f), Theme.px(210f), "Quit to title", Theme.danger)
            Layout.paragraph("Leave this world and go back to the title screen? Unsaved changes are lost.", card)
            if (Widgets.button(card.x, card.bottom - Theme.controlH, Theme.px(140f), Theme.controlH, "Stay", Widgets.Kind.GHOST)) {
                confirmQuit = false
            }
            if (Widgets.button(
                    card.right - Theme.px(150f), card.bottom - Theme.controlH, Theme.px(150f), Theme.controlH,
                    "Quit", Widgets.Kind.DANGER,
                )
            ) {
                confirmQuit = false
                S.paused = false
                S.returnHeldStack()
                S.inventoryOpen = false
                S.stationOpen = false
                NetClient.disconnect()
                S.gameState = GameState.MENU
                MenuUi.showMain()
                Widgets.clearAll()
            }
        }
    }

    private fun drawCommands(sw: Float, sh: Float) {
        if (!Commands.open && Commands.log.isEmpty()) return
        val lh = Draw.LINE.toFloat()
        val baseY = sh - 200f
        for ((index, entry) in Commands.log.withIndex()) {
            val width = Draw.textWidth(entry.text, Draw.FONT) + 12f
            Draw.rect(12f, baseY + index * lh, width, lh, Draw.c(0f, 0f, 0f, 0.55f))
            Draw.text(entry.text, 18f, baseY + index * lh + 2f, Draw.FONT, Draw.c(entry.color))
        }
        if (Commands.open) {
            val y = baseY + Commands.log.size * lh + 4f
            Draw.rect(12f, y, sw - 24f, lh + 4f, Draw.c(0f, 0f, 0f, 0.7f))
            Draw.text("> ${Commands.text}_", 18f, y + 4f, Draw.FONT, Draw.shade(1f))
        }
    }

    // ----------------------------------------------------------------- input --
    fun textInput(text: String) {
        if (NetClient.chatOpen) {
            NetClient.chatTextInput(text)
            return
        }
        if (ProgramEditor.isOpen()) {
            ProgramEditor.textInput(text)
            return
        }
        if (Commands.open) {
            if (Commands.skipNextText) {
                Commands.skipNextText = false
                return
            }
            Commands.handleTextInput(text)
            return
        }
        Widgets.textInput(text)
    }

    /** [button] uses Raylib numbering: 0 left, 1 right, 2 middle. */
    fun mousePressed(x: Int, y: Int, button: Int) {
        if (ProgramEditor.isOpen()) {
            ProgramEditor.mousePressed(x.toFloat(), y.toFloat(), button + 1)
            return
        }
        val loveButton = button + 1

        if (BoardEditor.isOpen()) {
            BoardEditor.mousePressed(x.toFloat(), y.toFloat(), loveButton)
            return
        }

        if (S.gameState != GameState.PLAYING) {
            Widgets.mousePressed(x, y, button)
            return
        }
        if (S.paused || Commands.open || NetClient.chatOpen) {
            Widgets.mousePressed(x, y, button)
            return
        }

        Widgets.mousePressed(x, y, button)

        // A thumb on a touch control must not also mine the block behind it.
        if (MobileHud.shown() && Touch.blocksWorld(x.toFloat(), y.toFloat())) return

        if (S.stationOpen) {
            if (tapOutsidePanel(x, y)) return
            StationUi.mousePressed(x.toFloat(), y.toFloat(), loveButton)
            return
        }
        if (S.inventoryOpen) {
            if (tapOutsidePanel(x, y)) return
            InventoryUi.mousePressed(x.toFloat(), y.toFloat(), loveButton)
            return
        }
        // Clicking the hotbar selects that slot instead of acting on the world.
        if (loveButton == 1) {
            val slot = Hud.hotbarSlotAt(x.toFloat(), y.toFloat())
            if (slot != null) {
                S.plr().inv.hot = slot
                return
            }
        }
        if (loveButton == 1 && WrenchUi.altDown() && WrenchUi.begin(x, y)) {
            // Started an Alt+drag selection; the release applies it.
            return
        }
        if (loveButton in 1..3) {
            val action = ActionBinds.actionForMouse(button)
            if (action != 0) {
                Mining.blockAction(x.toDouble(), y.toDouble(), action)
                S.blockActionTimer = 0.12
            }
        }
    }

    /**
     * On a touch screen a tap outside the open bag throws what the hand carries
     * on the ground, like Q does on a keyboard. Returns true when it did.
     */
    private fun tapOutsidePanel(x: Int, y: Int): Boolean {
        if (!Touch.enabled) return false
        if (S.heldStack == null) return false
        val panel = Layout.panelBox() ?: return false
        if (panel.inside(x.toFloat(), y.toFloat())) return false
        // The tap is spent: the panel stays open, the stack lands on the ground.
        Widgets.consumeClick()
        dropCarriedOrSelected()
        return true
    }

    /**
     * Drop what the hand carries, or the selected hotbar stack, on the ground.
     * One key (Q), one tap outside the bag: the same rule on every device.
     */
    private fun dropCarriedOrSelected() {
        val held = S.heldStack
        if (held != null) {
            S.heldStack = null
            spawnDrop(held.id, held.count)
            return
        }
        val inv = S.plr().inv
        val stack = inv[inv.hot]
        if (stack == null) {
            S.showMsg("Nothing to drop", 1.0)
            return
        }
        inv[inv.hot] = null
        spawnDrop(stack.id, stack.count)
    }

    private fun spawnDrop(id: String, count: Int) {
        val player = S.player ?: return
        val grid = Cfg.GRID
        val tx = Math.floor((player.x + player.w / 2) / grid).toInt()
        val ty = Math.floor((player.y + player.h / 2) / grid).toInt()
        terrablock.core.entities.Drops.spawnDrop(tx, ty, id, count)
        S.showMsg("Dropped ${S.displayName(id)}" + if (count > 1) " x$count" else "", 1.2)
    }

    fun mouseMoved(x: Int, y: Int) {
        Widgets.mouseMoved(x, y)
        if (ProgramEditor.isOpen()) {
            ProgramEditor.mouseMoved(x.toFloat(), y.toFloat(), Raylib.IsMouseButtonDown(0))
            return
        }
        if (BoardEditor.isOpen()) {
            BoardEditor.mouseMoved(
                x.toFloat(), y.toFloat(),
                Raylib.IsMouseButtonDown(0), Raylib.IsMouseButtonDown(1),
            )
        }
    }

    fun wheel(delta: Double) {
        if (delta == 0.0) return
        Widgets.wheel(if (delta > 0) 1 else -1)
        if (BoardEditor.isOpen()) {
            BoardEditor.wheel(if (delta > 0) 1 else -1)
            return
        }
        if (ProgramEditor.isOpen()) return
        if (S.gameState != GameState.PLAYING) return
        if (NetClient.chatOpen) {
            val width = S.viewWidth - 48
            val historyLines = ChatOverlay.lineCount(width.toFloat())
            val lineHeight = Draw.LINE
            val visible = Math.max(1, (S.viewHeight - 188) / lineHeight)
            NetClient.chatScrollBy(if (delta > 0) 3 else -3, visible, historyLines)
            return
        }
        if (Commands.open || S.paused) return
        if (S.stationOpen) {
            StationUi.mouseWheel(if (delta > 0) 1 else -1)
            return
        }
        if (S.inventoryOpen) return
        val inv = S.plr().inv
        inv.hot += if (delta > 0) -1 else 1
        if (inv.hot < 1) inv.hot = 10
        if (inv.hot > 10) inv.hot = 1
    }

    fun keyPressed(key: Int) {
        // The controller check owns every key while it is open.
        if (terrablock.client.ui.PadTest.open) {
            if (key == Raylib.KEY_ESCAPE) terrablock.client.ui.PadTest.open = false
            return
        }
        // Client mods see keys before the game bindings and may claim them.
        if (S.gameState == GameState.PLAYING && terrablock.client.modapi.ClientMods.handleKey(key)) return
        if (S.gameState != GameState.PLAYING) {
            // Settings owns its keys first so a rebind capture can claim any key.
            if (S.gameState == GameState.SETTINGS && SettingsUi.keyPressed(key)) return
            if (Widgets.keyPressed(key)) return
            when (S.gameState) {
                GameState.MENU -> MenuUi.keyPressed(key)
                GameState.WORLD_SELECT -> WorldSelectUi.keyPressed(key)
                GameState.WORLD_CREATE -> WorldCreateUi.keyPressed(key)
                GameState.MODS -> ModsUi.keyPressed(key)
                GameState.SETTINGS -> if (key == Raylib.KEY_ESCAPE) SettingsUi.escape()
                else -> Unit
            }
            return
        }

        // F1 cheat sheet sits above everything else in the world.
        if (key == Raylib.KEY_F1) {
            helpOpen = !helpOpen
            return
        }
        if (helpOpen) {
            if (key == Raylib.KEY_ESCAPE) helpOpen = false
            return
        }

        if (BoardEditor.isOpen()) {
            BoardEditor.handleKey(key)
            return
        }
        if (ProgramEditor.isOpen()) {
            ProgramEditor.keyPressed(key)
            return
        }
        if (NetClient.chatOpen) {
            NetClient.chatKeyPressed(key, Raylib.KEY_ENTER, Raylib.KEY_BACKSPACE, Raylib.KEY_ESCAPE)
            return
        }
        if (Commands.open) {
            Commands.handleKey(commandKeyName(key))
            return
        }
        if (Widgets.keyPressed(key)) return

        // Break / place / pick may be bound to keys instead of mouse buttons.
        if (!S.paused) {
            val mx = Raylib.GetMouseX().toDouble()
            val my = Raylib.GetMouseY().toDouble()
            val action = when {
                ActionBinds.keyHit(ActionBinds.place) -> 1
                ActionBinds.keyHit(ActionBinds.breakBlock) -> 2
                ActionBinds.keyHit(ActionBinds.pick) -> 3
                else -> 0
            }
            if (action != 0) {
                Mining.blockAction(mx, my, action)
                S.blockActionTimer = 0.12
                return
            }
        }

        if (S.paused) {
            if (confirmQuit) {
                when (key) {
                    Raylib.KEY_ESCAPE -> confirmQuit = false
                    Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER -> {
                        confirmQuit = false
                        S.paused = false
                        S.returnHeldStack()
                        S.inventoryOpen = false
                        S.stationOpen = false
                        NetClient.disconnect()
                        S.gameState = GameState.MENU
                        MenuUi.showMain()
                        Widgets.clearAll()
                    }
                }
                return
            }
            when (key) {
                KeyBinds.pause, Raylib.KEY_ESCAPE -> S.paused = false
                KeyBinds.save -> saveWorld()
                KeyBinds.load -> loadWorld()
                KeyBinds.quitToMenu -> confirmQuit = true
            }
            return
        }

        if (key == KeyBinds.pause || (key == Raylib.KEY_ESCAPE && !S.inventoryOpen && !S.stationOpen)) {
            S.paused = true
            confirmQuit = false
            Widgets.focusReset()
            return
        }

        if (key == KeyBinds.debug) {
            if (Raylib.IsKeyDown(KeyBinds.ghost)) {
                S.ghostMode = !S.ghostMode
            } else {
                S.debugMode = !S.debugMode
            }
            return
        }

        if (key == KeyBinds.commands) {
            Commands.open = true
            Commands.text = "/"
            Commands.skipNextText = true
            return
        }
        if (key == KeyBinds.chat) {
            openChat()
            return
        }

        if (key == KeyBinds.inventory || key == Raylib.KEY_TAB) {
            toggleInventory()
            return
        }

        if (key == KeyBinds.station) {
            openStations()
            return
        }

        if (key == KeyBinds.interact) {
            if (S.stationOpen) {
                S.returnHeldStack()
                S.stationOpen = false
                return
            }
            val block = PlayerSystem.findInteractionTarget()
            if (block != null) {
                PlayerSystem.doInteract(block)
            } else {
                S.showMsg("Nothing to interact with", 1.2)
            }
            return
        }

        if (key == KeyBinds.drop) {
            dropCarriedOrSelected()
            return
        }

        if (key == KeyBinds.eat) {
            PlayerSystem.tryEat()
            return
        }

        if (key == Raylib.KEY_ESCAPE) {
            S.returnHeldStack()
            S.stationOpen = false
            S.inventoryOpen = false
            return
        }

        if (key == KeyBinds.layer) {
            S.backgroundMode = !S.backgroundMode
            S.showMsg(if (S.backgroundMode) "Background layer" else "Foreground layer", 1.1)
            return
        }

        fillControls()
        when (key) {
            KeyBinds.jump, KeyBinds.up -> PlayerSystem.jumpOrDrop(controls)
            KeyBinds.resetWorld -> {
                if (NetClient.connected) {
                    S.showMsg("World reset is server-controlled", 2.0)
                } else {
                    Chunks.resetWorld((1..99999).random())
                }
            }

            KeyBinds.save -> saveWorld()
            KeyBinds.load -> loadWorld()
        }

        KeyBinds.hotbarSlotForKey(key)?.let { S.plr().inv.hot = it }
    }

    private fun saveWorld() {
        if (NetClient.connected) {
            S.showMsg("Multiplayer worlds cannot be saved from a client", 2.0)
            return
        }
        SaveGame.save()
    }

    private fun loadWorld() {
        if (NetClient.connected) {
            S.showMsg("Multiplayer worlds cannot be loaded from a client", 2.0)
            return
        }
        SaveGame.load()
    }

    private fun commandKeyName(key: Int): String = when (key) {
        Raylib.KEY_BACKSPACE -> "backspace"
                    Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER -> "enter"
        Raylib.KEY_ESCAPE -> "escape"
        Raylib.KEY_UP -> "up"
        Raylib.KEY_DOWN -> "down"
        Raylib.KEY_TAB -> "tab"
        else -> KeyBinds.nameFor(key)
    }

    fun requestQuit() {
        quitRequested = true
    }

    /** Opens the board or program editor for the logic cell under the cursor. */
    fun openLogicEditor() {
        val (wx, wy) = Mining.worldMouse(Raylib.GetMouseX().toDouble(), Raylib.GetMouseY().toDouble())
        val gx = Math.floorDiv(Math.floor(wx).toInt(), Cfg.GRID) * Cfg.GRID
        val gy = Math.floorDiv(Math.floor(wy).toInt(), Cfg.GRID) * Cfg.GRID
        val cell = Logic.get(gx, gy) ?: return
        if (Logic.isBoard(cell.type)) BoardEditor.openFor(cell) else ProgramEditor.openFor(cell)
    }

    /** Draws the small setup hint used before content packs exist. */
    fun contentWarnings(sw: Float, sh: Float) {
        if (Content.errors.isEmpty()) return
        Draw.text("Content issues: ${Content.errors.size}", 14f, 100f, Draw.FONT_SMALL, Draw.c(Rgb(1f, 0.7f, 0.5f)))
    }
}
