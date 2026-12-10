package terrablock.web

import terrablock.core.InputMode
import terrablock.core.TouchSource

/**
 * The browser's touch screen, read from `tb.js`.
 *
 * Fingers are reported in game pixels and the stick is the finger that landed
 * in the movement half of the stage. Nothing here interprets them: the client
 * does, in `terrablock.client.input.Touch`.
 */
object WebTouch : TouchSource {

    override fun count(): Int = tbTouchCount()

    override fun id(index: Int): Int = tbTouchId(index)

    override fun x(index: Int): Float = tbTouchX(index)

    override fun y(index: Int): Float = tbTouchY(index)

    override fun up(index: Int): Boolean = tbTouchUp(index)

    override fun stickActive(): Boolean = tbStickActive()

    override fun stickOriginX(): Float = tbStickOX()

    override fun stickOriginY(): Float = tbStickOY()

    override fun stickX(): Float = tbStickDX() + tbStickOX()

    override fun stickY(): Float = tbStickDY() + tbStickOY()

    override fun setLeftHanded(on: Boolean) = tbSetLeftHanded(on)

    override fun mode(): InputMode = when (tbInputMode()) {
        1 -> InputMode.TOUCH
        2 -> InputMode.GAMEPAD
        else -> InputMode.KEYBOARD
    }
}
