package terrablock.core

/**
 * Raw fingers on a touch screen, in game pixels (the 1280x720 canvas space).
 *
 * A frontend only reports where the fingers are. The client decides what each
 * finger means — the thumb stick, an on-screen button or an aim point — so the
 * HUD, the panels and the world agree on what a tap does.
 */
interface TouchSource {

    /** Fingers down, plus the ones that lifted this frame. */
    fun count(): Int

    fun id(index: Int): Int

    fun x(index: Int): Float

    fun y(index: Int): Float

    /** True when the finger lifted this frame; it stays in the list for one frame. */
    fun up(index: Int): Boolean

    // ----------------------------------------------------------- thumb stick --
    /** The moving finger that belongs to the stick, or false. */
    fun stickActive(): Boolean

    /** Where the thumb landed; the offset to the thumb is the stick vector. */
    fun stickOriginX(): Float

    fun stickOriginY(): Float

    /** The thumb position now. */
    fun stickX(): Float

    fun stickY(): Float

    /** Tells the frontend which half of the screen owns the stick. */
    fun setLeftHanded(on: Boolean) {}

    /**
     * The device that moved last, as the host saw it. The browser knows which
     * pointer produced an event, so it can tell a real key from the click a tap
     * leaves behind; a host that cannot tell reports [InputMode.KEYBOARD].
     */
    fun mode(): InputMode = InputMode.KEYBOARD
}
