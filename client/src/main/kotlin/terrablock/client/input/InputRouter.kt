package terrablock.client.input

import terrablock.client.render.Theme
import terrablock.core.ClientHooks
import terrablock.core.InputMode

/**
 * Which device the player is using right now.
 *
 * The rule is the one every cross-platform game uses: the keyboard and mouse
 * are the default, the touch controls appear when a finger touches the screen,
 * and a pad appears when the pad moves. The first key press goes back to the
 * keyboard. Nothing here is a setting the player has to find.
 *
 * A browser can tell a real key from the click a tap leaves behind, so there the
 * host decides ([TouchSource.mode]). A desktop host cannot, so the client reads
 * the pad itself and treats any key or mouse press as the keyboard.
 */
object InputRouter {

    var mode = InputMode.KEYBOARD
        private set

    /** Desktop only: what the client saw, when no host reports it. */
    private var local = InputMode.KEYBOARD

    /**
     * After the keyboard takes over, the pad must rest first. Otherwise a stick
     * that was still held when the player typed would take the screen back.
     */
    private var padNeedsRest = false

    /** Call once per frame, before [Touch.update]. */
    fun update() {
        val host = ClientHooks.touch
        if (host != null) {
            apply(host.mode())
            return
        }
        if (padNeedsRest) {
            if (!Gamepad.active()) padNeedsRest = false
        } else if (local != InputMode.GAMEPAD && Gamepad.used()) {
            local = InputMode.GAMEPAD
        }
        apply(local)
    }

    /** A real key was pressed. */
    fun keyboardUsed() {
        if (ClientHooks.touch != null) return
        if (local == InputMode.KEYBOARD) return
        local = InputMode.KEYBOARD
        padNeedsRest = true
        apply(local)
    }

    private fun apply(next: InputMode) {
        if (next == mode) return
        mode = next
        val touch = next == InputMode.TOUCH
        Theme.touch = touch
        Touch.setActive(touch)
        // A half-pressed stick or a finger left behind must not act after the switch.
        if (!touch) Touch.stopAll()
    }

    /** Forces a mode at start-up, so the first frame matches the host. */
    fun sync() = update()
}
