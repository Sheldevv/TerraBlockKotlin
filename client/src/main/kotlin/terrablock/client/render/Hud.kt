package terrablock.client.render

import com.raylib.Raylib
import terrablock.client.input.Touch
import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.data.Rgb
import terrablock.core.network.NetClient

/**
 * The in-game HUD: vitals as pips, a clock arc, the hotbar and the transient
 * prompts. Everything is positioned from the window size and the UI scale, so
 * it composes the same at 720p and 4K.
 */
object Hud {

    private var lastHot = -1
    private var itemLabelTimer = 0.0
    private var day = 1
    private var lastTime = -1.0
    private var lastFrameNanos = System.nanoTime()

    fun reset() {
        lastHot = -1
        itemLabelTimer = 0.0
        day = 1
        lastTime = -1.0
    }

    private fun tickClock() {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) / 1_000_000_000.0).coerceIn(0.0, 0.1)
        lastFrameNanos = now
        if (S.timeOfDay < (lastTime - 0.5)) day++
        lastTime = S.timeOfDay
        if (itemLabelTimer > 0) itemLabelTimer = Math.max(0.0, itemLabelTimer - dt)
    }

    // ---------------------------------------------------------------- hearts --
    private val HEART = arrayOf(
        ".XX.XX.",
        "XXXXXXX",
        "XXXXXXX",
        ".XXXXX.",
        "..XXX..",
        "...X...",
    )

    private fun heart(x: Float, y: Float, fill: Float, size: Float) {
        val cell = size / 7f
        val total = HEART.size * HEART[0].length
        var index = 0
        val filled = Math.round(total * fill.coerceIn(0f, 1f))
        for ((row, line) in HEART.withIndex()) {
            for ((col, c) in line.withIndex()) {
                if (c != 'X') continue
                val on = index < filled
                Draw.rect(
                    x + col * cell, y + row * cell, cell + 0.5f, cell + 0.5f,
                    if (on) Draw.c(Rgb(0.92f, 0.25f, 0.30f)) else Draw.c(Theme.surfaceLo, 0.85f),
                )
                index++
            }
        }
    }

    private fun drumstick(x: Float, y: Float, filled: Boolean, size: Float) {
        val meat = if (filled) Rgb(0.95f, 0.63f, 0.25f) else Theme.surfaceLo
        val bone = if (filled) Rgb(0.88f, 0.83f, 0.72f) else Theme.surfaceLo
        val c = size / 2f
        // Meat on the upper-left, bone pointing to the lower-right.
        Draw.circle(x + c * 0.82f, y + c * 0.78f, c * 0.62f, Draw.c(meat))
        Draw.lineThick(
            x + c * 1.05f, y + c * 1.0f, x + c * 1.62f, y + c * 1.55f,
            Math.max(2f, size * 0.18f), Draw.c(bone),
        )
        Draw.circle(x + c * 1.62f, y + c * 1.55f, c * 0.22f, Draw.c(bone))
    }

    private fun drawVitals() {
        val player = S.player ?: return
        val pip = Theme.px(if (Touch.enabled) 17f else 14f)
        val gap = Theme.px(2f)
        val x0 = Theme.LG
        val y = Theme.LG
        val width = 10 * (pip + gap)

        // Backing plate keeps the pips readable over bright terrain.
        Draw.round(x0 - Theme.XS, y - Theme.XS, width + Theme.XS * 2, pip * 2 + Theme.px(6f), Theme.radiusSm, Draw.c(Theme.bgDeep, 0.35f))

        val hearts = 10
        val perHeart = player.maxHealth.toFloat() / hearts
        for (i in 0 until hearts) {
            val value = (player.health - i * perHeart).coerceIn(0f, perHeart)
            heart(x0 + i * (pip + gap), y, value / perHeart, pip)
        }

        val foodY = y + pip + Theme.px(3f)
        val sticks = 10
        val perStick = player.maxHunger.toFloat() / sticks
        for (i in 0 until sticks) {
            val value = (player.hunger.toFloat() - i * perStick).coerceIn(0f, perStick)
            drumstick(x0 + i * (pip + gap) + pip * 0.1f, foodY, value / perStick >= 0.5f, pip * 0.85f)
        }

        // Worn armor: a small shield and the defense number, next to CREATIVE.
        val badgeY = foodY + pip + Theme.SM
        val defense = S.armorDefense()
        if (defense > 0) {
            val s = pip * 0.75f
            Draw.rect(x0, badgeY + s * 0.15f, s, s * 0.62f, Draw.c(Theme.gold, 0.95f))
            Draw.triangle(
                x0, badgeY + s * 0.62f, x0 + s, badgeY + s * 0.62f, x0 + s / 2f, badgeY + s,
                Draw.c(Theme.gold, 0.95f),
            )
            Draw.text(
                "$defense", x0 + s + Theme.px(4f), badgeY,
                TextRole.CAPTION, Draw.c(Theme.text),
            )
        }
        if (S.creativeMode) {
            val shift = if (defense > 0) pip * 3f else 0f
            Draw.text(
                "CREATIVE", x0 + shift, badgeY,
                TextRole.CAPTION, Draw.c(Theme.info),
            )
        }
    }

    // ----------------------------------------------------------------- clock --
    private fun drawClock(sw: Float) {
        // On a touch screen the pause / chat / craft / bag buttons own this corner.
        val shift = if (Touch.enabled) Theme.px(190f) else 0f
        val center = Pair(sw - Theme.px(46f) - shift, Theme.px(40f))
        val radius = Theme.px(18f)
        Draw.circleOutline(center.first, center.second, radius, Draw.c(Theme.border, 0.9f))

        // Day arc: from dawn (0.0) clockwise; a marker shows the current time.
        val segments = 32
        val isNight = S.timeOfDay < 0.2 || S.timeOfDay > 0.78
        for (i in 0 until segments) {
            val t = i / segments.toFloat()
            val a0 = (-Math.PI / 2 + t * Math.PI * 2).toFloat()
            val a1 = (-Math.PI / 2 + (t + 1f / segments) * Math.PI * 2).toFloat()
            val lit = t <= S.timeOfDay
            val color = when {
                !lit -> Theme.surfaceHi
                isNight -> Rgb(0.35f, 0.45f, 0.75f)
                else -> Theme.gold
            }
            Draw.lineThick(
                center.first + Math.cos(a0.toDouble()).toFloat() * (radius - 3f),
                center.second + Math.sin(a0.toDouble()).toFloat() * (radius - 3f),
                center.first + Math.cos(a1.toDouble()).toFloat() * (radius - 3f),
                center.second + Math.sin(a1.toDouble()).toFloat() * (radius - 3f),
                2f,
                Draw.c(color),
            )
        }

        val angle = (-Math.PI / 2 + S.timeOfDay * Math.PI * 2)
        val mx = center.first + Math.cos(angle).toFloat() * radius
        val my = center.second + Math.sin(angle).toFloat() * radius
        Draw.circle(mx, my, Theme.px(3f), Draw.c(if (isNight) Rgb(0.75f, 0.82f, 1f) else Theme.gold))

        val phase = when {
            S.bloodMoon && isNight -> "BLOOD MOON"
            S.timeOfDay < 0.2 -> "NIGHT"
            S.timeOfDay < 0.3 -> "DAWN"
            S.timeOfDay > 0.78 -> "DUSK"
            S.timeOfDay > 0.7 -> "EVENING"
            else -> "DAY"
        }
        Draw.textRight(
            phase, 0f, center.second + radius + Theme.MD, sw - Theme.LG - shift,
            TextRole.CAPTION, Draw.c(if (S.bloodMoon) Theme.danger else Theme.textMuted),
        )
    }

    // ---------------------------------------------------------------- hotbar --
    // ------------------------------------------------------- hotbar clicks --
    /** Screen rect of each hotbar slot from the last draw, for click-to-select. */
    private class HotSlot(val index: Int, val x: Float, val y: Float, val size: Float)

    private val hotSlots = ArrayList<HotSlot>()

    /** The hotbar slot under a screen point, or null. */
    fun hotbarSlotAt(mx: Float, my: Float): Int? {
        for (slot in hotSlots) {
            if (mx >= slot.x && mx <= slot.x + slot.size &&
                my >= slot.y && my <= slot.y + slot.size
            ) {
                return slot.index
            }
        }
        return null
    }

    private fun drawHotbar(sw: Float, sh: Float) {
        val player = S.player ?: return
        hotSlots.clear()
        if (lastHot != player.inv.hot) {
            if (lastHot != -1) itemLabelTimer = 1.6
            lastHot = player.inv.hot
        }

        val n = 10
        // A finger needs a wider slot than a mouse cursor does.
        val size = Theme.px(if (Touch.enabled) 52f else 42f)
        val gap = Theme.px(4f)
        val total = n * size + (n - 1) * gap
        val x0 = (sw - total) / 2f
        val y = sh - size - Theme.MD

        // One backing plate behind the whole bar, then the slots.
        Draw.round(x0 - Theme.XS, y - Theme.XS, total + Theme.XS * 2, size + Theme.XS * 2, Theme.radiusSm + 2f, Draw.c(Theme.bgDeep, 0.55f))

        for (i in 1..n) {
            val x = x0 + (i - 1) * (size + gap)
            hotSlots += HotSlot(i, x, y, size)
            val selected = i == player.inv.hot
            Draw.round(x, y, size, size, Theme.radiusSm, Draw.c(if (selected) Theme.surfaceHi else Theme.surfaceLo, 0.92f))
            Draw.roundOutline(
                x, y, size, size, Theme.radiusSm,
                Draw.c(if (selected) Theme.gold else Theme.border, if (selected) 1f else 0.8f),
            )
            if (selected) {
                Draw.roundOutline(x - Theme.px(2f), y - Theme.px(2f), size + Theme.px(4f), size + Theme.px(4f), Theme.radiusSm + 2f, Draw.c(Theme.gold, 0.35f))
            }
            val stack = player.inv[i]
            if (stack != null) {
                Icons.drawIcon(stack.id, x + size / 2f, y + size / 2f - Theme.px(1f), size * 0.62f)
                if (stack.count > 1) {
                    Draw.textRight("${stack.count}", x, y + size - Fonts.size(TextRole.CAPTION) - Theme.px(2f), size - Theme.px(2f), TextRole.CAPTION, Draw.shade(1f))
                }
            }
            Draw.text("${i % 10}", x + Theme.px(3f), y + Theme.px(2f), TextRole.CAPTION, Draw.c(Theme.textDim))
        }

        // Item name only right after a slot change.
        val held = player.inv[player.inv.hot]
        if (held != null && itemLabelTimer > 0) {
            val alpha = Math.min(1.0, itemLabelTimer / 0.5).toFloat()
            val label = S.displayName(held.id)
            Draw.textCentered(label, 0f, y - Fonts.size(TextRole.BODY) - Theme.MD, sw, TextRole.BODY, Draw.c(Theme.text, alpha))
        }
    }

    // ------------------------------------------------------------------ misc --
    private fun drawMining(sw: Float, sh: Float) {
        val target = S.miningTarget ?: return
        if (S.miningProgress <= 0) return
        val type = (if (target.bg) S.bgBlocks else S.blocks)[S.key(target.x, target.y)]?.type
        val hard = type?.let { S.blockDefs[it]?.hard } ?: 1.0
        val pct = Math.min(1.0, S.miningProgress / hard).toFloat()

        val bx = (target.x - S.camera.x.toFloat() + sw / 2f)
        val by = (target.y - S.camera.y.toFloat() + sh / 2f)
        val g = Cfg.GRID.toFloat()
        val stage = Math.min(3, 1 + Math.floor(pct * 3.0).toInt())
        val crack = Draw.c(0f, 0f, 0f, 0.45f)
        for (i in 0 until stage) {
            val o = g * (0.18f + i * 0.22f)
            Draw.line(bx + o, by + g * 0.12f, bx + o + g * 0.10f, by + g * 0.42f, crack)
            Draw.line(bx + o + g * 0.10f, by + g * 0.42f, bx + o - g * 0.06f, by + g * 0.85f, crack)
            Draw.line(bx + g * 0.12f, by + o, bx + g * 0.5f, by + o + g * 0.12f, crack)
        }
        Draw.rectOutline(bx, by, g, g, Draw.c(Theme.textDim, 0.55f))
    }

    fun draw(sw: Float, sh: Float) {
        tickClock()
        S.tooltipText = null

        drawVitals()
        drawClock(sw)
        drawHotbar(sw, sh)
        drawMining(sw, sh)

        S.interactHint?.let {
            val text = "[E]  $it"
            val w = Fonts.width(text, TextRole.CAPTION) + Theme.XL
            val h = Fonts.size(TextRole.CAPTION) + Theme.px(8f)
            val x = (sw - w) / 2f
            val y = sh - Theme.px(42f) - Theme.px(42f) - h - Theme.LG
            Draw.round(x, y, w, h, h / 2f, Draw.c(Theme.bgDeep, 0.85f))
            Draw.roundOutline(x, y, w, h, h / 2f, Draw.c(Theme.border, 0.9f))
            Draw.textCentered(text, x, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), h), w, TextRole.CAPTION, Draw.c(Theme.textMuted))
        }

        if (S.backgroundMode) {
            Draw.textCentered(
                "BACKGROUND LAYER", 0f, Theme.px(96f), sw,
                TextRole.CAPTION, Draw.c(Theme.info),
            )
        }

        if (S.messageTimer > 0) {
            val alpha = Math.min(1.0, S.messageTimer).toFloat()
            Draw.textCentered(
                S.messageText, 0f, sh - Theme.px(96f), sw,
                TextRole.BODY, Draw.c(Theme.gold, alpha),
            )
        }

        if (S.debugMode) {
            val player = S.player
            // Plain concatenation, not `%.0f`: the browser build's formatter has
            // no floating-point conversions and would throw.
            val px = Math.round(player?.x ?: 0.0)
            val py = Math.round(player?.y ?: 0.0)
            // The touch controls own the lower half, so the readout moves up.
            val lineY = if (Touch.enabled) Theme.px(150f) else S.viewHeight - Theme.px(200f)
            Draw.text(
                "xy $px,$py  chunks ${S.loadedChunks.size}  drops ${S.drops.size}" +
                    "  foes ${S.enemies.size}  fps ${Raylib.GetFPS()}  seed ${S.currentSeed}",
                Theme.LG, lineY, TextRole.CAPTION, Draw.c(Theme.textMuted),
            )
        }

        if (!S.inventoryOpen && !S.stationOpen && !S.paused && !Touch.enabled) {
            Draw.textRight(
                "F1 help",
                Theme.LG, sh - Theme.XXL - Theme.SM, sw - Theme.LG * 2,
                TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        }
    }

    fun drawTooltip() {
        val text = S.tooltipText ?: return
        val w = Fonts.width(text, TextRole.CAPTION) + Theme.MD
        val h = Fonts.size(TextRole.CAPTION) + Theme.px(7f)
        val mx = S.tooltipX
        val my = S.tooltipY
        Draw.round(mx, my, w, h, Theme.radiusSm, Draw.c(Theme.bgDeep, 0.96f))
        Draw.roundOutline(mx, my, w, h, Theme.radiusSm, Draw.c(Theme.borderHi, 0.8f))
        Draw.text(text, mx + Theme.px(6f), my + Theme.px(3f), TextRole.CAPTION, Draw.shade(1f))
    }

    /** Chat toasts are drawn by [ChatOverlay]; this is the connection badge only. */
    fun multiplayerBadge(sw: Float, sh: Float) {
        if (!NetClient.connected) return
        val text = "ONLINE  ${NetClient.players.size + 1} PLAYERS"
        val w = Fonts.width(text, TextRole.CAPTION) + Theme.LG
        val h = Fonts.size(TextRole.CAPTION) + Theme.px(6f)
        // The touch controls live in the bottom-right, so the badge moves aside.
        val x = if (Touch.enabled) Theme.LG else sw - w - Theme.LG
        Draw.round(x, sh - Theme.px(46f) - h, w, h, h / 2f, Draw.c(Theme.accentDark, 0.8f))
        Draw.textCentered(text, x, sh - Theme.px(46f) - h + Fonts.baseline(Fonts.size(TextRole.CAPTION), h), w, TextRole.CAPTION, Draw.c(Theme.accent))
    }
}
