package terrablock.client.ui

import terrablock.client.input.Touch
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.data.Rgb

/** A rect with layout helpers; every position is in screen pixels. */
class Box(val x: Float, val y: Float, val w: Float, val h: Float) {

    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val cx: Float get() = x + w / 2f
    val cy: Float get() = y + h / 2f

    fun inset(p: Float): Box = Box(x + p, y + p, w - 2 * p, h - 2 * p)
    fun inset(dx: Float, dy: Float): Box = Box(x + dx, y + dy, w - 2 * dx, h - 2 * dy)
    fun padLeft(p: Float): Box = Box(x + p, y, w - p, h)
    fun padRight(p: Float): Box = Box(x, y, w - p, h)
    fun padTop(p: Float): Box = Box(x, y + p, w, h - p)

    /** Top strip of [height], rest below it. */
    fun cutTop(height: Float): Pair<Box, Box> =
        Box(x, y, w, height) to Box(x, y + height, w, h - height)

    fun cutBottom(height: Float): Pair<Box, Box> =
        Box(x, y, w, h - height) to Box(x, y + h - height, w, height)

    fun cutLeft(width: Float): Pair<Box, Box> =
        Box(x, y, width, h) to Box(x + width, y, w - width, h)

    fun cutRight(width: Float): Pair<Box, Box> =
        Box(x, y, w - width, h) to Box(x + w - width, y, width, h)

    fun inside(mx: Float, my: Float): Boolean = mx >= x && mx <= right && my >= y && my <= bottom
}

/** Panels, dialogs, chips and the other non-interactive chrome. */
object Layout {

    fun centered(sw: Float, sh: Float, w: Float, h: Float): Box =
        Box((sw - w) / 2f, (sh - h) / 2f, w, h)

    fun column(x: Float, y: Float, w: Float, rowH: Float, gap: Float, count: Int): List<Box> =
        (0 until count).map { Box(x, y + it * (rowH + gap), w, rowH) }

    fun grid(x: Float, y: Float, cell: Float, gap: Float, cols: Int, count: Int): List<Box> =
        (0 until count).map {
            Box(x + (it % cols) * (cell + gap), y + (it / cols) * (cell + gap), cell, cell)
        }

    // ---------------------------------------------------------------- panel --
    /**
     * The standard panel: a shadow, a surface, a hairline border, an optional
     * title bar with a hint on the right and a separator under it.
     *
     * Returns the box content should be drawn into.
     */
    private var lastPanel: Box? = null

    /** The panel drawn this frame, so a tap can be tested against it. */
    fun panelBox(): Box? = lastPanel
    private var closeHit = false
    private var panelKey = ""
    private var panelFrames = 0
    private var panelShownAt = 0L

    /** True once after the panel's ✕ was pressed. */
    fun closeTapped(): Boolean {
        val hit = closeHit
        closeHit = false
        return hit
    }

    /**
     * True once when the player tapped the dimmed area around the last panel.
     *
     * Ignored on the frame a panel appears: the tap that opened it is still
     * armed, and closing on that same tap would make the panel flash and vanish.
     */
    fun outsideTapped(): Boolean {
        // The tap that opened the panel also lands outside it. Ignore outside
        // taps for a moment, so a bag button cannot open and close in one tap.
        if (panelFrames < 2) return false
        if (System.currentTimeMillis() - panelShownAt < 400L) return false
        val box = lastPanel ?: return false
        return Widgets.clickedOutside(box)
    }

    fun panel(
        box: Box,
        title: String = "",
        hint: String = "",
        accent: Rgb = Theme.accent,
        pad: Float = Theme.LG,
    ): Box {
        lastPanel = box
        // A stable identity, so a panel drawn every frame is not "new" each time.
        val key = "$title:${box.x.toInt()}:${box.y.toInt()}:${box.w.toInt()}:${box.h.toInt()}"
        if (key == panelKey) {
            panelFrames++
        } else {
            panelKey = key
            panelFrames = 0
            panelShownAt = System.currentTimeMillis()
        }
        // Drop shadow: three offsets, cheap and reads as elevation.
        Draw.round(box.x + 2f, box.y + 4f, box.w, box.h, Theme.radius, Draw.c(0f, 0f, 0f, 0.22f))
        Draw.round(box.x, box.y, box.w, box.h, Theme.radius, Draw.c(Theme.surface, 0.97f))
        Draw.roundOutline(box.x, box.y, box.w, box.h, Theme.radius, Draw.c(Theme.border, 0.9f))

        if (title.isEmpty()) return box.inset(pad)

        val headerH = Theme.px(38f)
        // Accent tab on the left edge of the header.
        Draw.round(box.x + Theme.MD, box.y + Theme.MD + 2f, Theme.px(4f), headerH - Theme.MD * 2 - 4f, 2f, Draw.c(accent))
        val labelSize = Fonts.size(TextRole.LABEL)
        Draw.text(
            title.uppercase(),
            box.x + Theme.MD + Theme.px(12f), box.y + Fonts.baseline(labelSize, headerH),
            TextRole.LABEL, Draw.c(Theme.text),
        )
        // A phone has no Esc, so every panel carries its own ✕ instead of a
        // keyboard hint. The hint stays for a mouse and a keyboard.
        if (Touch.enabled) {
            if (Widgets.closeButton(box, headerH)) closeHit = true
        } else if (hint.isNotEmpty()) {
            Draw.textRight(
                hint, box.x, box.y + Fonts.baseline(Fonts.size(TextRole.CAPTION), headerH),
                box.w - Theme.LG, TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        }
        Draw.rect(box.x + Theme.LG, box.y + headerH, box.w - Theme.LG * 2, 1f, Draw.c(Theme.border, 0.85f))
        return Box(box.x + pad, box.y + headerH + pad * 0.6f, box.w - pad * 2, box.h - headerH - pad * 0.6f - pad)
    }

    /** A modal card over a dimmed screen. Returns the content box. */
    fun modal(sw: Float, sh: Float, w: Float, h: Float, title: String = "", accent: Rgb = Theme.accent): Box {
        Draw.rect(0f, 0f, sw, sh, Draw.c(0f, 0f, 0f, 0.55f))
        return panel(centered(sw, sh, w, h), title, "", accent, Theme.XL)
    }

    // ----------------------------------------------------------------- chips --
    /** Small tinted badge, e.g. `Survival`, `Core mod`. */
    fun pill(text: String, x: Float, y: Float, color: Rgb, textColor: Rgb? = null, height: Float = 0f): Float {
        val h = if (height > 0f) height else Fonts.size(TextRole.CAPTION) + Theme.XS
        val w = Fonts.width(text, TextRole.CAPTION) + Theme.MD
        Draw.round(x, y, w, h, h / 2f, Draw.c(color, 0.20f))
        Draw.roundOutline(x, y, w, h, h / 2f, Draw.c(color, 0.55f))
        Draw.text(text, x + Theme.SM - 1f, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), h), TextRole.CAPTION, Draw.c(textColor ?: color))
        return w
    }

    /** Keycap chip, e.g. `F1` or `Esc`. */
    fun keycap(text: String, x: Float, y: Float, height: Float = 0f): Float {
        val h = if (height > 0f) height else Fonts.size(TextRole.CAPTION) + Theme.SM
        val w = Fonts.width(text, TextRole.CAPTION) + Theme.MD
        Draw.round(x, y, w, h, Theme.radiusSm, Draw.c(Theme.surfaceHi))
        Draw.roundOutline(x, y, w, h, Theme.radiusSm, Draw.c(Theme.border, 0.9f))
        Draw.text(text, x + Theme.SM - 1f, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), h), TextRole.CAPTION, Draw.c(Theme.textMuted))
        return w
    }

    /** Rounded soft separator. */
    fun divider(x: Float, y: Float, w: Float) {
        Draw.rect(x, y, w, 1f, Draw.c(Theme.border, 0.65f))
    }

    /** 1px scroll rail with a proportional thumb; hidden when it all fits. */
    fun scrollRail(x: Float, y: Float, h: Float, offset: Int, visible: Int, total: Int) {
        if (total <= visible || visible <= 0) return
        val railW = Theme.px(4f)
        Draw.round(x, y, railW, h, railW / 2f, Draw.c(Theme.surfaceLo))
        val frac = visible.toFloat() / total
        val thumbH = Math.max(Theme.px(18f), h * frac)
        val maxScroll = (total - visible).coerceAtLeast(1)
        val t = (offset.toFloat() / maxScroll).coerceIn(0f, 1f)
        val thumbY = y + (h - thumbH) * t
        Draw.round(x, thumbY, railW, thumbH, railW / 2f, Draw.c(Theme.textDim, 0.9f))
    }

    /** Wrapped paragraph; returns the height it used. */
    fun paragraph(
        text: String,
        box: Box,
        role: TextRole = TextRole.CAPTION,
        color: Rgb = Theme.textMuted,
        lineGap: Float = Theme.XS,
    ): Float {
        val lineH = Fonts.size(role) + Theme.px(3f)
        var y = box.y
        for (line in Fonts.wrap(text, box.w, role)) {
            Draw.text(line, box.x, y, role, Draw.c(color))
            y += lineH + lineGap
        }
        return y - box.y
    }

    /** Faint dotted texture used behind large empty areas. */
    fun speckle(x: Float, y: Float, w: Float, h: Float, color: Rgb, alpha: Float = 0.12f, step: Float = 24f) {
        val s = Theme.px(step).coerceAtLeast(8f)
        var py = y
        while (py < y + h) {
            var px = x
            while (px < x + w) {
                Draw.rect(px, py, 1f, 1f, Draw.c(color, alpha))
                px += s
            }
            py += s
        }
    }
}
