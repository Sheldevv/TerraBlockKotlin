package terrablock.client

import com.raylib.Raylib
import terrablock.core.Cfg
import terrablock.core.GameDirs
import terrablock.core.S
import terrablock.core.jvm.JvmPlatform
import java.nio.file.Files

/**
 * Client entry point.
 *
 * ```
 * java -jar TerraBlock-client.jar
 * ```
 *
 * Raylib has no event callbacks, so this loop polls input once per frame and
 * forwards it through the same order LÖVE used: text, mouse, keyboard, update,
 * draw.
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

fun main() {
    JvmPlatform.install()
    GameDirs.ensureLayout()
    GameDirs.loadConfig()
    // Resolve (and if needed unpack) sprites before the window exists, so a
    // missing-asset problem is reported even when the graphics device fails.
    println("[assets] ${GameDirs.assets}")

    Raylib.SetConfigFlags(Raylib.FLAG_VSYNC_HINT or Raylib.FLAG_WINDOW_RESIZABLE)
    Raylib.InitWindow(Cfg.windowWidth, Cfg.windowHeight, Cfg.windowTitle)
    Raylib.SetWindowMinSize(800, 500)
    Raylib.SetTargetFPS(Cfg.targetFps)
    // Escape closes overlays in-game, so it must not close the window.
    Raylib.SetExitKey(0)
    Raylib.HideCursor()

    setWindowIcon()

    S.viewWidth = Raylib.GetScreenWidth()
    S.viewHeight = Raylib.GetScreenHeight()
    Game.init()

    // `-Dterrablock.shot=out.png -Dterrablock.shotFrame=60` captures the window
    // once and exits; used for screenshots and headless visual checks.
    val shotPath = System.getProperty("terrablock.shot")
    val shotFrame = System.getProperty("terrablock.shotFrame")?.toIntOrNull() ?: 60
    var frame = 0

    var last = System.nanoTime()
    while (!Raylib.WindowShouldClose() && !Game.quitRequested) {
        val now = System.nanoTime()
        var dt = (now - last) / 1_000_000_000.0
        last = now
        if (dt > 0.25) dt = 0.25

        S.viewWidth = Raylib.GetScreenWidth()
        S.viewHeight = Raylib.GetScreenHeight()

        pollInput()
        Game.update(dt)

        Raylib.BeginDrawing()
        Raylib.ClearBackground(terrablock.client.render.Draw.c(0f, 0f, 0f))
        Game.draw()
        Raylib.EndDrawing()

        frame++
        if (shotPath != null && frame == shotFrame) {
            Raylib.TakeScreenshot(shotPath)
            Game.requestQuit()
        }
    }

    Game.shutdown()
    Raylib.ShowCursor()
    Raylib.CloseWindow()
}

private fun setWindowIcon() {
    val icon = GameDirs.assets.resolve("entities/player.png")
    if (!Files.isRegularFile(icon)) return
    try {
        val image = Raylib.LoadImage(icon.toString())
        Raylib.SetWindowIcon(image)
        Raylib.UnloadImage(image)
    } catch (_: Throwable) {
        // A missing or corrupt icon must never stop the game from starting.
    }
}

private var lastMouseX = -1
private var lastMouseY = -1

private fun pollInput() {
    var char = Raylib.GetCharPressed()
    while (char != 0) {
        if (Character.isValidCodePoint(char)) {
            Game.textInput(String(Character.toChars(char)))
        }
        char = Raylib.GetCharPressed()
    }

    for (key in TRACKED_KEYS) {
        if (Raylib.IsKeyPressed(key)) {
            // The keyboard always wins: it takes the screen back from a pad.
            terrablock.client.input.InputRouter.keyboardUsed()
            Game.keyPressed(key)
        }
    }

    val mx = Raylib.GetMouseX()
    val my = Raylib.GetMouseY()
    if (mx != lastMouseX || my != lastMouseY) {
        lastMouseX = mx
        lastMouseY = my
        terrablock.client.input.InputRouter.keyboardUsed()
    }
    for (button in 0..2) {
        if (Raylib.IsMouseButtonPressed(button)) {
            terrablock.client.input.InputRouter.keyboardUsed()
            Game.mousePressed(mx, my, button)
        }
    }
    Game.mouseMoved(mx, my)

    val wheel = Raylib.GetMouseWheelMove()
    if (wheel != 0f) Game.wheel(wheel.toDouble())
}
