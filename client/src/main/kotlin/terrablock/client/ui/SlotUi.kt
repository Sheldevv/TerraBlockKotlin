package terrablock.client.ui

import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.Icons
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.S
import terrablock.core.data.Armor
import terrablock.core.data.Rgb
import terrablock.core.model.ItemStack

/**
 * Shared slot registry and click behaviour for every inventory-like UI,
 * ported from `src/ui/slot.lua`.
 *
 * Panels register their slots while drawing; mouse presses are dispatched to
 * the registry, so the "held stack" rules live in exactly one place.
 */
object SlotUi {

    /** The hotbar is always one row of ten; the grid above it may use more. */
    const val MIN_COLS = 10

    /** Past this the grid reads as a wall of tiles rather than a bag. */
    private const val MAX_COLS = 16

    /** Columns the inventory grid currently uses (>= [MIN_COLS]). */
    var COLS = MIN_COLS
        private set

    private var gridRows = 1

    private const val BASE_SLOT = 44f
    private const val BASE_GAP = 4f
    private const val BASE_PADDING = 20f
    private const val BASE_HEADER = 40f
    private const val BASE_FOOTER = 30f

    var SLOT = BASE_SLOT
        private set
    var GAP = BASE_GAP
        private set
    var PADDING = BASE_PADDING
        private set
    var HEADER = BASE_HEADER
        private set
    var FOOTER = BASE_FOOTER
        private set
    var scale = 1f
        private set

    private class Entry(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val get: () -> ItemStack?,
        val set: (ItemStack?) -> Unit,
        val kind: String,
        val readonly: Boolean,
        val accepts: (ItemStack?) -> Boolean,
    )

    private val frame = ArrayList<Entry>()

    /** Currently hovered slot contents, for the panels' detail strip. */
    var hovered: ItemStack? = null
        private set

    /**
     * Chooses a slot count per row and a scale that fits the window.
     *
     * The grid widens before it shrinks: a 180-slot creative bag becomes more
     * columns on a wide window and smaller cells only when the height budget is
     * exhausted. [widthBudget] and [heightBudget] let a screen reserve room for
     * its own chrome (the station needs a rail and a list next to the inventory).
     */
    fun autoScale(
        sw: Float,
        sh: Float,
        widthBudget: Float = sw * 0.90f,
        heightBudget: Float = sh * 0.62f,
    ): Float {
        val total = S.totalSlots()
        // A finger needs a bigger cell than a mouse pointer: on touch the cells
        // may grow past the desktop ceiling, and the grid uses fewer columns.
        val ceiling = if (terrablock.client.input.Touch.enabled) 1.85f
        else Math.min(terrablock.client.render.Theme.uiScale, 1.2f)
        var s = ceiling
        while (s > 0.56f && gridHeight(total, widthBudget, s) > heightBudget) s -= 0.04f
        setScale(s)
        val (cols, rows) = columnsFor(total, widthBudget, s)
        COLS = cols
        gridRows = rows
        return scale
    }

    private fun columnsFor(total: Int, widthBudget: Float, s: Float): Pair<Int, Int> {
        val cell = BASE_SLOT * s
        val gap = Math.max(2f, BASE_GAP * s)
        val pad = BASE_PADDING * s
        val usable = Math.max(cell * MIN_COLS, widthBudget - pad * 2f)
        val fit = Math.floor(((usable + gap) / (cell + gap)).toDouble()).toInt()
        val maxCols = maxColsFor(total)
        val minCols = Math.min(MIN_COLS, maxCols)
        val cols = fit.coerceIn(minCols, maxCols).coerceAtMost(Math.max(minCols, total))
        val rows = Math.ceil((total - MIN_COLS).toDouble() / cols).toInt()
        return cols to rows
    }

    /** A phone gets a narrower, taller bag so each cell stays finger sized. */
    private fun maxColsFor(total: Int): Int =
        if (terrablock.client.input.Touch.enabled) (if (total <= 60) 8 else 12) else MAX_COLS

    /** Grid rows plus the hotbar row, in pixels at scale [s]. */
    private fun gridHeight(total: Int, widthBudget: Float, s: Float): Float {
        val (_, rows) = columnsFor(total, widthBudget, s)
        val cell = BASE_SLOT * s
        val gap = Math.max(2f, BASE_GAP * s)
        return (rows + 1) * (cell + gap)
    }

    fun setScale(value: Float) {
        val s = value.coerceIn(0.55f, 1.5f)
        scale = s
        SLOT = Math.floor((BASE_SLOT * s).toDouble()).toFloat()
        GAP = Math.max(2f, Math.floor((BASE_GAP * s).toDouble()).toFloat())
        PADDING = Math.floor((BASE_PADDING * s).toDouble()).toFloat()
        HEADER = Math.floor((BASE_HEADER * s).toDouble()).toFloat()
        FOOTER = Math.floor((BASE_FOOTER * s).toDouble()).toFloat()
    }

    fun beginFrame() {
        frame.clear()
        hovered = null
    }

    fun register(
        x: Float, y: Float, w: Float, h: Float,
        get: () -> ItemStack?,
        set: (ItemStack?) -> Unit,
        kind: String = "inv",
        readonly: Boolean = false,
        accepts: (ItemStack?) -> Boolean = { true },
    ) {
        frame += Entry(x, y, w, h, get, set, kind, readonly, accepts)
    }

    private fun slotAt(mx: Float, my: Float): Entry? =
        frame.firstOrNull { mx >= it.x && mx <= it.x + it.w && my >= it.y && my <= it.y + it.h }

    fun click(mx: Float, my: Float, button: Int): Boolean {
        val entry = slotAt(mx, my) ?: return false
        activate(entry, button)
        return true
    }

    // -------------------------------------------------------- tap to carry --
    // One rule for a mouse and for a finger: a press picks a stack up, and the
    // next press puts it down. A finger has nothing extra to learn; a stack that
    // leaves the bag is dropped in the world by `Game.dropCarriedOrSelected`.

    private fun activate(entry: Entry, button: Int) {
        val current = entry.get()
        val set = entry.set

        if (entry.readonly) {
            if (button == 1) {
                if (S.heldStack == null && current != null) {
                    S.heldStack = current
                    set(null)
                }
            } else if (button == 2) {
                if (S.heldStack == null && current != null) {
                    val half = Math.ceil(current.count / 2.0).toInt()
                    if (half >= current.count) {
                        S.heldStack = current
                        set(null)
                    } else {
                        S.heldStack = ItemStack(current.id, half)
                        current.count -= half
                        set(current)
                    }
                }
            }
            return
        }

        val held = S.heldStack

        // A slot that only takes one kind of item (armor) refuses the rest, and
        // the cursor keeps what it held.
        val incoming = when (button) {
            1, 2 -> if (button == 2 && held != null) ItemStack(held.id, 1) else held
            else -> null
        }
        if (incoming != null && !entry.accepts(incoming)) {
            S.showMsg("That piece does not fit here", 1.4)
            return
        }

        when (button) {
            1 -> {
                if (held != null && current != null && current.id == held.id && !S.isTool(current.id)) {
                    val space = S.maxStack(current.id) - current.count
                    if (space > 0) {
                        val move = Math.min(space, held.count)
                        current.count += move
                        held.count -= move
                        if (held.count <= 0) S.heldStack = null
                        set(current)
                        return
                    }
                }
                set(held)
                S.heldStack = current
            }

            2 -> {
                if (held != null && current == null) {
                    set(ItemStack(held.id, 1))
                    held.count -= 1
                    if (held.count <= 0) S.heldStack = null
                } else if (held != null && current != null && current.id == held.id) {
                    current.count += 1
                    held.count -= 1
                    set(current)
                    if (held.count <= 0) S.heldStack = null
                } else if (held == null && current != null) {
                    val half = Math.ceil(current.count / 2.0).toInt()
                    if (half >= current.count) {
                        S.heldStack = current
                        set(null)
                    } else {
                        S.heldStack = ItemStack(current.id, half)
                        current.count -= half
                        set(current)
                    }
                }
            }
        }
    }

    /** Draws one slot box plus its contents; hover state feeds the detail strip. */
    fun drawSlot(x: Float, y: Float, content: ItemStack?, highlight: Boolean = false) {
        val hover = Widgets.over(x, y, SLOT, SLOT)
        val fill = if (hover) Theme.surfaceHi else Theme.surfaceLo
        Draw.round(x, y, SLOT, SLOT, Theme.radiusSm, Draw.c(fill))
        Draw.roundOutline(
            x, y, SLOT, SLOT, Theme.radiusSm,
            Draw.c(if (hover) Theme.borderHi else Theme.border, 0.85f),
        )
        if (highlight) {
            Draw.roundOutline(x - 1f, y - 1f, SLOT + 2f, SLOT + 2f, Theme.radiusSm, Draw.c(Theme.gold, 0.9f))
        }

        if (content != null) {
            val iconSize = Math.floor((SLOT * 0.62).toDouble()).toFloat()
            Icons.drawIcon(content.id, x + SLOT / 2f, y + SLOT / 2f - Theme.px(1f), iconSize)
            if (content.count > 1) {
                val label = content.count.toString()
                val tw = Fonts.width(label, TextRole.CAPTION)
                Draw.round(x + SLOT - tw - Theme.px(3f), y + SLOT - Fonts.size(TextRole.CAPTION) - Theme.px(1f), tw + Theme.px(3f), Fonts.size(TextRole.CAPTION) + Theme.px(1f), 2f, Draw.c(0f, 0f, 0f, 0.55f))
                Draw.textRight(label, x, y + SLOT - Fonts.size(TextRole.CAPTION) - Theme.px(1f), SLOT - Theme.px(3f), TextRole.CAPTION, Draw.shade(1f))
            }
            if (hover) {
                hovered = content
                S.tooltipText = S.displayName(content.id) + if (content.count > 1) " x${content.count}" else ""
                val (mx, my) = Widgets.mouse()
                S.tooltipX = mx + 12f
                S.tooltipY = my + 12f
            }
        }
    }

    /** The hotbar/quick-bar variant: selected slots get the gold ring. */
    fun drawQuickSlot(x: Float, y: Float, content: ItemStack?, selected: Boolean) {
        drawSlot(x, y, content, highlight = selected)
    }

    // --------------------------------------------------------------- layout --
    data class Measure(val width: Float, val height: Float, val rows: Int)

    fun measure(armor: Boolean = false): Measure {
        val totalRows = gridRows + 1
        val width = (if (armor) armorWidth() else 0f) + COLS * SLOT + (COLS - 1) * GAP
        val height = totalRows * SLOT + (totalRows - 1) * GAP
        return Measure(width, height, gridRows)
    }

    /** Width of the armor column drawn left of the grid. */
    private fun armorWidth(): Float = SLOT + GAP * 2f

    /** Merges stacks and lines the bag up neatly; the hotbar keeps its order. */
    fun sortInventory() {
        val player = S.player ?: return
        val inv = player.inv
        val total = S.totalSlots()
        val merged = ArrayList<ItemStack>()
        for (i in 11..total) {
            val stack = inv[i] ?: continue
            var left = stack.count
            for (m in merged) {
                if (m.id != stack.id) continue
                val space = S.maxStack(m.id) - m.count
                if (space <= 0) continue
                val move = Math.min(space, left)
                m.count += move
                left -= move
                if (left <= 0) break
            }
            if (left > 0) merged += ItemStack(stack.id, left)
        }
        merged.sortWith(compareBy({ S.displayName(it.id).lowercase() }, { it.id }))
        for (i in 11..total) inv[i] = null
        var slot = 11
        for (stack in merged) {
            var left = stack.count
            while (left > 0 && slot <= total) {
                val move = Math.min(S.maxStack(stack.id), left)
                inv[slot] = ItemStack(stack.id, move)
                left -= move
                slot++
            }
        }
        S.heldStack = null
    }

    /**
     * Player inventory grid: main rows plus the hotbar row. With [armor] the
     * four armor slots sit in a column on the left, so wearing a set and
     * moving it happens on one screen.
     */
    fun drawPlayerInventory(px0: Float, py: Float, armor: Boolean = false) {
        val total = S.totalSlots()
        val rows = gridRows
        val inv = S.plr().inv
        if (armor) drawArmorColumn(px0, py)
        val px = px0 + if (armor) armorWidth() else 0f

        fun one(index: Int, col: Int, row: Int) {
            val x = px + col * (SLOT + GAP)
            val y = py + row * (SLOT + GAP)
            drawSlot(x, y, inv[index])
            register(x, y, SLOT, SLOT, { inv[index] }, { inv[index] = it }, "inv")
        }

        for (i in 11..total) {
            val n = i - 11
            one(i, n % COLS, n / COLS)
        }

        val sepY = py + rows * (SLOT + GAP) - Math.floor(GAP / 2.0).toFloat() - 1f
        Draw.rect(px, sepY, COLS * (SLOT + GAP) - GAP, 1f, Draw.c(Theme.border, 0.9f))

        // The hotbar is one row of ten: centre it under a wider grid so the row
        // does not look half-finished on a big bag.
        val hotbarW = MIN_COLS * SLOT + (MIN_COLS - 1) * GAP
        val gridW = COLS * SLOT + (COLS - 1) * GAP
        val hotX = px + Math.floor(((gridW - hotbarW) / 2f).toDouble()).toFloat()
        for (i in 1..10) {
            val x = hotX + (i - 1) * (SLOT + GAP)
            val y = py + rows * (SLOT + GAP)
            drawSlot(x, y, inv[i])
            register(x, y, SLOT, SLOT, { inv[i] }, { inv[i] = it }, "inv")
        }
    }

    /** The four worn pieces, head to feet, with the defense total under them. */
    private fun drawArmorColumn(px: Float, py: Float) {
        val player = S.plr()
        for (i in 1..4) {
            val slot = Armor.slotName(i)
            val x = px
            val y = py + (i - 1) * (SLOT + GAP)
            val stack = player.armor[i]
            drawSlot(x, y, stack)
            if (stack == null) {
                Draw.textCentered(
                    Armor.slotLetter(slot), x,
                    y + SLOT / 2f - Fonts.size(TextRole.CAPTION) / 2f,
                    SLOT, TextRole.CAPTION, Draw.c(Theme.textDim, 0.35f),
                )
            }
            register(
                x, y, SLOT, SLOT,
                { player.armor[i] },
                { next -> player.armor[i] = next },
                kind = "armor",
                accepts = { next -> next == null || Armor.fits(slot, next.id) },
            )
        }
    }
}
