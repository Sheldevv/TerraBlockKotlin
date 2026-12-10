package terrablock.client.input

import terrablock.core.ClientHooks
import terrablock.core.S
import terrablock.core.entities.Controls

/**
 * Fingers, and what they mean.
 *
 * The browser reports raw pointers; this object owns every decision:
 *
 * - the **stick**: the finger that lands in the movement half of the stage,
 * - the **buttons**: rectangles [MobileHud] registered while drawing,
 * - the **aim**: every other finger, with a tap-to-use and drag-to-aim split.
 *
 * The rest of the game keeps reading a mouse, so menus, editors and panels need
 * no touch code of their own: a tap is a left click.
 */
object Touch {

    // ------------------------------------------------------------ settings --
    /** True while the touch screen is the active device; see [InputRouter]. */
    var enabled = false
        internal set

    /** Called by [InputRouter] when the player starts or stops using the screen. */
    fun setActive(on: Boolean) {
        if (enabled == on) return
        enabled = on
        if (!on) stopAll()
    }

    /** Left-handed players get the stick on the right; the HUD mirrors with it. */
    var leftHanded = false
        private set

    /** Multiplier for every on-screen control (0.8 small to 1.3 large). */
    var scale = 1.0f

    /** Opacity of the controls, so they never hide the world. */
    var opacity = 0.55f

    var showMine = true
    var showPick = true
    var showJump = true
    var showChat = true

    /** Applies the host's touch screen; call once at start-up and after settings. */
    fun reload() {
        enabled = InputRouter.mode == terrablock.core.InputMode.TOUCH
        terrablock.client.render.Theme.touch = enabled
        ClientHooks.touch?.setLeftHanded(leftHanded)
    }

    fun setLeftHanded(on: Boolean) {
        leftHanded = on
        ClientHooks.touch?.setLeftHanded(on)
        stopAll()
    }

    // --------------------------------------------------------------- state --
    private class Btn(val id: String, val x: Float, val y: Float, val w: Float, val h: Float) {
        fun inside(mx: Float, my: Float): Boolean =
            mx >= x - 6f && mx <= x + w + 6f && my >= y - 6f && my <= y + h + 6f
    }

    private class Finger(val id: Int, x: Float, y: Float) {
        var x = x
        var y = y
        val startX = x
        val startY = y
        var button: String? = null
        var world = false
        var held = 0f
        var moved = false
    }

    /** Registered while drawing this frame, used by the next input pass. */
    private val live = ArrayList<Btn>()

    /** Last frame's buttons: the ones a finger can actually hit. */
    private val prev = ArrayList<Btn>()

    private val fingers = HashMap<Int, Finger>()
    private val tapped = HashSet<String>()
    private val flash = HashSet<String>()
    private val lifted = HashSet<String>()

    var stickActive = false
        private set
    var stickVecX = 0f
        private set
    var stickVecY = 0f
        private set
    var stickOriginX = 0f
        private set
    var stickOriginY = 0f
        private set

    /** Where the right thumb points; the world action happens here. */
    var aimX = 0f
        private set
    var aimY = 0f
        private set
    var aiming = false
        private set

    private var tapX = 0f
    private var tapY = 0f
    private var hasTap = false
    private var jumpLatch = false

    // ------------------------------------------------------------ geometry --
    /** The half of the screen that owns the stick. */
    fun stickIsRight(): Boolean = leftHanded

    /** Called at the top of the draw pass: the HUD registers its buttons again. */
    fun beginFrame() {
        prev.clear()
        prev.addAll(live)
        live.clear()
    }

    fun registerButton(id: String, x: Float, y: Float, w: Float, h: Float) {
        live += Btn(id, x, y, w, h)
    }

    /** The button under a point from the last draw, or null. */
    fun buttonAt(mx: Float, my: Float): String? =
        prev.firstOrNull { it.inside(mx, my) }?.id

    /** True when an on-screen control owns this point, so the world must not act. */
    fun blocksWorld(mx: Float, my: Float): Boolean = buttonAt(mx, my) != null

    // --------------------------------------------------------------- input --
    /** Reads the fingers and updates the stick, the aim and the button state. */
    fun update(dt: Double) {
        if (!enabled) {
            // No finger on the glass: the keyboard or the pad is in charge, and
            // the aim waits in the middle of the view for the next touch.
            stickActive = false
            stickVecX = 0f
            stickVecY = 0f
            aimX = S.viewWidth / 2f
            aimY = S.viewHeight / 2f
            return
        }
        val src = ClientHooks.touch ?: return

        readStick(src)

        val present = HashSet<Int>()
        val count = src.count()
        for (i in 0 until count) {
            val id = src.id(i)
            if (id < 0) continue
            val x = src.x(i)
            val y = src.y(i)
            val up = src.up(i)
            present += id

            val finger = fingers[id]
            if (finger == null) {
                if (up) continue
                start(id, x, y)
                continue
            }

            finger.held += dt.toFloat()
            finger.x = x
            finger.y = y
            if (Math.abs(x - finger.startX) + Math.abs(y - finger.startY) > 22f) finger.moved = true
            if (finger.world && !up) {
                aimX = x
                aimY = y
                    aiming = true
            }
            if (up) finish(finger)
        }

        // A cancelled finger never sends an `up`; treat it as lifted where it is.
        val gone = fingers.keys.filter { it !in present }
        for (id in gone) fingers[id]?.let { finish(it) }

        // Before the first touch the aim sits in the middle of the view, not in
        // the top-left corner, so USE and PICK act on what the player can see.
        if (!aiming) {
            aimX = S.viewWidth / 2f
            aimY = S.viewHeight / 2f
        }
    }

    private fun start(id: Int, x: Float, y: Float) {
        val finger = Finger(id, x, y)
        val button = buttonAt(x, y)
        if (button != null) {
            finger.button = button
            tapped += button
        } else if (inWorld(x, y)) {
            finger.world = true
            aimX = x
            aimY = y
            aiming = true
        }
        fingers[id] = finger
    }

    private fun finish(finger: Finger) {
        fingers.remove(finger.id)
        val button = finger.button
        if (button != null) {
            lifted += button
            return
        }
        if (finger.world && !finger.moved && finger.held < 0.4f) {
            tapX = finger.x
            tapY = finger.y
            hasTap = true
        }
    }

    /** The stage minus the controls: a finger here points at the world. */
    private fun inWorld(x: Float, y: Float): Boolean {
        if (S.gameState != terrablock.core.GameState.PLAYING) return false
        if (S.paused || S.inventoryOpen || S.stationOpen) return false
        // The hotbar is a select target, not an aim target.
        if (terrablock.client.render.Hud.hotbarSlotAt(x, y) != null) return false
        return true
    }

    private fun readStick(src: terrablock.core.TouchSource) {
        val active = src.stickActive()
        stickActive = active
        if (!active) {
            stickVecX = 0f
            stickVecY = 0f
            jumpLatch = false
            return
        }
        stickOriginX = src.stickOriginX()
        stickOriginY = src.stickOriginY()
        val dx = src.stickX() - stickOriginX
        val dy = src.stickY() - stickOriginY
        val radius = 104f
        stickVecX = (dx / radius).coerceIn(-1f, 1f)
        stickVecY = (dy / radius).coerceIn(-1f, 1f)
    }

    /** Adds the stick to the movement intent the keyboard already filled. */
    fun applyStick(controls: Controls) {
        if (!enabled || !stickActive) return
        if (stickVecX > 0.32f) controls.right = true
        if (stickVecX < -0.32f) controls.left = true
        if (stickVecY < -0.35f) controls.up = true
        if (stickVecY > 0.35f) controls.down = true
    }

    /** One jump per upward push: true on the frame the thumb crosses the line. */
    fun jumpPushed(): Boolean {
        if (stickActive && stickVecY < -0.62f) {
            if (!jumpLatch) {
                jumpLatch = true
                return true
            }
        } else if (!stickActive || stickVecY > -0.4f) {
            jumpLatch = false
        }
        return false
    }

    // -------------------------------------------------------------- queries --
    fun pressed(id: String): Boolean = id in tapped || id in flash

    /**
     * One shot: the press is spent when it is read.
     *
     * A frame can contain more than one update step on a slow phone, and a
     * button that acts twice in one tap opens a panel and closes it again.
     * The button still lights up, because [flash] keeps it alive until the draw.
     */
    fun takePressed(id: String): Boolean {
        if (!tapped.remove(id)) return false
        flash += id
        return true
    }

    fun released(id: String): Boolean = id in lifted

    fun held(id: String): Boolean = fingers.values.any { it.button == id }

    /** How long the button has been held, in seconds; 0 when it is not held. */
    fun heldFor(id: String): Float = fingers.values.firstOrNull { it.button == id }?.held ?: 0f

    /** The last tap on the world, once. */
    fun takeAimTap(): Pair<Float, Float>? {
        if (!hasTap) return null
        hasTap = false
        return tapX to tapY
    }

    /** Clears every gesture; used when a screen opens or closes under a finger. */
    fun stopAll() {
        fingers.clear()
        tapped.clear()
        flash.clear()
        lifted.clear()
        live.clear()
        prev.clear()
        hasTap = false
        stickActive = false
        stickVecX = 0f
        stickVecY = 0f
        jumpLatch = false
    }

    /** End of the input pass: one-shot flags live for exactly one frame. */
    fun endFrame() {
        tapped.clear()
        flash.clear()
        lifted.clear()
        hasTap = false
    }
}
