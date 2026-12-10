package terrablock.web

import org.teavm.jso.JSFunctor
import org.teavm.jso.JSObject

/** Called once per animation frame. */
@JSFunctor
interface FrameCallback : JSObject {
    fun frame()
}

// Thin wrappers over [Tb]; kept so the raylib shim reads like normal calls.

fun tbWidth(): Int = Tb.width()

fun tbHeight(): Int = Tb.height()

fun tbFps(): Int = Tb.fps()

fun tbSetCursor(visible: Boolean) = Tb.setCursor(visible)

fun tbToggleFullscreen() = Tb.toggleFullscreen()

fun tbIsFullscreen(): Boolean = Tb.isFullscreen()

fun tbScreenshot(name: String) = Tb.screenshot(name)

fun tbCloseWindow() = Tb.closeWindow()

fun tbClear(r: Byte, g: Byte, b: Byte, a: Byte) = Tb.clear(r, g, b, a)

fun tbRect(x: Float, y: Float, w: Float, h: Float, r: Byte, g: Byte, b: Byte, a: Byte) =
    Tb.rect(x, y, w, h, r, g, b, a)

fun tbRoundRect(
    x: Float, y: Float, w: Float, h: Float, roundness: Float,
    r: Byte, g: Byte, b: Byte, a: Byte,
) = Tb.roundRect(x, y, w, h, roundness, r, g, b, a)

fun tbRoundOutline(
    x: Float, y: Float, w: Float, h: Float, roundness: Float,
    r: Byte, g: Byte, b: Byte, a: Byte,
) = Tb.roundOutline(x, y, w, h, roundness, r, g, b, a)

fun tbRectLines(
    x: Float, y: Float, w: Float, h: Float, thickness: Float,
    r: Byte, g: Byte, b: Byte, a: Byte,
) = Tb.rectLines(x, y, w, h, thickness, r, g, b, a)

fun tbCircle(x: Float, y: Float, radius: Float, r: Byte, g: Byte, b: Byte, a: Byte) =
    Tb.circle(x, y, radius, r, g, b, a)

fun tbCircleRing(x: Float, y: Float, radius: Float, r: Byte, g: Byte, b: Byte, a: Byte) =
    Tb.circleRing(x, y, radius, r, g, b, a)

fun tbLine(
    x1: Float, y1: Float, x2: Float, y2: Float, thickness: Float,
    r: Byte, g: Byte, b: Byte, a: Byte,
) = Tb.line(x1, y1, x2, y2, thickness, r, g, b, a)

fun tbTriangle(
    x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
    r: Byte, g: Byte, b: Byte, a: Byte,
) = Tb.triangle(x1, y1, x2, y2, x3, y3, r, g, b, a)

fun tbScissor(x: Int, y: Int, w: Int, h: Int) = Tb.scissor(x, y, w, h)

fun tbNoScissor() = Tb.noScissor()

fun tbFontLoad(weight: String, size: Int) = Tb.fontLoad(weight, size)

fun tbText(
    text: String, x: Float, y: Float, size: Int, bold: Boolean,
    r: Byte, g: Byte, b: Byte, a: Byte, spacing: Float,
) = Tb.text(text, x, y, size, bold, r, g, b, a, spacing)

fun tbMeasure(text: String, size: Int, bold: Boolean, spacing: Float): Float =
    Tb.measure(text, size, bold, spacing)

fun tbTexLoad(path: String): Int = Tb.texLoad(path)

fun tbTexW(id: Int): Int = Tb.texW(id)

fun tbTexH(id: Int): Int = Tb.texH(id)

fun tbTexDraw(
    id: Int, sx: Float, sy: Float, sw: Float, sh: Float,
    dx: Float, dy: Float, dw: Float, dh: Float,
    r: Byte, g: Byte, b: Byte, a: Byte,
) = Tb.texDraw(id, sx, sy, sw, sh, dx, dy, dw, dh, r, g, b, a)

fun tbKeyDown(key: Int): Boolean = Tb.keyDown(key)

fun tbKeyPressed(key: Int): Boolean = Tb.keyPressed(key)

fun tbMouseDown(button: Int): Boolean = Tb.mouseDown(button)

fun tbMousePressed(button: Int): Boolean = Tb.mousePressed(button)

fun tbMouseX(): Int = Tb.mouseX()

fun tbMouseY(): Int = Tb.mouseY()

fun tbMouseWheel(): Float = Tb.mouseWheel()

fun tbNextChar(): Int = Tb.nextChar()

fun tbEndFrame() = Tb.endFrame()

fun tbNow(): Double = Tb.now()

fun tbStartLoop(cb: FrameCallback) = Tb.startLoop(cb)

fun tbReadText(url: String): String = Tb.readText(url)

fun tbBoot(message: String) = Tb.boot(message)

fun tbMouseReleased(button: Int): Boolean = Tb.mouseReleased(button)

// ------------------------------------------------------------ touch layer --
fun tbTouchCount(): Int = Tb.touchCount()

fun tbTouchId(index: Int): Int = Tb.touchId(index)

fun tbTouchX(index: Int): Float = Tb.touchX(index)

fun tbTouchY(index: Int): Float = Tb.touchY(index)

fun tbTouchUp(index: Int): Boolean = Tb.touchUp(index)

fun tbStickActive(): Boolean = Tb.stickActive()

fun tbStickDX(): Float = Tb.stickDX()

fun tbStickDY(): Float = Tb.stickDY()

fun tbStickOX(): Float = Tb.stickOX()

fun tbStickOY(): Float = Tb.stickOY()

fun tbSetLeftHanded(on: Boolean) = Tb.setLeftHanded(on)

fun tbTextFocus(focused: Boolean) = Tb.textFocus(focused)

fun tbSetUiMode(ui: Boolean) = Tb.setUiMode(ui)

fun tbIsTouch(): Boolean = Tb.isTouch()

// ----------------------------------------------------------------- gamepad --
fun tbInputMode(): Int = Tb.inputMode()

fun tbGamepadAvailable(pad: Int): Boolean = Tb.gamepadAvailable(pad)

fun tbGamepadDown(pad: Int, button: Int): Boolean = Tb.gamepadDown(pad, button)

fun tbGamepadAxis(pad: Int, axis: Int): Float = Tb.gamepadAxis(pad, axis)
