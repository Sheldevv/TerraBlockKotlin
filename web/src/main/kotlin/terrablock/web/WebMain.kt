package terrablock.web

import com.raylib.Raylib
import terrablock.client.Game
import terrablock.client.input.ActionBinds
import terrablock.client.render.Draw
import terrablock.client.render.Theme
import terrablock.client.ui.Widgets
import terrablock.core.ClientHooks
import terrablock.core.GameDirs
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.network.NetClient
import terrablock.core.systems.Commands
import terrablock.core.systems.Registry
import terrablock.client.ui.BoardEditor
import terrablock.client.ui.ProgramEditor

/**
 * Browser entry point for TerraBlock.
 *
 * Mirrors `terrablock.client.Main` (the desktop loop) with two differences the
 * browser forces: assets are registered in the in-memory file system from the
 * package manifest, and the frame loop is driven by `requestAnimationFrame`
 * instead of a blocking `while`.
 */
private val TRACKED_KEYS: IntArray = buildKeyList()

private fun buildKeyList(): IntArray {
    val keys = ArrayList<Int>()
    for (c in 'a'..'z') keys += Raylib.KEY_A + (c - 'a')
    for (i in 0..9) keys += Raylib.KEY_ZERO + i
    for (i in 1..12) keys += Raylib.KEY_F1 + (i - 1)
    keys += listOf(
        Raylib.KEY_SPACE, Raylib.KEY_ESCAPE, Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER,
        Raylib.KEY_TAB, Raylib.KEY_BACKSPACE, Raylib.KEY_SLASH,
        Raylib.KEY_LEFT, Raylib.KEY_RIGHT, Raylib.KEY_UP, Raylib.KEY_DOWN,
        Raylib.KEY_LEFT_SHIFT, Raylib.KEY_RIGHT_SHIFT,
        Raylib.KEY_LEFT_CONTROL, Raylib.KEY_RIGHT_CONTROL,
        Raylib.KEY_MINUS, Raylib.KEY_EQUAL, Raylib.KEY_PERIOD, Raylib.KEY_COMMA,
        Raylib.KEY_DELETE, Raylib.KEY_HOME, Raylib.KEY_END,
        Raylib.KEY_PAGE_UP, Raylib.KEY_PAGE_DOWN,
        Raylib.KEY_LEFT_BRACKET, Raylib.KEY_RIGHT_BRACKET,
        Raylib.KEY_KP_0, Raylib.KEY_KP_1, Raylib.KEY_KP_2, Raylib.KEY_KP_3,
        Raylib.KEY_KP_4, Raylib.KEY_KP_5, Raylib.KEY_KP_6, Raylib.KEY_KP_7,
        Raylib.KEY_KP_8, Raylib.KEY_KP_9, Raylib.KEY_KP_DECIMAL,
        Raylib.KEY_KP_ADD, Raylib.KEY_KP_SUBTRACT, Raylib.KEY_KP_MULTIPLY,
        Raylib.KEY_KP_DIVIDE,
    )
    return keys.distinct().toIntArray()
}

private var lastFrame = 0.0
private var started = false

fun main() {
    // Saves and settings written on a previous visit come back first, then the
    // packaged paths are registered so Files/isRegularFile answer honestly.
    WebFs.hydrate()

    val index = tbReadText("assets/index.txt")
    for (line in index.split("\n")) {
        val name = line.trim()
        if (name.isNotEmpty()) WebFs.registerAsset("assets/$name")
    }

    GameDirs.ensureLayout()
    GameDirs.loadConfig()

    // The game decides what a finger means; the browser only reports them.
    ClientHooks.touch = WebTouch

    S.viewWidth = Raylib.GetScreenWidth()
    S.viewHeight = Raylib.GetScreenHeight()
    Game.init()

    // A phone shows the 1280x720 canvas small, so start with the bigger UI.
    if (tbIsTouch() && Theme.scaleMode == "auto") Theme.setScaleMode("large")

    tbBoot(
        "TerraBlock is running in your browser - " +
            "${S.blockDefs.size} block defs, ${Registry.lang.size} text keys",
    )
    started = true
    tbStartLoop(object : FrameCallback {
        override fun frame() = tick()
    })
}

private fun tick() {
    val now = Raylib.timeMs()
    if (lastFrame == 0.0 || now < lastFrame) lastFrame = now
    var dt = (now - lastFrame) / 1000.0
    lastFrame = now
    // A hidden tab stops the loop; on return the gap can be minutes. Never
    // fast-forward that, or the player falls through the terrain.
    if (dt > 0.1) dt = 0.1

    S.viewWidth = Raylib.GetScreenWidth()
    S.viewHeight = Raylib.GetScreenHeight()

    tbTextFocus(Widgets.hasFocus())
    // Menus, editors and overlays want a plain left click from a tap; only the
    // world itself uses the break / place bindings.
    tbSetUiMode(
        S.gameState != GameState.PLAYING || S.paused || Commands.open ||
            NetClient.chatOpen || S.inventoryOpen || S.stationOpen ||
            BoardEditor.isOpen() || ProgramEditor.isOpen(),
    )

    pollInput()
    // Small fixed steps: one long step would move the player past a block
    // without a collision check.
    var remaining = dt
    while (remaining > 0.0) {
        val step = Math.min(remaining, 1.0 / 60.0)
        Game.update(step)
        remaining -= step
    }

    Raylib.BeginDrawing()
    Raylib.ClearBackground(Draw.c(0f, 0f, 0f))
    Game.draw()
    Raylib.EndDrawing()

    tbEndFrame()
}

private fun pollInput() {
    var char = Raylib.GetCharPressed()
    while (char != 0) {
        if (Character.isValidCodePoint(char)) Game.textInput(String(Character.toChars(char)))
        char = Raylib.GetCharPressed()
    }

    for (key in TRACKED_KEYS) {
        if (Raylib.IsKeyPressed(key)) Game.keyPressed(key)
    }

    val mx = Raylib.GetMouseX()
    val my = Raylib.GetMouseY()
    for (button in 0..2) {
        if (Raylib.IsMouseButtonPressed(button)) Game.mousePressed(mx, my, button)
    }
    Game.mouseMoved(mx, my)

    val wheel = Raylib.GetMouseWheelMove()
    if (wheel != 0f) Game.wheel(wheel.toDouble())
}
