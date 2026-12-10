package terrablock.client.ui

import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.Icons
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.entities.BlockEntities
import terrablock.core.model.ItemStack
import terrablock.core.model.PosKey

/**
 * Unified workstation UI: one key opens whatever is in reach, with crafting,
 * furnace and chest content behind a left rail of categories.
 */
object StationUi {

    var activeTab = 1

    class Stations(
        val craft: Boolean = false,
        val furnace: Boolean = false,
        val chest: Boolean = false,
        val workbench: Boolean = false,
        val anvil: Boolean = false,
        val furnaceKey: Long? = null,
        val chestKey: Long? = null,
    )

    fun detectStations(): Stations {
        val player = S.player ?: return Stations()
        val reach = Cfg.GRID * 5.0
        val px = player.x + player.w / 2
        val py = player.y + player.h / 2
        var workbench = false
        var anvil = false
        var furnace = false
        var chest = false
        var furnaceKey: Long? = null
        var chestKey: Long? = null

        for (block in S.blocks.values) {
            val dx = (block.x + Cfg.GRID / 2.0) - px
            val dy = (block.y + Cfg.GRID / 2.0) - py
            if (dx * dx + dy * dy >= reach * reach) continue
            when (block.type) {
                "Workbench" -> workbench = true
                "Anvil" -> anvil = true
                "Furnace" -> {
                    furnace = true
                    if (furnaceKey == null) furnaceKey = S.key(block.x, block.y)
                }

                "Chest" -> {
                    chest = true
                    if (chestKey == null) chestKey = S.key(block.x, block.y)
                }
            }
        }
        val creative = S.creativeMode
        return Stations(
            craft = creative || workbench || anvil,
            furnace = creative || furnace,
            chest = chest,
            workbench = workbench,
            anvil = anvil,
            furnaceKey = furnaceKey,
            chestKey = chestKey,
        )
    }

    // ------------------------------------------------------------- crafting --
    private fun drawCrafting(box: Box) {
        val categories = S.craftCategories
        val tabH = Theme.px(28f)

        // Category strip across the top of the pane.
        val clickedCategory = Widgets.tabs(
            box.x, box.y, box.w, tabH, categories.map { it.name }, S.craftCategory - 1,
        )
        if (clickedCategory != null) {
            S.craftCategory = clickedCategory + 1
            S.craftScroll = 0
        }
        val listBox = Box(box.x, box.y + tabH + Theme.MD, box.w, box.h - tabH - Theme.MD)

        val workbench = S.nearStation("Workbench")
        val anvil = S.nearStation("Anvil")
        val creative = S.creativeMode
        val categoryId = categories[(S.craftCategory - 1).coerceIn(0, categories.size - 1)].id

        val list = S.recipes.filter { recipe ->
            if (recipe.cat != categoryId) return@filter false
            creative || recipe.station == "hand" ||
                (recipe.station == "workbench" && workbench) ||
                (recipe.station == "anvil" && anvil)
        }

        if (list.isEmpty()) {
            Draw.text(
                "No recipes here yet.",
                listBox.x, listBox.y + Theme.LG, TextRole.BODY, Draw.c(Theme.textMuted),
            )
            Draw.text(
                "Stand near a Workbench or Anvil to unlock more.",
                listBox.x, listBox.y + Theme.LG + Theme.px(24f), TextRole.CAPTION, Draw.c(Theme.textDim),
            )
            return
        }

        val rowH = Theme.px(46f)
        val gap = Theme.XS
        val maxVisible = Math.max(1, Math.floor(((listBox.h + gap) / (rowH + gap)).toDouble()).toInt())
        S.craftScroll = S.craftScroll.coerceIn(0, Math.max(0, list.size - maxVisible))

        for (i in 0 until maxVisible) {
            val recipe = list.getOrNull(i + S.craftScroll) ?: break
            val ry = listBox.y + i * (rowH + gap)
            val row = Box(listBox.x, ry, listBox.w, rowH)
            val can = S.canCraft(recipe)
            val hovered = Widgets.over(row)

            Draw.round(
                row.x, row.y, row.w, row.h, Theme.radiusSm,
                Draw.c(if (can && hovered) Theme.surfaceHi else Theme.surfaceLo),
            )
            if (can && hovered) {
                Draw.roundOutline(row.x, row.y, row.w, row.h, Theme.radiusSm, Draw.c(Theme.borderHi, 0.9f))
            }

            var ix = row.x + Theme.SM
            for (ingredient in recipe.ingredients) {
                val have = S.countInv(ingredient.id)
                Icons.drawIcon(ingredient.id, ix + Theme.px(10f), row.cy, Theme.px(18f))
                val color = if (have >= ingredient.count) Theme.textMuted else Theme.danger
                Draw.text(
                    "${ingredient.count}",
                    ix + Theme.px(20f), row.y + Fonts.baseline(Fonts.size(TextRole.CAPTION), row.h),
                    TextRole.CAPTION, Draw.c(color),
                )
                ix += Theme.px(46f)
            }

            Icons.drawIcon(recipe.resultId, ix + Theme.px(12f), row.cy, Theme.px(22f))
            Draw.text(
                "x${recipe.resultCount} ${recipe.name.ifEmpty { S.displayName(recipe.resultId) }}",
                ix + Theme.px(30f), row.y + Fonts.baseline(Fonts.size(TextRole.BODY), row.h),
                TextRole.BODY, Draw.c(if (can) Theme.text else Theme.textDim),
            )

            val craftW = Theme.px(96f)
            val craftH = Theme.px(30f)
            if (Widgets.button(
                    row.right - craftW - Theme.SM, row.cy - craftH / 2f, craftW, craftH,
                    "Craft", if (can) Widgets.Kind.PRIMARY else Widgets.Kind.GHOST, enabled = can,
                )
            ) {
                for (ingredient in recipe.ingredients) S.remInv(ingredient.id, ingredient.count)
                S.addInv(recipe.resultId, recipe.resultCount)
                S.showMsg("Crafted ${recipe.resultCount}x ${S.displayName(recipe.resultId)}", 1.2)
            }
        }

        if (list.size > maxVisible) {
            Layout.scrollRail(listBox.right + Theme.XS, listBox.y, listBox.h, S.craftScroll, maxVisible, list.size)
        }
    }

    // -------------------------------------------------------------- furnace --
    private fun drawFurnace(box: Box, key: Long?) {
        if (key == null) {
            Draw.text("No furnace in range", box.x, box.y + Theme.LG, TextRole.BODY, Draw.c(Theme.textMuted))
            return
        }
        val fx = PosKey.xOf(key)
        val fy = PosKey.yOf(key)
        val entity = BlockEntities.get(fx, fy)
        if (entity == null) {
            Draw.text("Furnace data missing", box.x, box.y + Theme.LG, TextRole.BODY, Draw.c(Theme.textMuted))
            return
        }

        val cell = SlotUi.SLOT
        fun label(text: String, cx: Float, cy: Float, w: Float = cell * 1.4f) {
            Draw.textCentered(text, cx, cy, w, TextRole.CAPTION, Draw.c(Theme.textDim))
        }

        fun slotAt(content: ItemStack?, cx: Float, cy: Float, get: () -> ItemStack?, set: (ItemStack?) -> Unit, readonly: Boolean = false) {
            SlotUi.drawSlot(cx, cy, content)
            SlotUi.register(cx, cy, cell, cell, get, set, "furnace", readonly)
        }

        val sx = box.x + Theme.SM
        val sy = box.y + Theme.px(24f)
        label("Input", sx, sy - Fonts.size(TextRole.CAPTION) - Theme.XS)
        slotAt(entity.input, sx, sy, { BlockEntities.get(fx, fy)?.input }, { value -> BlockEntities.get(fx, fy)?.input = value })

        label("Fuel", sx, sy + cell + Theme.MD)
        slotAt(
            entity.fuel, sx, sy + cell + Theme.MD + Fonts.size(TextRole.CAPTION) + Theme.XS,
            { BlockEntities.get(fx, fy)?.fuel }, { value -> BlockEntities.get(fx, fy)?.fuel = value },
        )

        val outX = sx + cell * 6f
        label("Output", outX, sy - Fonts.size(TextRole.CAPTION) - Theme.XS)
        slotAt(
            entity.output, outX, sy,
            { BlockEntities.get(fx, fy)?.output }, { value -> BlockEntities.get(fx, fy)?.output = value },
            readonly = true,
        )

        // Progress arrow between input and output.
        val arrowX = sx + cell + Theme.LG
        val arrowW = outX - arrowX - Theme.LG
        val arrowY = sy + cell / 2f - Theme.px(3f)
        Draw.round(arrowX, arrowY, arrowW, Theme.px(6f), 3f, Draw.c(Theme.surfaceLo))
        val pct = Math.min(1.0, entity.progress / 200.0).toFloat()
        Draw.round(arrowX, arrowY, arrowW * pct, Theme.px(6f), 3f, Draw.c(Theme.gold))

        // Burn gauge under the fuel slot.
        val gaugeX = sx
        val gaugeY = sy + cell * 2 + Fonts.size(TextRole.CAPTION) + Theme.XXL
        val gaugeW = cell * 3f
        Draw.round(gaugeX, gaugeY, gaugeW, Theme.px(6f), 3f, Draw.c(Theme.surfaceLo))
        val fuelPct = if (entity.maxFuelTime > 0) entity.fuelTime.toFloat() / entity.maxFuelTime else 0f
        Draw.round(gaugeX, gaugeY, gaugeW * fuelPct.coerceIn(0f, 1f), Theme.px(6f), 3f, Draw.c(Theme.danger))
        Draw.text(
            "burn", gaugeX, gaugeY + Theme.px(10f), TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    // ---------------------------------------------------------------- chest --
    private fun drawChest(box: Box, key: Long?) {
        if (key == null) {
            Draw.text("No chest in range", box.x, box.y + Theme.LG, TextRole.BODY, Draw.c(Theme.textMuted))
            return
        }
        Draw.text(
            "Chest at ${PosKey.xOf(key)}, ${PosKey.yOf(key)}",
            box.x, box.y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        val slots = S.chestStorage.getOrPut(key) { HashMap() }
        val cols = 9
        val originY = box.y + Theme.px(24f)
        for (i in 1..20) {
            val col = (i - 1) % cols
            val row = (i - 1) / cols
            val x = box.x + col * (SlotUi.SLOT + SlotUi.GAP)
            val y = originY + row * (SlotUi.SLOT + SlotUi.GAP)
            SlotUi.drawSlot(x, y, slots[i])
            SlotUi.register(
                x, y, SlotUi.SLOT, SlotUi.SLOT,
                { S.chestStorage[key]?.get(i) },
                { value -> S.chestStorage[key]?.set(i, value) },
                "chest",
            )
        }
    }

    // ----------------------------------------------------------------- main --
    fun draw(sw: Float, sh: Float) {
        Draw.rect(0f, 0f, sw, sh, Draw.c(Theme.bgDeep, 0.72f))

        val stations = detectStations()
        if (!stations.craft && !stations.furnace && !stations.chest) {
            S.stationOpen = false
            S.showMsg("No station in reach", 1.2)
            return
        }
        stations.furnaceKey?.let { S.stationContext.furnaceKey = it }
        stations.chestKey?.let { S.stationContext.chestKey = it }

        // The station shares the screen with a rail and a list, so the player
        // inventory gets a tighter budget than on its own. The layout is the
        // same on a phone: a tap is a click, and the rail is a column of rows.
        SlotUi.autoScale(
            sw, sh,
            widthBudget = sw - Theme.px(150f) - Theme.px(60f),
            heightBudget = sh * 0.45f,
        )
        val inv = SlotUi.measure()
        val gaps = Theme.MD

        val innerW = Math.max(inv.width + Theme.px(150f) + SlotUi.PADDING * 2 + gaps, Theme.px(720f))
        val headerH = Theme.px(38f)
        val contentWanted = Theme.px(240f)
        val ph = Math.min(
            sh - Theme.LG * 2,
            headerH + contentWanted + gaps + inv.height + SlotUi.PADDING * 1.6f,
        )
        val px = (sw - innerW) / 2f
        val py = Math.max(Theme.LG, (sh - ph) / 2f)

        val inner = Layout.panel(Box(px, py, innerW, ph), "Station", "E / Esc")
        val contentH = Math.min(contentWanted, Math.max(Theme.px(120f), inner.h - inv.height - gaps))
        val content = Box(inner.x, inner.y, inner.w, contentH)

        val sections = listOf(
            Triple(1, "Crafting", stations.craft),
            Triple(2, "Furnace", stations.furnace),
            Triple(3, "Chest", stations.chest),
        )

        // The rail is the same on every screen. A section without a station in
        // reach still opens and explains itself.
        val railW = Theme.px(150f)
        val rail = Box(content.x, content.y, railW, content.h)
        for ((index, section) in sections.withIndex()) {
            val label = section.second
            val enabled = section.third
            if (!enabled && activeTab == section.first) {
                sections.firstOrNull { it.third }?.let { activeTab = it.first }
            }
            val y = rail.y + index * (Theme.rowHeight + Theme.XS)
            val box = Box(rail.x, y, rail.w, Theme.rowHeight)
            if (!enabled) {
                Draw.text(
                    label, box.x + Theme.LG, box.y + Fonts.baseline(Fonts.size(TextRole.BODY), box.h),
                    TextRole.BODY, Draw.c(Theme.textDim),
                )
            } else if (Widgets.railItem(box, label, activeTab == section.first)) {
                activeTab = section.first
            }
        }

        // Thin vertical rule between rail and content.
        Draw.rect(content.x + railW + Theme.SM, content.y, 1f, contentH, Draw.c(Theme.border, 0.7f))
        val pane = Box(content.x + railW + Theme.LG, content.y, content.w - railW - Theme.LG, contentH)

        SlotUi.beginFrame()
        when (activeTab) {
            1 -> drawCrafting(pane)
            2 -> drawFurnace(pane, S.stationContext.furnaceKey)
            else -> drawChest(pane, S.stationContext.chestKey)
        }

        // Player inventory pinned under the content.
        val invY = inner.y + contentH + gaps
        SlotUi.drawPlayerInventory(inner.x, invY)

        // A tap outside closes only with an empty hand; a carried stack is
        // dropped into the world first (see `Game.tapOutsidePanel`).
        if (Layout.closeTapped() || (S.heldStack == null && Layout.outsideTapped())) {
            S.returnHeldStack()
            S.stationOpen = false
            terrablock.client.input.Touch.stopAll()
        }
    }

    fun mousePressed(x: Float, y: Float, button: Int) {
        SlotUi.click(x, y, button)
    }

    fun mouseWheel(delta: Int) {
        if (activeTab == 1) {
            S.craftScroll = Math.max(0, S.craftScroll - if (delta > 0) 1 else -1)
        }
    }
}
