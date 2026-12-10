package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.data.Rgb

/**
 * Immediate-mode widgets on top of [Draw].
 *
 * Input events arrive before the draw pass, so `mousePressed` arms a one-shot
 * click that the next `button`/`tabs` call consumes. Keyboard focus is resolved
 * the same way: Tab/arrows move a focus index and Enter replays a synthetic
 * click at the focused rect, so every widget only needs its mouse path.
 */
object Widgets {

    enum class Kind { PRIMARY, SECONDARY, GHOST, DANGER }

    private var mouseX = 0f
    private var mouseY = 0f
    // Where the click was actually pressed. `clicked()` hit-tests this instead of
    // the live cursor, so a widget still hits even if the cursor moved between
    // the input event and the draw pass.
    private var pressX = 0f
    private var pressY = 0f
    private var clickArmed = false
    private var clickButton = 0
    private var clickConsumed = true

    private var focusedField: String? = null
    private val buffers = LinkedHashMap<String, String>()
    private val submits = LinkedHashMap<String, () -> Unit>()

    private class FocusTarget(val box: Box)

    private val targets = ArrayList<FocusTarget>()
    private var focusIndex = -1
    private var keyboardFocus = false
    private var pendingActivate: Pair<Float, Float>? = null
    private var wheelDelta = 0

    fun beginFrame(mx: Int, my: Int) {
        mouseX = mx.toFloat()
        mouseY = my.toFloat()
        clickConsumed = !clickArmed
        targets.clear()

        val activate = pendingActivate
        if (activate != null) {
            pendingActivate = null
            mouseX = activate.first
            mouseY = activate.second
            pressX = activate.first
            pressY = activate.second
            clickArmed = true
            clickConsumed = false
            clickButton = 0
        }
    }

    fun endFrame() {
        clickArmed = false
        wheelDelta = 0
    }

    fun mousePressed(mx: Int, my: Int, button: Int) {
        mouseX = mx.toFloat()
        mouseY = my.toFloat()
        pressX = mouseX
        pressY = mouseY
        clickArmed = true
        clickConsumed = false
        clickButton = button
        keyboardFocus = false
        focusIndex = -1
    }

    fun mouseMoved(mx: Int, my: Int) {
        mouseX = mx.toFloat()
        mouseY = my.toFloat()
    }

    fun wheel(delta: Int) {
        wheelDelta = delta
    }

    fun wheelDelta(): Int = wheelDelta

    fun mouse(): Pair<Float, Float> = mouseX to mouseY

    fun over(x: Float, y: Float, w: Float, h: Float): Boolean =
        mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h

    fun over(box: Box): Boolean = over(box.x, box.y, box.w, box.h)

    /** True once per click inside the rect. */
    fun clicked(x: Float, y: Float, w: Float, h: Float, button: Int = 0): Boolean {
        if (!clickArmed || clickConsumed) return false
        if (clickButton != button) return false
        if (pressX < x || pressX > x + w || pressY < y || pressY > y + h) return false
        clickConsumed = true
        return true
    }

    fun clicked(box: Box, button: Int = 0): Boolean = clicked(box.x, box.y, box.w, box.h, button)

    /**
     * Spends the pending click. A tap that already did something (dropped a
     * stack outside the bag) must not also close the panel it landed outside of.
     */
    fun consumeClick() {
        clickConsumed = true
    }

    /** True once for a click that landed outside [box] (tap the backdrop to close). */
    fun clickedOutside(box: Box): Boolean {
        if (!clickArmed || clickConsumed) return false
        if (pressX >= box.x && pressX <= box.right && pressY >= box.y && pressY <= box.bottom) return false
        clickConsumed = true
        return true
    }

    /**
     * The close control every panel gets on a touch screen: a big ✕ in the
     * header. A mouse user keeps Esc, so it is not drawn for them.
     */
    fun closeButton(box: Box, headerH: Float): Boolean {
        val size = Theme.px(44f).coerceAtMost(headerH + Theme.px(10f))
        val x = box.right - size - Theme.MD * 0.5f
        val y = box.y + (headerH - size) / 2f
        val hovered = over(x, y, size, size)
        if (hovered) Draw.round(x, y, size, size, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.9f))
        Draw.roundOutline(
            x, y, size, size, Theme.radiusSm,
            Draw.c(if (hovered) Theme.accent else Theme.border, 0.85f),
        )
        val pad = size * 0.30f
        val color = Draw.c(if (hovered) Theme.text else Theme.textMuted)
        Draw.lineThick(x + pad, y + pad, x + size - pad, y + size - pad, 2f, color)
        Draw.lineThick(x + size - pad, y + pad, x + pad, y + size - pad, 2f, color)
        return clicked(x, y, size, size)
    }

    fun focusReset() {
        focusIndex = -1
        keyboardFocus = false
    }

    // ----------------------------------------------------------------- button --
    fun button(
        x: Float, y: Float, w: Float, h: Float,
        label: String,
        kind: Kind = Kind.SECONDARY,
        enabled: Boolean = true,
        hint: String = "",
    ): Boolean {
        val box = Box(x, y, w, h)
        targets += FocusTarget(box)
        val focused = keyboardFocus && targets.lastIndex == focusIndex
        val hovered = enabled && over(box)

        var fill = when (kind) {
            Kind.PRIMARY -> Theme.accent
            Kind.SECONDARY -> Theme.surfaceHi
            Kind.GHOST -> Theme.surface
            Kind.DANGER -> Theme.dangerBg
        }
        if (!enabled) fill = Theme.surfaceLo
        else if (hovered) fill = when (kind) {
            Kind.PRIMARY -> Theme.accentHover
            Kind.SECONDARY, Kind.GHOST -> Theme.surfaceHi
            Kind.DANGER -> Theme.dangerHover
        }

        Draw.round(x, y, w, h, Theme.radiusSm, Draw.c(fill))
        val borderColor = when {
            focused -> Theme.accent
            hovered -> when (kind) {
                Kind.PRIMARY -> Theme.accent
                Kind.DANGER -> Theme.danger
                else -> Theme.borderHi
            }

            kind == Kind.PRIMARY -> Theme.accent
            kind == Kind.DANGER -> Theme.danger
            else -> Theme.border
        }
        Draw.roundOutline(x, y, w, h, Theme.radiusSm, Draw.c(borderColor, if (focused) 1f else 0.9f))

        val textColor = when {
            !enabled -> Theme.textDim
            kind == Kind.PRIMARY -> Theme.accentInk
            kind == Kind.DANGER -> Theme.danger
            else -> Theme.text
        }
        val size = Fonts.size(TextRole.LABEL)
        // A keycap is noise on a touch screen: there is no key to press.
        val shown = if (terrablock.client.input.Touch.enabled) "" else hint
        val hintW = if (shown.isEmpty()) 0f else Fonts.width(shown, TextRole.CAPTION) + Theme.LG
        Draw.textCentered(label, x - hintW / 2f, y + Fonts.baseline(size, h), w, TextRole.LABEL, Draw.c(textColor))
        if (shown.isNotEmpty()) {
            val cap = Fonts.size(TextRole.CAPTION) + Theme.SM
            Layout.keycap(shown, x + w - hintW + Theme.SM * 0.5f, y + (h - cap) / 2f, cap)
        }

        if (!enabled) return false
        return clicked(box)
    }

    fun button(box: Box, label: String, kind: Kind = Kind.SECONDARY, enabled: Boolean = true, hint: String = ""): Boolean =
        button(box.x, box.y, box.w, box.h, label, kind, enabled, hint)

    /** Legacy call shape kept for screens that still pass a [Style]. */
    class Style(
        var fill: Rgb? = null,
        var hover: Rgb? = null,
        var text: Rgb? = null,
        var disabled: Boolean = false,
        var kind: Kind? = null,
    )

    fun button(
        x: Float, y: Float, w: Float, h: Float,
        label: String,
        style: Style = Style(),
        size: Int = Draw.FONT,
    ): Boolean {
        val kind = style.kind ?: when {
            style.disabled -> Kind.GHOST
            style.fill != null -> Kind.SECONDARY
            else -> Kind.SECONDARY
        }
        val box = Box(x, y, w, h)
        targets += FocusTarget(box)
        val hovered = !style.disabled && over(box)
        val fill = when {
            style.disabled -> Theme.surfaceLo
            hovered -> style.hover ?: when (kind) {
                Kind.PRIMARY -> Theme.accent
                Kind.DANGER -> Theme.dangerBg
                else -> Theme.surfaceHi
            }

            else -> style.fill ?: when (kind) {
                Kind.PRIMARY -> Theme.accent
                Kind.DANGER -> Theme.dangerBg
                else -> Theme.surfaceHi
            }
        }
        Draw.round(x, y, w, h, Theme.radiusSm, Draw.c(fill))
        Draw.roundOutline(
            x, y, w, h, Theme.radiusSm,
            Draw.c(if (hovered) Theme.borderHi else Theme.border, 0.9f),
        )
        val textColor = if (style.disabled) Theme.textDim else style.text ?: Theme.text
        Draw.textCentered(label, x, y + Fonts.baseline(Fonts.size(TextRole.LABEL), h), w, TextRole.LABEL, Draw.c(textColor))
        return if (style.disabled) false else clicked(box)
    }

    fun label(x: Float, y: Float, text: String, size: Int = Draw.FONT, color: Rgb? = null) {
        Draw.text(text, x, y, size, Draw.c(color ?: Theme.text))
    }

    fun muted(x: Float, y: Float, text: String, size: Int = Draw.FONT_SMALL) {
        Draw.text(text, x, y, size, Draw.c(Theme.textMuted))
    }

    fun caption(x: Float, y: Float, text: String, color: Rgb = Theme.textMuted) {
        Draw.text(text, x, y, TextRole.CAPTION, Draw.c(color))
    }

    // ------------------------------------------------------------------- tabs --
    /** Tab strip with a sliding underline; returns the index clicked this frame. */
    fun tabs(
        x: Float, y: Float, w: Float, h: Float,
        labels: List<String>,
        active: Int,
        enabled: BooleanArray? = null,
    ): Int? {
        var result: Int? = null
        val count = labels.size.coerceAtLeast(1)
        val tabW = w / count
        for (index in labels.indices) {
            val tx = x + index * tabW
            val box = Box(tx, y, tabW, h)
            targets += FocusTarget(box)
            val isActive = index == active
            val isEnabled = enabled?.getOrNull(index) ?: true
            val hovered = isEnabled && over(box)
            if (hovered) Draw.round(tx, y, tabW - 2f, h, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.65f))
            val color = when {
                !isEnabled -> Theme.textDim
                isActive -> Theme.text
                hovered -> Theme.text
                else -> Theme.textMuted
            }
            Draw.textCentered(labels[index], tx, y + Fonts.baseline(Fonts.size(TextRole.LABEL), h), tabW - 2f, TextRole.LABEL, Draw.c(color))
            if (isActive) {
                Draw.round(tx + tabW * 0.18f, y + h - Theme.px(3f), tabW * 0.64f - 2f, Theme.px(2.5f), 2f, Draw.c(Theme.accent))
            }
            if (isEnabled && clicked(box)) result = index
        }
        return result
    }

    /** Legacy call shape: the trailing size is ignored in favour of the type scale. */
    fun tabs(x: Float, y: Float, w: Float, h: Float, labels: List<String>, active: Int, size: Int): Int? =
        tabs(x, y, w, h, labels, active)

    /** Dot/underline rail for the station's category list. */
    fun railItem(box: Box, label: String, active: Boolean, badge: String = ""): Boolean {
        targets += FocusTarget(box)
        val hovered = over(box)
        if (active) {
            Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.accent, 0.16f))
            Draw.round(box.x, box.y + Theme.SM, Theme.px(2.5f), box.h - Theme.SM * 2, 2f, Draw.c(Theme.accent))
        } else if (hovered) {
            Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.7f))
        }
        val color = when {
            active -> Theme.accent
            hovered -> Theme.text
            else -> Theme.textMuted
        }
        Draw.text(
            label,
            box.x + Theme.LG, box.y + Fonts.baseline(Fonts.size(TextRole.BODY), box.h),
            TextRole.BODY, Draw.c(color),
        )
        if (badge.isNotEmpty()) {
            Draw.textRight(
                badge, box.x, box.y + Fonts.baseline(Fonts.size(TextRole.CAPTION), box.h),
                box.w - Theme.MD, TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        }
        return clicked(box)
    }

    // -------------------------------------------------------------- text fields --
    fun setField(id: String, value: String) {
        buffers[id] = value
    }

    fun setValue(id: String, value: String) = setField(id, value)

    fun field(id: String): String = buffers[id] ?: ""

    fun focus(id: String) {
        focusedField = id
    }

    fun hasFocus(): Boolean = focusedField != null

    fun focused(): String? = focusedField

    fun blur() {
        focusedField = null
    }

    fun onSubmit(id: String, action: () -> Unit) {
        submits[id] = action
    }

    fun submit(id: String) {
        submits[id]?.invoke()
    }

    fun clearAll() {
        buffers.clear()
        submits.clear()
        focusedField = null
        focusReset()
    }

    /** Text input from `GetCharPressed`; routed to the focused field. */
    fun textInput(text: String) {
        val id = focusedField ?: return
        if (text.isEmpty()) return
        when (id) {
            "worldSeeds" -> {
                val filtered = text.filter { it.isDigit() || it == ',' || it == ' ' || it == '-' }
                buffers[id] = ((buffers[id] ?: "") + filtered).take(60)
            }

            "port", "name" -> {
                val current = buffers[id] ?: ""
                if (id == "port" && current.length >= 5) return
                if (id == "name" && current.length >= 16) return
                if (id == "port" && text.any { !it.isDigit() }) return
                if (id == "name" && text.any { !(it.isLetterOrDigit() || it == '_' || it == '-') }) return
                buffers[id] = current + text
            }

            else -> {
                val current = buffers[id] ?: ""
                if (current.length >= 64) return
                buffers[id] = current + text.filter { !it.isISOControl() }
            }
        }
    }

    /** Returns true when the key was handled by the focused field or the focus system. */
    fun keyPressed(key: Int): Boolean {
        val id = focusedField
        if (id != null) {
            when (key) {
                Raylib.KEY_BACKSPACE -> {
                    val current = buffers[id] ?: ""
                    if (current.isNotEmpty()) buffers[id] = current.dropLast(1)
                    return true
                }

                Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER -> {
                    submit(id)
                    return true
                }

                Raylib.KEY_ESCAPE -> {
                    focusedField = null
                    return true
                }

                Raylib.KEY_TAB -> return true
            }
            return false
        }

        if (targets.isEmpty()) return false
        when (key) {
            Raylib.KEY_TAB -> {
                if (targets.isEmpty()) return true
                keyboardFocus = true
                val shift = Raylib.IsKeyDown(Raylib.KEY_LEFT_SHIFT) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_SHIFT)
                focusIndex = if (focusIndex < 0) {
                    if (shift) targets.lastIndex else 0
                } else {
                    (focusIndex + if (shift) -1 else 1).let { if (it < 0) targets.lastIndex else it % targets.size }
                }
                return true
            }

            Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER, Raylib.KEY_SPACE -> {
                val target = targets.getOrNull(focusIndex) ?: return false
                pendingActivate = target.box.cx to target.box.cy
                return true
            }

            Raylib.KEY_DOWN, Raylib.KEY_RIGHT -> {
                if (!keyboardFocus) return false
                focusIndex = (focusIndex + 1).coerceAtMost(targets.lastIndex)
                return true
            }

            Raylib.KEY_UP, Raylib.KEY_LEFT -> {
                if (!keyboardFocus) return false
                focusIndex = (focusIndex - 1).coerceAtLeast(0)
                return true
            }
        }
        return false
    }

    fun textField(
        id: String, x: Float, y: Float, w: Float, h: Float,
        placeholder: String = "",
        numeric: Boolean = false,
        maxLength: Int = 40,
    ): String {
        val value = buffers.getOrPut(id) { "" }.take(maxLength)
        val focused = focusedField == id
        val box = Box(x, y, w, h)
        if (clicked(box)) focusedField = id
        val hovered = over(box)

        Draw.round(x, y, w, h, Theme.radiusSm, Draw.c(Theme.surfaceLo))
        val border = when {
            focused -> Theme.accent
            hovered -> Theme.borderHi
            else -> Theme.border
        }
        Draw.roundOutline(x, y, w, h, Theme.radiusSm, Draw.c(border, if (focused) 1f else 0.9f))

        val shown = if (value.isEmpty() && !focused) placeholder else value
        val color = if (value.isEmpty() && !focused) Theme.textDim else Theme.text
        val textY = y + Fonts.baseline(Fonts.size(TextRole.BODY), h)
        Draw.text(shown, x + Theme.MD, textY, TextRole.BODY, Draw.c(color))
        if (focused && ((System.currentTimeMillis() / 500) % 2 == 0L)) {
            val caret = Fonts.width(value, TextRole.BODY)
            Draw.rect(x + Theme.MD + caret + 1f, textY, 2f, Fonts.size(TextRole.BODY).toFloat(), Draw.c(Theme.accent))
        }
        return value
    }

    fun numberField(
        id: String, x: Float, y: Float, w: Float, h: Float,
        placeholder: String = "",
    ): Int? = textField(id, x, y, w, h, placeholder, numeric = true, maxLength = 10).trim().toIntOrNull()

    /** Label above a field plus the field itself; returns the box it occupied. */
    fun labelledField(id: String, box: Box, label: String, placeholder: String = "", maxLength: Int = 40): Box {
        Draw.text(label, box.x, box.y, TextRole.CAPTION, Draw.c(Theme.textMuted))
        textField(id, box.x, box.y + Fonts.size(TextRole.CAPTION) + Theme.XS, box.w, Theme.controlH, placeholder, maxLength = maxLength)
        return Box(box.x, box.y + Fonts.size(TextRole.CAPTION) + Theme.XS, box.w, Theme.controlH)
    }

    // ------------------------------------------------------------- controls --
    /** Two-or-more options side by side, the selected one filled with the accent. */
    fun segmented(box: Box, options: List<String>, selected: Int): Int {
        val gap = Theme.XS
        val cellW = (box.w - gap * (options.size - 1)) / options.size
        var chosen = selected
        for (index in options.indices) {
            val x = box.x + index * (cellW + gap)
            val cell = Box(x, box.y, cellW, box.h)
            targets += FocusTarget(cell)
            val active = index == selected
            val hovered = over(cell)
            Draw.round(
                x, box.y, cellW, box.h, Theme.radiusSm,
                Draw.c(if (active) Theme.accent else if (hovered) Theme.surfaceHi else Theme.surfaceLo),
            )
            if (!active) Draw.roundOutline(x, box.y, cellW, box.h, Theme.radiusSm, Draw.c(Theme.border, 0.9f))
            Draw.textCentered(
                options[index], x, box.y + Fonts.baseline(Fonts.size(TextRole.LABEL), box.h), cellW,
                TextRole.LABEL, Draw.c(if (active) Theme.accentInk else Theme.textMuted),
            )
            if (clicked(cell)) chosen = index
        }
        return chosen
    }

    /** Switch with a sliding knob; returns the new value. */
    fun toggle(box: Box, value: Boolean, label: String = ""): Boolean {
        targets += FocusTarget(box)
        val trackW = Theme.px(44f)
        val trackH = Theme.px(20f)
        val knob = trackH - Theme.px(6f)
        val trackX = box.x + box.w - trackW
        val trackY = box.y + (box.h - trackH) / 2f
        val hovered = over(box)

        if (label.isNotEmpty()) {
            Draw.text(label, box.x, box.y + Fonts.baseline(Fonts.size(TextRole.BODY), box.h), TextRole.BODY, Draw.c(if (hovered) Theme.text else Theme.textMuted))
        }
        Draw.round(trackX, trackY, trackW, trackH, trackH / 2f, Draw.c(if (value) Theme.accent else Theme.surfaceLo))
        Draw.roundOutline(trackX, trackY, trackW, trackH, trackH / 2f, Draw.c(if (value) Theme.accent else Theme.border, 0.9f))
        val knobX = if (value) trackX + trackW - knob - Theme.px(3f) else trackX + Theme.px(3f)
        Draw.circle(knobX + knob / 2f, trackY + trackH / 2f, knob / 2f, Draw.c(if (value) Theme.accentInk else Theme.textMuted))
        return if (clicked(box)) !value else value
    }

    /** 0..1 slider; returns the new value. */
    fun slider(box: Box, value: Float, label: String = ""): Float {
        targets += FocusTarget(box)
        val trackH = Theme.px(4f)
        val trackY = box.cy - trackH / 2f
        if (label.isNotEmpty()) {
            Draw.text(label, box.x, box.y - Fonts.size(TextRole.CAPTION) - Theme.XS, TextRole.CAPTION, Draw.c(Theme.textMuted))
        }
        Draw.round(box.x, trackY, box.w, trackH, trackH / 2f, Draw.c(Theme.surfaceLo))
        val knobX = box.x + box.w * value.coerceIn(0f, 1f)
        Draw.round(box.x, trackY, knobX - box.x, trackH, trackH / 2f, Draw.c(Theme.accent))
        Draw.circle(knobX, box.cy, Theme.px(6f), Draw.c(Theme.text))
        if (clickArmed && !clickConsumed && over(box)) {
            clickConsumed = true
            return ((mouseX - box.x) / box.w).coerceIn(0f, 1f)
        }
        return value
    }

    /** A one-line list row: icon slot, title, subtitle, right-side accessories. */
    fun listRow(
        box: Box,
        title: String,
        subtitle: String = "",
        selected: Boolean = false,
        accent: Rgb = Theme.accent,
        onActivate: (() -> Boolean)? = null,
    ): Boolean {
        targets += FocusTarget(box)
        val focused = keyboardFocus && targets.lastIndex == focusIndex
        val hovered = over(box)
        when {
            selected -> Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.surfaceHi))
            hovered -> Draw.round(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.6f))
        }
        if (selected) {
            Draw.round(box.x, box.y + Theme.SM, Theme.px(3f), box.h - Theme.SM * 2, 2f, Draw.c(accent))
        }
        if (focused) {
            Draw.roundOutline(box.x, box.y, box.w, box.h, Theme.radiusSm, Draw.c(Theme.accent, 0.9f))
        }
        Draw.text(
            title, box.x + Theme.LG, box.y + Theme.SM,
            TextRole.BODY, Draw.c(if (hovered || selected) Theme.text else Theme.textMuted),
        )
        if (subtitle.isNotEmpty()) {
            Draw.text(
                subtitle, box.x + Theme.LG, box.y + Theme.SM + Fonts.size(TextRole.BODY) + Theme.XS,
                TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        }
        return if (onActivate != null) onActivate() else clicked(box)
    }
}
