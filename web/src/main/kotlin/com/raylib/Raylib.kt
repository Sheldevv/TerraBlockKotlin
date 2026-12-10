package com.raylib

import terrablock.web.tbCircle
import terrablock.web.tbCircleRing
import terrablock.web.tbClear
import terrablock.web.tbCloseWindow
import terrablock.web.tbFontLoad
import terrablock.web.tbFps
import terrablock.web.tbIsFullscreen
import terrablock.web.tbHeight
import terrablock.web.tbIsFullscreen
import terrablock.web.tbLine
import terrablock.web.tbMeasure
import terrablock.web.tbNow
import terrablock.web.tbMouseDown
import terrablock.web.tbMousePressed
import terrablock.web.tbMouseReleased
import terrablock.web.tbMouseWheel
import terrablock.web.tbMouseX
import terrablock.web.tbMouseY
import terrablock.web.tbNextChar
import terrablock.web.tbNoScissor
import terrablock.web.tbRect
import terrablock.web.tbRectLines
import terrablock.web.tbRoundOutline
import terrablock.web.tbRoundRect
import terrablock.web.tbScissor
import terrablock.web.tbScreenshot
import terrablock.web.tbSetCursor
import terrablock.web.tbTexDraw
import terrablock.web.tbTexH
import terrablock.web.tbTexLoad
import terrablock.web.tbTexW
import terrablock.web.tbText
import terrablock.web.tbToggleFullscreen
import terrablock.web.tbTriangle
import terrablock.web.tbWidth
import terrablock.web.tbKeyDown
import terrablock.web.tbKeyPressed
import terrablock.web.tbGamepadAvailable
import terrablock.web.tbGamepadAxis
import terrablock.web.tbGamepadDown

/**
 * Raylib on a browser canvas.
 *
 * The desktop client draws through Jaylib, which calls native raylib. This is
 * the same API with the same shapes (mutable structs, byte colours), backed by
 * `tb.js`: the client, HUD and UI code compile against this file unchanged.
 *
 * Colours are 0..255 bytes, like raylib's `Color`.
 */
object Raylib {

    class Color {
        private var cr: Byte = 0
        private var cg: Byte = 0
        private var cb: Byte = 0
        private var ca: Byte = -1

        fun r(value: Byte): Color { cr = value; return this }
        fun g(value: Byte): Color { cg = value; return this }
        fun b(value: Byte): Color { cb = value; return this }
        fun a(value: Byte): Color { ca = value; return this }

        fun r(): Byte = cr
        fun g(): Byte = cg
        fun b(): Byte = cb
        fun a(): Byte = ca
    }

    class Vector2 {
        private var px: Float = 0f
        private var py: Float = 0f

        fun x(value: Float): Vector2 { px = value; return this }
        fun y(value: Float): Vector2 { py = value; return this }
        fun x(): Float = px
        fun y(): Float = py
    }

    class Rectangle {
        private var px: Float = 0f
        private var py: Float = 0f
        private var pw: Float = 0f
        private var ph: Float = 0f

        fun x(value: Float): Rectangle { px = value; return this }
        fun y(value: Float): Rectangle { py = value; return this }
        fun width(value: Float): Rectangle { pw = value; return this }
        fun height(value: Float): Rectangle { ph = value; return this }
        fun x(): Float = px
        fun y(): Float = py
        fun width(): Float = pw
        fun height(): Float = ph
    }

    class Texture {
        private var tw: Int = 0
        private var th: Int = 0
        private var handle: Int = -1

        fun width(): Int = tw
        fun height(): Int = th
        fun id(): Int = handle

        internal fun load(path: String) {
            handle = tbTexLoad(path)
            tw = if (handle >= 0) tbTexW(handle) else 0
            th = if (handle >= 0) tbTexH(handle) else 0
        }

        internal fun handle(): Int = handle
    }

    class Font {
        private var px: Int = 16
        private var bold: Boolean = false
        private val tex = Texture()

        fun baseSize(): Int = px
        fun texture(): Texture = tex

        internal fun setup(size: Int, isBold: Boolean) {
            px = size
            bold = isBold
            tbFontLoad(if (isBold) "bold" else "regular", size)
        }

        internal fun bold(): Boolean = bold
    }

    class Image {
        private var iw: Int = 0
        private var ih: Int = 0
        private var format: Int = 0

        fun width(): Int = iw
        fun height(): Int = ih

        internal fun setup(w: Int, h: Int) {
            iw = w
            ih = h
        }
    }

    // ------------------------------------------------------------- window --
    const val FLAG_VSYNC_HINT = 0x00000040
    const val FLAG_WINDOW_RESIZABLE = 0x00000004
    const val TEXTURE_FILTER_POINT = 0

    fun SetConfigFlags(flags: Int) {}
    fun InitWindow(width: Int, height: Int, title: String) {}
    fun SetWindowMinSize(width: Int, height: Int) {}
    fun SetTargetFPS(fps: Int) {}
    fun SetExitKey(key: Int) {}
    fun WindowShouldClose(): Boolean = false
    fun GetScreenWidth(): Int = tbWidth()
    fun GetScreenHeight(): Int = tbHeight()
    fun GetFPS(): Int = tbFps()
    fun HideCursor() = tbSetCursor(false)
    fun ShowCursor() = tbSetCursor(true)
    fun ToggleFullscreen() = tbToggleFullscreen()
    fun IsWindowFullscreen(): Boolean = tbIsFullscreen()
    fun TakeScreenshot(path: String) = tbScreenshot(path)
    fun CloseWindow() = tbCloseWindow()

    fun BeginDrawing() {}
    fun EndDrawing() {}
    fun ClearBackground(color: Color) = tbClear(color.r(), color.g(), color.b(), color.a())

    // ------------------------------------------------------------ drawing --
    fun DrawRectangle(x: Int, y: Int, w: Int, h: Int, color: Color) =
        tbRect(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), color.r(), color.g(), color.b(), color.a())

    fun DrawRectangleRec(rect: Rectangle, color: Color) =
        tbRect(rect.x(), rect.y(), rect.width(), rect.height(), color.r(), color.g(), color.b(), color.a())

    fun DrawRectangleRounded(rect: Rectangle, roundness: Float, segments: Int, color: Color) =
        tbRoundRect(rect.x(), rect.y(), rect.width(), rect.height(), roundness, color.r(), color.g(), color.b(), color.a())

    fun DrawRectangleRoundedLines(rect: Rectangle, roundness: Float, segments: Int, color: Color) =
        tbRoundOutline(rect.x(), rect.y(), rect.width(), rect.height(), roundness, color.r(), color.g(), color.b(), color.a())

    fun DrawRectangleLinesEx(rect: Rectangle, thickness: Float, color: Color) =
        tbRectLines(rect.x(), rect.y(), rect.width(), rect.height(), thickness, color.r(), color.g(), color.b(), color.a())

    fun DrawCircle(centerX: Int, centerY: Int, radius: Float, color: Color) =
        tbCircle(centerX.toFloat(), centerY.toFloat(), radius, color.r(), color.g(), color.b(), color.a())

    fun DrawCircleLines(centerX: Int, centerY: Int, radius: Float, color: Color) =
        tbCircleRing(centerX.toFloat(), centerY.toFloat(), radius, color.r(), color.g(), color.b(), color.a())

    fun DrawLine(startX: Int, startY: Int, endX: Int, endY: Int, color: Color) =
        tbLine(startX.toFloat(), startY.toFloat(), endX.toFloat(), endY.toFloat(), 1f, color.r(), color.g(), color.b(), color.a())

    fun DrawLineEx(start: Vector2, end: Vector2, thickness: Float, color: Color) =
        tbLine(start.x(), start.y(), end.x(), end.y(), thickness, color.r(), color.g(), color.b(), color.a())

    fun DrawTriangle(v1: Vector2, v2: Vector2, v3: Vector2, color: Color) =
        tbTriangle(v1.x(), v1.y(), v2.x(), v2.y(), v3.x(), v3.y(), color.r(), color.g(), color.b(), color.a())

    fun BeginScissorMode(x: Int, y: Int, w: Int, h: Int) = tbScissor(x, y, w, h)
    fun EndScissorMode() = tbNoScissor()

    // --------------------------------------------------------------- text --
    fun LoadFontEx(fileName: String, fontSize: Int, codepoints: IntArray?, count: Int): Font {
        val font = Font()
        font.setup(fontSize, fileName.contains("Bold", ignoreCase = true))
        return font
    }

    private val defaultFont = Font().also { it.setup(16, false) }

    fun GetFontDefault(): Font = defaultFont
    fun UnloadFont(font: Font) {}
    fun SetTextureFilter(texture: Texture, filter: Int) {}

    fun DrawTextEx(font: Font, text: String, position: Vector2, fontSize: Float, spacing: Float, color: Color) =
        tbText(text, position.x(), position.y(), fontSize.toInt(), font.bold(), color.r(), color.g(), color.b(), color.a(), spacing)

    fun MeasureTextEx(font: Font, text: String, fontSize: Float, spacing: Float): Vector2 {
        val vec = Vector2()
        vec.x(tbMeasure(text, fontSize.toInt(), font.bold(), spacing))
        vec.y(fontSize)
        return vec
    }

    // ----------------------------------------------------------- textures --
    fun LoadTexture(fileName: String): Texture = Texture().also { it.load(fileName) }
    fun UnloadTexture(texture: Texture) {}

    fun LoadImage(fileName: String): Image = Image().also {
        it.setup(if (tbTexLoad(fileName) >= 0) 32 else 0, 32)
    }

    fun UnloadImage(image: Image) {}
    fun SetWindowIcon(image: Image) {}

    fun DrawTexturePro(
        texture: Texture,
        source: Rectangle,
        dest: Rectangle,
        origin: Vector2,
        rotation: Float,
        tint: Color,
    ) = tbTexDraw(
        texture.handle(),
        source.x(), source.y(), source.width(), source.height(),
        dest.x(), dest.y(), dest.width(), dest.height(),
        tint.r(), tint.g(), tint.b(), tint.a(),
    )

    // -------------------------------------------------------------- input --
    fun GetCharPressed(): Int = tbNextChar()
    fun IsKeyPressed(key: Int): Boolean = tbKeyPressed(key)
    fun IsKeyDown(key: Int): Boolean = tbKeyDown(key)
    fun IsMouseButtonPressed(button: Int): Boolean = tbMousePressed(button)
    fun IsMouseButtonReleased(button: Int): Boolean = tbMouseReleased(button)
    fun IsMouseButtonDown(button: Int): Boolean = tbMouseDown(button)

    // --------------------------------------------------------------- gamepad --
    // The browser reports a standard-mapping pad through the Gamepad API; the
    // desktop calls raylib itself. Same names, so the client is the same code.
    fun IsGamepadAvailable(pad: Int): Boolean = tbGamepadAvailable(pad)

    fun IsGamepadButtonDown(pad: Int, button: Int): Boolean = tbGamepadDown(pad, button)

    fun GetGamepadAxisMovement(pad: Int, axis: Int): Float = tbGamepadAxis(pad, axis)

    const val GAMEPAD_BUTTON_LEFT_FACE_UP = 1
    const val GAMEPAD_BUTTON_LEFT_FACE_RIGHT = 2
    const val GAMEPAD_BUTTON_LEFT_FACE_DOWN = 3
    const val GAMEPAD_BUTTON_LEFT_FACE_LEFT = 4
    const val GAMEPAD_BUTTON_RIGHT_FACE_UP = 5
    const val GAMEPAD_BUTTON_RIGHT_FACE_RIGHT = 6
    const val GAMEPAD_BUTTON_RIGHT_FACE_DOWN = 7
    const val GAMEPAD_BUTTON_RIGHT_FACE_LEFT = 8
    const val GAMEPAD_BUTTON_LEFT_TRIGGER_1 = 9
    const val GAMEPAD_BUTTON_LEFT_TRIGGER_2 = 10
    const val GAMEPAD_BUTTON_RIGHT_TRIGGER_1 = 11
    const val GAMEPAD_BUTTON_RIGHT_TRIGGER_2 = 12
    const val GAMEPAD_BUTTON_MIDDLE_LEFT = 13
    const val GAMEPAD_BUTTON_MIDDLE = 14
    const val GAMEPAD_BUTTON_MIDDLE_RIGHT = 15
    const val GAMEPAD_BUTTON_LEFT_THUMB = 16
    const val GAMEPAD_BUTTON_RIGHT_THUMB = 17

    const val GAMEPAD_AXIS_LEFT_X = 0
    const val GAMEPAD_AXIS_LEFT_Y = 1
    const val GAMEPAD_AXIS_RIGHT_X = 2
    const val GAMEPAD_AXIS_RIGHT_Y = 3
    const val GAMEPAD_AXIS_LEFT_TRIGGER = 4
    const val GAMEPAD_AXIS_RIGHT_TRIGGER = 5
    fun GetMouseX(): Int = tbMouseX()
    fun GetMouseY(): Int = tbMouseY()
    fun GetMouseWheelMove(): Float = tbMouseWheel()

    /** Milliseconds since the page loaded; used for the frame delta. */
    fun timeMs(): Double = tbNow()

    // ---------------------------------------------------------- key codes --
    const val KEY_SPACE = 32
    const val KEY_APOSTROPHE = 39
    const val KEY_COMMA = 44
    const val KEY_MINUS = 45
    const val KEY_EQUAL = 61
    const val KEY_PERIOD = 46
    const val KEY_SLASH = 47
    const val KEY_ZERO = 48
    const val KEY_ONE = 49
    const val KEY_TWO = 50
    const val KEY_THREE = 51
    const val KEY_FOUR = 52
    const val KEY_FIVE = 53
    const val KEY_SIX = 54
    const val KEY_SEVEN = 55
    const val KEY_EIGHT = 56
    const val KEY_NINE = 57
    const val KEY_A = 65
    const val KEY_B = 66
    const val KEY_C = 67
    const val KEY_D = 68
    const val KEY_E = 69
    const val KEY_F = 70
    const val KEY_G = 71
    const val KEY_H = 72
    const val KEY_I = 73
    const val KEY_J = 74
    const val KEY_K = 75
    const val KEY_L = 76
    const val KEY_M = 77
    const val KEY_N = 78
    const val KEY_O = 79
    const val KEY_P = 80
    const val KEY_Q = 81
    const val KEY_R = 82
    const val KEY_S = 83
    const val KEY_T = 84
    const val KEY_U = 85
    const val KEY_V = 86
    const val KEY_W = 87
    const val KEY_X = 88
    const val KEY_Y = 89
    const val KEY_Z = 90
    const val KEY_LEFT_BRACKET = 91
    const val KEY_BACKSLASH = 92
    const val KEY_RIGHT_BRACKET = 93
    const val KEY_ESCAPE = 256
    const val KEY_ENTER = 257
    const val KEY_TAB = 258
    const val KEY_BACKSPACE = 259
    const val KEY_INSERT = 260
    const val KEY_DELETE = 261
    const val KEY_RIGHT = 262
    const val KEY_LEFT = 263
    const val KEY_DOWN = 264
    const val KEY_UP = 265
    const val KEY_PAGE_UP = 266
    const val KEY_PAGE_DOWN = 267
    const val KEY_HOME = 268
    const val KEY_END = 269
    const val KEY_F1 = 290
    const val KEY_F3 = 292
    const val KEY_F4 = 293
    const val KEY_F5 = 294
    const val KEY_F9 = 298
    const val KEY_KP_0 = 320
    const val KEY_KP_1 = 321
    const val KEY_KP_2 = 322
    const val KEY_KP_3 = 323
    const val KEY_KP_4 = 324
    const val KEY_KP_5 = 325
    const val KEY_KP_6 = 326
    const val KEY_KP_7 = 327
    const val KEY_KP_8 = 328
    const val KEY_KP_9 = 329
    const val KEY_KP_DECIMAL = 330
    const val KEY_KP_DIVIDE = 331
    const val KEY_KP_MULTIPLY = 332
    const val KEY_KP_SUBTRACT = 333
    const val KEY_KP_ADD = 334
    const val KEY_KP_ENTER = 335
    const val KEY_LEFT_SHIFT = 340
    const val KEY_LEFT_CONTROL = 341
    const val KEY_LEFT_ALT = 342
    const val KEY_RIGHT_SHIFT = 344
    const val KEY_RIGHT_CONTROL = 345
    const val KEY_RIGHT_ALT = 346
}
