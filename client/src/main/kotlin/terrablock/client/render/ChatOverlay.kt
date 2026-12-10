package terrablock.client.render

import terrablock.core.network.NetClient

/** Server chat: a bottom-left panel when open, compact toasts when closed. */
object ChatOverlay {

    private var cachedLines = ArrayList<String>()
    private var cachedRevision = -1
    private var cachedWidth = -1f
    private var cachedCount = 0

    private fun lines(width: Float): List<String> {
        val messages = NetClient.chatMessages
        val reset = cachedWidth != width || messages.size < cachedCount ||
            (cachedRevision != NetClient.chatRevision && messages.size == cachedCount)
        if (reset) {
            cachedLines = ArrayList()
            cachedCount = 0
        }
        val wrapWidth = Math.max(1f, width - Theme.px(24f))
        for (i in cachedCount until messages.size) {
            val message = messages[i]
            val wrapped = Fonts.wrap("${message.name}: ${message.text}", wrapWidth, TextRole.CAPTION)
            for ((index, line) in wrapped.withIndex()) {
                cachedLines += if (index == 0) line else "  $line"
            }
        }
        cachedCount = messages.size
        cachedRevision = NetClient.chatRevision
        cachedWidth = width
        return cachedLines
    }

    fun draw(sw: Float, sh: Float) {
        if (!NetClient.connected) return

        if (NetClient.chatOpen) {
            // A panel that belongs in the world, anchored bottom-left.
            val width = Math.min(Theme.px(620f), sw - Theme.XXL * 2)
            val height = Math.min(sh - Theme.XXL * 2, Theme.px(420f))
            val x = Theme.XL
            val y = sh - height - Theme.px(64f)
            val headerH = Theme.px(34f)
            val inputH = Theme.px(32f)

            Draw.round(x, y, width, height, Theme.radius, Draw.c(Theme.surface, 0.96f))
            Draw.roundOutline(x, y, width, height, Theme.radius, Draw.c(Theme.border, 0.95f))
            Draw.round(x, y, width, headerH, Theme.radius, Draw.c(Theme.surfaceHi))
            Draw.text(
                "SERVER CHAT", x + Theme.MD, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), headerH),
                TextRole.CAPTION, Draw.c(Theme.accent),
            )
            Draw.textRight(
                "${NetClient.players.size + 1} players   wheel scroll   Enter send   Esc close",
                x, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), headerH), width - Theme.MD,
                TextRole.CAPTION, Draw.c(Theme.textDim),
            )

            val historyTop = y + headerH + Theme.SM
            val inputY = y + height - inputH - Theme.SM
            val lineHeight = Fonts.size(TextRole.CAPTION) + Theme.px(4f)
            val visibleRows = Math.max(1, Math.floor(((inputY - historyTop - Theme.SM) / lineHeight).toDouble()).toInt())
            val historyLines = lines(width)
            val maxScroll = Math.max(0, historyLines.size - visibleRows)
            NetClient.chatScroll = NetClient.chatScroll.coerceIn(0, maxScroll)
            val first = Math.max(0, historyLines.size - visibleRows - NetClient.chatScroll)
            val last = Math.min(historyLines.size, first + visibleRows)

            Draw.pushScissor(x + Theme.SM, historyTop, width - Theme.MD, inputY - historyTop - Theme.SM)
            if (historyLines.isEmpty()) {
                Draw.text("No messages yet", x + Theme.MD, historyTop, TextRole.CAPTION, Draw.c(Theme.textDim))
            } else {
                for (i in first until last) {
                    Draw.text(
                        historyLines[i], x + Theme.MD, historyTop + (i - first) * lineHeight,
                        TextRole.CAPTION, Draw.c(Theme.text),
                    )
                }
            }
            Draw.popScissor()

            Draw.round(x + Theme.SM, inputY, width - Theme.MD, inputH, Theme.radiusSm, Draw.c(Theme.surfaceLo))
            Draw.roundOutline(x + Theme.SM, inputY, width - Theme.MD, inputH, Theme.radiusSm, Draw.c(Theme.accent, 0.9f))
            Draw.text(
                "> ${NetClient.chatText}_", x + Theme.MD,
                inputY + Fonts.baseline(Fonts.size(TextRole.CAPTION), inputH),
                TextRole.CAPTION, Draw.shade(1f),
            )
            return
        }

        // Toasts: small cards with a type-coloured stripe.
        val toasts = NetClient.chatToasts
        val toastWidth = Math.min(sw - Theme.XXL, Theme.px(420f))
        val start = Math.max(0, toasts.size - 4)
        var y = sh - Theme.px(130f)
        val cards = ArrayList<Triple<Any, List<String>, Float>>()
        var totalHeight = 0f
        for (i in start until toasts.size) {
            val toast = toasts[i]
            val wrapped = Fonts.wrap("${toast.name}: ${toast.text}", toastWidth - Theme.px(20f), TextRole.CAPTION)
            val cardHeight = wrapped.size * (Fonts.size(TextRole.CAPTION) + Theme.XS) + Theme.SM
            cards += Triple(toast, wrapped, cardHeight)
            totalHeight += cardHeight + Theme.XS
        }
        y -= totalHeight
        for ((_, wrapped, cardHeight) in cards) {
            Draw.round(Theme.XL, y, toastWidth, cardHeight, Theme.radiusSm, Draw.c(Theme.bgDeep, 0.86f))
            Draw.round(Theme.XL, y, Theme.px(2.5f), cardHeight, 1f, Draw.c(Theme.accent, 0.9f))
            for ((index, line) in wrapped.withIndex()) {
                Draw.text(
                    line, Theme.XL + Theme.MD,
                    y + Theme.XS + index * (Fonts.size(TextRole.CAPTION) + Theme.XS),
                    TextRole.CAPTION, Draw.c(Theme.text),
                )
            }
            y += cardHeight + Theme.XS
        }
    }

    /** Wrapped line count, used by wheel scrolling. */
    fun lineCount(width: Float): Int = lines(width).size

    fun invalidate() {
        cachedLines = ArrayList()
        cachedCount = 0
        cachedRevision = -1
        cachedWidth = -1f
    }
}
