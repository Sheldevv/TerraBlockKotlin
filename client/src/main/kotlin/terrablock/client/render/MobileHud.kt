package terrablock.client.render

import terrablock.client.input.Touch
import terrablock.client.ui.BoardEditor
import terrablock.client.ui.ProgramEditor
import terrablock.core.GameState
import terrablock.core.S

/**
 * The touch controls, drawn on the canvas instead of in the page.
 *
 * Everything here is a real hit target: [Touch] asks [Touch.buttonAt] before the
 * world reacts, so a thumb on a button never mines the block behind it. Sizes
 * follow [Touch.scale], positions follow [Touch.leftHanded], and opacity lets
 * the player see the world through the controls.
 */
object MobileHud {

    private val ids = ArrayList<String>()

    /** Controls are drawn only while the player is in the world. */
    fun shown(): Boolean =
        Touch.enabled && S.gameState == GameState.PLAYING && !S.paused &&
            !S.inventoryOpen && !S.stationOpen &&
            !BoardEditor.isOpen() && !ProgramEditor.isOpen()

    private fun u(): Float = Touch.scale.coerceIn(0.75f, 1.4f)

    private fun alpha(): Float = Touch.opacity.coerceIn(0.25f, 0.95f)

    // ---------------------------------------------------------------- draw --
    fun draw(sw: Float, sh: Float) {
        // Register before drawing: Touch reads the previous frame's rects, and
        // the two frames agree unless the phone rotated.
        Touch.beginFrame()
        if (!shown()) return

        drawTopBar(sw)
        drawActions(sw, sh)
        drawStick(sw, sh)
        drawCrosshair()
    }

    // ------------------------------------------------------------- top bar --
    private fun drawTopBar(sw: Float) {
        val size = 54f * u()
        val gap = 10f * u()
        val margin = 12f * u()
        var x = sw - margin - size
        val y = margin

        // Right to left, so the pause button is always in the corner.
        val buttons = ArrayList<Triple<String, String, Boolean>>()
        buttons += Triple("pause", "Pause", true)
        if (Touch.showChat) buttons += Triple("chat", "Chat", true)
        buttons += Triple("craft", "Craft", true)
        buttons += Triple("bag", "Bag", true)

        for ((id, _, on) in buttons) {
            button(id, x, y, size, size, round = size * 0.28f, enabled = on)
            x -= size + gap
        }
    }

    // ------------------------------------------------------------- actions --
    /** Right-hand cluster: use, mine, pick and jump, in reach of one thumb. */
    private fun drawActions(sw: Float, sh: Float) {
        val mirror = Touch.leftHanded
        val s = u()

        // Actions sit on the right for a right-handed player, and mirror with the stick.
        fun px(v: Float): Float = if (mirror) v else sw - v

        val useR = 54f * s
        val mineR = 44f * s
        val pickR = 36f * s
        val jumpR = 42f * s

        val useX = px(96f * s)
        val useY = sh - 104f * s
        val mineX = px(214f * s)
        val mineY = sh - 92f * s
        val pickX = px(88f * s)
        val pickY = sh - 236f * s
        val jumpX = px(212f * s)
        val jumpY = sh - 214f * s

        if (Touch.showJump) ring("jump", jumpX, jumpY, jumpR, "Jump")
        if (Touch.showPick) ring("pick", pickX, pickY, pickR, "Pick")
        if (Touch.showMine) ring("mine", mineX, mineY, mineR, "Mine")
        ring("use", useX, useY, useR, "Use")
    }

    // --------------------------------------------------------------- stick --
    private fun drawStick(sw: Float, sh: Float) {
        val s = u()
        val baseR = 88f * s
        val knobR = 34f * s
        val restX = if (Touch.leftHanded) sw - 140f * s else 140f * s
        val restY = sh - 150f * s
        val a = alpha()

        if (!Touch.stickActive) {
            // A quiet resting place, so a new player knows where the thumb goes.
            Draw.circle(restX, restY, baseR, Draw.c(Theme.bgDeep, a * 0.5f))
            Draw.circleOutline(restX, restY, baseR, Draw.c(Theme.border, a * 0.9f))
            Draw.textCentered(
                "MOVE", restX - baseR, restY - Fonts.size(TextRole.CAPTION) / 2f, baseR * 2f,
                TextRole.CAPTION, Draw.c(Theme.textDim, a),
            )
            return
        }

        val cx = Touch.stickOriginX
        val cy = Touch.stickOriginY
        // The knob stays on the base: the push is clamped, not the drawing.
        val kx = cx + Touch.stickVecX * baseR * 0.72f
        val ky = cy + Touch.stickVecY * baseR * 0.72f
        Draw.circle(cx, cy, baseR, Draw.c(Theme.bgDeep, a * 0.75f))
        Draw.circleOutline(cx, cy, baseR, Draw.c(Theme.borderHi, 0.9f))
        Draw.circle(cx, cy, baseR * 0.62f, Draw.c(Theme.surfaceHi, a * 0.35f))
        Draw.circle(kx, ky, knobR, Draw.c(Theme.accent, 0.55f))
        Draw.circleOutline(kx, ky, knobR, Draw.c(Theme.accent, 0.95f))
    }

    // ----------------------------------------------------------- crosshair --
    private fun drawCrosshair() {
        if (!Touch.aiming) return
        val x = Touch.aimX
        val y = Touch.aimY
        val a = Math.max(0.55f, alpha())
        Draw.circleOutline(x, y, 18f, Draw.c(Theme.text, a * 0.75f))
        Draw.circle(x, y, 3f, Draw.c(Theme.text, a))
        for (d in 0 until 4) {
            val dx = if (d == 0) -1f else if (d == 1) 1f else 0f
            val dy = if (d == 2) -1f else if (d == 3) 1f else 0f
            Draw.line(x + dx * 22f, y + dy * 22f, x + dx * 30f, y + dy * 30f, Draw.c(Theme.text, a * 0.55f))
        }
    }

    // --------------------------------------------------------- primitives --
    private fun ring(id: String, cx: Float, cy: Float, r: Float, label: String) {
        val held = Touch.held(id)
        val lit = held || Touch.pressed(id)
        val a = alpha()
        Touch.registerButton(id, cx - r, cy - r, r * 2f, r * 2f)

        Draw.circle(cx, cy, r, Draw.c(Theme.bgDeep, if (lit) 0.8f else a))
        Draw.circleOutline(
            cx, cy, r,
            Draw.c(if (lit) Theme.accent else Theme.border, if (lit) 1f else a + 0.25f),
        )
        // A second ring on the pressed button reads as a physical press.
        if (lit) Draw.circle(cx, cy, r * 0.86f, Draw.c(Theme.accent, 0.24f))

        val size = Fonts.size(TextRole.CAPTION)
        Draw.textCentered(
            label, cx - r, cy - size / 2f + 1f, r * 2f,
            TextRole.CAPTION, Draw.c(if (lit) Theme.text else Theme.textMuted, a + 0.3f),
        )
    }

    private fun button(
        id: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        round: Float,
        enabled: Boolean,
    ) {
        Touch.registerButton(id, x, y, w, h)
        if (!enabled) return
        val lit = Touch.held(id) || Touch.pressed(id)
        val a = alpha()
        Draw.round(x, y, w, h, round, Draw.c(Theme.bgDeep, if (lit) 0.82f else a))
        Draw.roundOutline(x, y, w, h, round, Draw.c(if (lit) Theme.accent else Theme.border, a + 0.25f))
        icon(id, x, y, w, h, if (lit) Theme.text else Theme.textMuted, a + 0.3f)
    }

    /** Small vector icons: no sprite lookups, and they scale with the button. */
    private fun icon(id: String, x: Float, y: Float, w: Float, h: Float, color: terrablock.core.data.Rgb, alpha: Float) {
        val c = Draw.c(color, alpha)
        val cx = x + w / 2f
        val cy = y + h / 2f
        val s = Math.min(w, h)
        when (id) {
            "bag" -> {
                val bw = s * 0.46f
                val bh = s * 0.40f
                Draw.roundOutline(cx - bw / 2f, cy - bh / 2f + s * 0.05f, bw, bh, 3f, c)
                Draw.line(cx - bw * 0.22f, cy - bh / 2f + s * 0.05f, cx - bw * 0.22f, cy - bh / 2f - s * 0.08f, c)
                Draw.line(cx + bw * 0.22f, cy - bh / 2f + s * 0.05f, cx + bw * 0.22f, cy - bh / 2f - s * 0.08f, c)
                Draw.line(cx - bw * 0.22f, cy - bh / 2f - s * 0.08f, cx + bw * 0.22f, cy - bh / 2f - s * 0.08f, c)
            }

            "craft" -> {
                // A hammer: head across the top, handle down to the right.
                Draw.rect(cx - s * 0.20f, cy - s * 0.22f, s * 0.34f, s * 0.16f, c)
                Draw.lineThick(cx + s * 0.02f, cy - s * 0.08f, cx + s * 0.16f, cy + s * 0.24f, Math.max(2f, s * 0.08f), c)
            }

            "chat" -> {
                Draw.roundOutline(cx - s * 0.24f, cy - s * 0.20f, s * 0.48f, s * 0.34f, 3f, c)
                Draw.triangle(
                    cx - s * 0.12f, cy + s * 0.14f, cx - s * 0.02f, cy + s * 0.14f,
                    cx - s * 0.12f, cy + s * 0.26f, c,
                )
                Draw.circle(cx - s * 0.09f, cy - s * 0.03f, Math.max(1f, s * 0.03f), c)
                Draw.circle(cx, cy - s * 0.03f, Math.max(1f, s * 0.03f), c)
                Draw.circle(cx + s * 0.09f, cy - s * 0.03f, Math.max(1f, s * 0.03f), c)
            }

            "pause" -> {
                Draw.rect(cx - s * 0.12f, cy - s * 0.18f, s * 0.08f, s * 0.36f, c)
                Draw.rect(cx + s * 0.04f, cy - s * 0.18f, s * 0.08f, s * 0.36f, c)
            }

            else -> Draw.rect(cx - s * 0.2f, cy - s * 0.2f, s * 0.4f, s * 0.4f, c)
        }
    }
}
