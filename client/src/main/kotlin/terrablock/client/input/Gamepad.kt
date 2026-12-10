package terrablock.client.input

import com.raylib.Raylib
import terrablock.core.S

/**
 * A controller: the left stick walks, the right stick aims, and the face buttons
 * act where the crosshair is.
 *
 * Raylib has no button-press edge that survives two reads in a frame, so the
 * edges are kept here. Both hosts feed the same calls: raylib itself on the
 * desktop, the browser's Gamepad API through `tb.js` on the web.
 */
object Gamepad {

    private const val MAX_PADS = 4
    private const val DEAD_ZONE = 0.35f
    private const val AIM_SPEED = 760f

    private var index = -1
    private var previous = HashSet<Int>()

    /** Where the pad aims, in game pixels. Starts in the middle of the view. */
    var aimX = 0f
        private set
    var aimY = 0f
        private set

    fun pad(): Int {
        if (index >= 0 && Raylib.IsGamepadAvailable(index)) return index
        index = -1
        for (candidate in 0 until MAX_PADS) {
            if (Raylib.IsGamepadAvailable(candidate)) {
                index = candidate
                return candidate
            }
        }
        return -1
    }

    fun available(): Boolean = pad() >= 0

    fun down(button: Int): Boolean = pad() >= 0 && Raylib.IsGamepadButtonDown(pad(), button)

    fun axis(axis: Int): Float = if (pad() >= 0) Raylib.GetGamepadAxisMovement(pad(), axis) else 0f

    /** True on the frame the button went down. */
    fun pressed(button: Int): Boolean = button in pressedNow

    private var pressedNow = HashSet<Int>()

    /** Reads the pad once per frame; must run before [pressed] is asked. */
    fun poll() {
        val current = HashSet<Int>()
        if (pad() >= 0) {
            for (button in 0..17) if (down(button)) current += button
        }
        pressedNow = HashSet(current - previous)
        previous = current
    }

    /** True while a button is held or a stick is pushed past the dead zone. */
    fun active(): Boolean {
        if (!available()) return false
        if (down(Raylib.GAMEPAD_BUTTON_LEFT_TRIGGER_2) || down(Raylib.GAMEPAD_BUTTON_RIGHT_TRIGGER_2)) return true
        if (trigger(right = true) || trigger(right = false)) return true
        for (a in 0..3) if (Math.abs(axis(a)) > 0.4f) return true
        for (button in 0..17) if (down(button)) return true
        return false
    }

    /** True when the player just picked the pad up: a new press or a push. */
    fun used(): Boolean = pressedNow.isNotEmpty() || active()

    /** The two triggers, from the axis on some pads and the button on others. */
    fun trigger(right: Boolean): Boolean =
        if (right) {
            down(Raylib.GAMEPAD_BUTTON_RIGHT_TRIGGER_2) ||
                axis(Raylib.GAMEPAD_AXIS_RIGHT_TRIGGER) > 0.5f
        } else {
            down(Raylib.GAMEPAD_BUTTON_LEFT_TRIGGER_2) ||
                axis(Raylib.GAMEPAD_AXIS_LEFT_TRIGGER) > 0.5f
        }

    fun resetAim() {
        aimX = S.viewWidth / 2f
        aimY = S.viewHeight / 2f
    }

    /** The right stick moves the crosshair; the aim stays on the screen. */
    fun updateAim(dt: Double) {
        if (aimX <= 0f && aimY <= 0f) resetAim()
        var dx = axis(Raylib.GAMEPAD_AXIS_RIGHT_X)
        var dy = axis(Raylib.GAMEPAD_AXIS_RIGHT_Y)
        if (Math.abs(dx) < 0.2f) dx = 0f
        if (Math.abs(dy) < 0.2f) dy = 0f
        if (dx == 0f && dy == 0f) return
        val step = (AIM_SPEED * dt).toFloat()
        aimX = (aimX + dx * step).coerceIn(0f, S.viewWidth.toFloat())
        aimY = (aimY + dy * step).coerceIn(0f, S.viewHeight.toFloat())
    }
}
