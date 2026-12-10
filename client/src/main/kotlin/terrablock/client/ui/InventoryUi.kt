package terrablock.client.ui

import terrablock.client.input.Touch
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.S

/** Stand-alone player inventory overlay (`E` / `Tab`, or the Bag button on touch). */
object InventoryUi {

    fun draw(sw: Float, sh: Float) {
        Draw.rect(0f, 0f, sw, sh, Draw.c(Theme.bgDeep, 0.72f))

        // A finger needs bigger cells, so the bag uses the height it can get.
        SlotUi.autoScale(
            sw, sh,
            widthBudget = sw * 0.94f,
            heightBudget = if (Touch.enabled) sh * 0.80f else sh * 0.62f,
        )

        val content = SlotUi.measure(armor = true)
        val detailH = Fonts.size(TextRole.BODY) + Theme.LG
        val pw = content.width + SlotUi.PADDING * 2
        val ph = SlotUi.HEADER + content.height + detailH + Theme.MD
        val px = (sw - pw) / 2f
        val py = Math.max(Theme.LG, (sh - ph) / 2f)

        val inner = Layout.panel(
            Box(px, py, pw, ph),
            "Inventory",
            if (S.creativeMode) "creative" else if (Touch.enabled) "tap to move" else "drag to move",
        )

        SlotUi.beginFrame()
        SlotUi.drawPlayerInventory(inner.x, inner.y, armor = true)

        // Detail strip: what is under the cursor, a Sort button, and a hint.
        val stripY = inner.y + content.height + Theme.MD
        Draw.rect(inner.x, stripY, inner.w, detailH, Draw.c(Theme.surfaceLo))
        val sortW = Theme.px(92f)
        val hovered = SlotUi.hovered
        if (Widgets.button(
                inner.right - sortW - Theme.SM, stripY + (detailH - Theme.px(28f)) / 2f,
                sortW, Theme.px(28f), "Sort", Widgets.Kind.SECONDARY,
            )
        ) {
            SlotUi.sortInventory()
            S.showMsg("Bag sorted", 1.0)
        }

        if (hovered != null) {
            Draw.text(
                S.displayName(hovered.id), inner.x + Theme.MD,
                stripY + Fonts.baseline(Fonts.size(TextRole.BODY), detailH),
                TextRole.BODY, Draw.c(Theme.text),
            )
            Draw.textRight(
                if (hovered.count > 1) "${hovered.count} in stack" else hovered.id,
                inner.x, stripY + Fonts.baseline(Fonts.size(TextRole.CAPTION), detailH),
                inner.w - Theme.MD - sortW - Theme.SM, TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        } else {
            val defense = S.armorDefense()
            val hint = if (Touch.enabled) {
                if (defense > 0) "Armor $defense   -   tap to move"
                else "Tap to move, tap outside to drop"
            } else if (defense > 0) {
                "Armor defense $defense   -   left click moves, right click splits"
            } else {
                "Left click moves a stack, right click splits it"
            }
            Draw.text(
                Fonts.ellipsize(hint, inner.w - Theme.MD * 2 - sortW - Theme.SM, TextRole.CAPTION),
                inner.x + Theme.MD, stripY + Fonts.baseline(Fonts.size(TextRole.CAPTION), detailH),
                TextRole.CAPTION, Draw.c(Theme.textDim),
            )
        }

        // With a stack in the hand an outside tap drops it instead of closing.
        val tappedClose = Layout.closeTapped()
        val tappedOutside = S.heldStack == null && Layout.outsideTapped()
        if (tappedClose || tappedOutside) close()
    }

    private fun close() {
        S.returnHeldStack()
        S.inventoryOpen = false
        Touch.stopAll()
    }

    fun mousePressed(x: Float, y: Float, button: Int) {
        SlotUi.click(x, y, button)
    }
}
