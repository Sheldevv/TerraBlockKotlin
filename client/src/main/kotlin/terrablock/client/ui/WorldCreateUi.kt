package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.data.Rgb
import terrablock.core.world.Chunks

/** New-world screen: seed, mode, hostiles, with a live seed preview. */
object WorldCreateUi {

    fun enter() {
        Widgets.clearAll()
        Widgets.setField("create_name", "")
        Widgets.setField("create_seed", (1..99999).random().toString())
        Widgets.blur()
    }

    private fun startWorld(seedText: String, nameText: String) {
        val seed = seedText.trim().toIntOrNull() ?: (1..99999).random()
        val name = nameText.trim().take(24)
        S.worldName = name.ifEmpty { "World $seed" }
        S.worldSettings.seed = seed
        S.currentSeed = seed
        S.creativeMode = S.worldSettings.mode == "creative"
        S.hostilesEnabled = S.worldSettings.hostiles
        Chunks.resetWorld(seed)
        S.gameState = GameState.PLAYING
        Widgets.clearAll()
    }

    fun draw(sw: Float, sh: Float) {
        Menus.background(sw, sh)
        val pw = Math.min(Theme.px(900f), sw - Theme.XXL * 2)
        val ph = sh - Theme.XXL * 3
        val content = Layout.panel(Layout.centered(sw, sh, pw, ph), "New world", "Esc back")

        val formW = content.w * 0.52f
        val form = Box(content.x, content.y, formW, content.h - Theme.controlH - Theme.LG)
        val preview = Box(
            content.x + formW + Theme.XL, content.y,
            content.w - formW - Theme.XL, form.h,
        )

        drawForm(form)
        drawPreview(preview)

        // Footer.
        val footerY = content.bottom - Theme.controlH
        if (Widgets.button(content.x, footerY, Theme.px(130f), Theme.controlH, "Back", Widgets.Kind.GHOST)) {
            S.gameState = GameState.WORLD_SELECT
            WorldSelectUi.enter()
        }
        if (Widgets.button(
                content.right - Theme.px(200f), footerY, Theme.px(200f), Theme.controlH,
                "Create world", Widgets.Kind.PRIMARY,
            )
        ) {
            startWorld(Widgets.field("create_seed"), Widgets.field("create_name"))
        }

        if (Layout.closeTapped() || Layout.outsideTapped()) {
            S.gameState = GameState.WORLD_SELECT
            WorldSelectUi.enter()
        }
    }

    private fun drawForm(form: Box) {
        var y = form.y

        Draw.text("WORLD NAME", form.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        Widgets.textField("create_name", form.x, y, form.w, Theme.controlH, "My world", maxLength = 24)
        y += Theme.controlH + Theme.SM
        Draw.text(
            "Blank: it takes the seed as its name.",
            form.x, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        y += Fonts.size(TextRole.CAPTION) + Theme.XL
        Draw.text("SEED", form.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        val fieldW = form.w - Theme.px(140f)
        Widgets.textField("create_seed", form.x, y, fieldW, Theme.controlH, "blank = random")
        if (Widgets.button(
                form.x + fieldW + Theme.SM, y, Theme.px(132f), Theme.controlH,
                "Randomise", Widgets.Kind.SECONDARY,
            )
        ) {
            Widgets.setField("create_seed", (1..99999).random().toString())
        }
        y += Theme.controlH + Theme.SM
        Draw.text(
            "Same seed, same world. Every seed gets its own terrain.",
            form.x, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        y += Fonts.size(TextRole.CAPTION) + Theme.XL
        Draw.text("GAME MODE", form.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        val modes = listOf("survival", "creative")
        val selected = modes.indexOf(S.worldSettings.mode).coerceAtLeast(0)
        val chosen = Widgets.segmented(Box(form.x, y, Math.min(form.w, Theme.px(320f)), Theme.controlH), listOf("Survival", "Creative"), selected)
        S.worldSettings.mode = modes[chosen]
        Draw.text(
            if (chosen == 0) "Health, hunger and hostile mobs apply." else "Unlimited blocks, no damage.",
            form.x, y + Theme.controlH + Theme.SM, TextRole.CAPTION, Draw.c(Theme.textDim),
        )

        y += Theme.controlH + Theme.SM + Fonts.size(TextRole.CAPTION) + Theme.XL
        val hostiles = Widgets.toggle(Box(form.x, y, Math.min(form.w, Theme.px(320f)), Theme.rowHeight), S.worldSettings.hostiles, "Hostile mobs")
        S.worldSettings.hostiles = hostiles
        Draw.text(
            "Night brings zombies and flying eyes.",
            form.x, y + Theme.rowHeight + Theme.XS, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    /** A tiny generated slice of the world, so the seed means something. */
    private fun drawPreview(box: Box) {
        val seed = Widgets.field("create_seed").trim().toIntOrNull() ?: 0
        val radius = Theme.radius

        Draw.round(box.x, box.y, box.w, box.h, radius, Draw.c(Theme.surfaceLo))
        Draw.roundOutline(box.x, box.y, box.w, box.h, radius, Draw.c(Theme.border, 0.9f))
        Draw.pushScissor(box.x + 1f, box.y + 1f, box.w - 2f, box.h - 2f)

        val horizon = box.y + box.h * 0.52f
        Draw.verticalGradient(box.x, box.y, box.w, horizon - box.y, Rgb(0.11f, 0.16f, 0.30f), 1f, Rgb(0.35f, 0.52f, 0.68f), 1f, 14)

        // Sun, placed by the seed.
        val sunX = box.x + box.w * (0.2f + (hash(seed, 1) % 60) / 100f)
        Draw.circle(sunX, box.y + box.h * 0.20f, Theme.px(13f), Draw.c(Theme.gold, 0.85f))

        // Two blocky hill silhouettes plus a foreground ground strip.
        val cell = Theme.px(14f)
        val cols = Math.ceil((box.w / cell).toDouble()).toInt()
        for (col in 0 until cols) {
            val far = 3 + (hash(seed + col, 7) % 4)
            for (row in 0 until far) {
                Draw.rect(box.x + col * cell, horizon - (row + 1) * cell, cell - 1f, cell - 1f, Draw.c(Rgb(0.16f, 0.28f, 0.32f)))
            }
            val near = 1 + (hash(seed + col * 31, 13) % 3)
            for (row in 0 until near) {
                Draw.rect(box.x + col * cell, horizon - (row + 1) * cell, cell - 1f, cell - 1f, Draw.c(Rgb(0.13f, 0.36f, 0.20f)))
            }
            // Grass fringe and dirt under the surface.
            Draw.rect(box.x + col * cell, horizon, cell - 1f, cell - 1f, Draw.c(Rgb(0.22f, 0.52f, 0.26f)))
            var gy = horizon + cell
            var depth = 0
            while (gy < box.bottom) {
                val shade = if (depth < 2) Rgb(0.36f, 0.24f, 0.16f) else Rgb(0.24f, 0.20f, 0.20f)
                Draw.rect(box.x + col * cell, gy, cell - 1f, cell - 1f, Draw.c(shade))
                gy += cell
                depth++
            }
        }
        Draw.popScissor()

        Draw.round(box.x, box.bottom - Theme.px(30f), box.w, Theme.px(30f), radius, Draw.c(0f, 0f, 0f, 0.55f))
        Draw.text(
            if (seed == 0) "random seed" else "seed $seed",
            box.x + Theme.MD, box.bottom - Theme.px(26f), TextRole.CAPTION, Draw.c(Theme.textMuted),
        )
        Draw.textRight(
            "${S.worldSettings.mode}  -  ${if (S.worldSettings.hostiles) "hostiles" else "peaceful"}",
            box.x, box.bottom - Theme.px(26f), box.w - Theme.MD, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    private fun hash(seed: Int, salt: Int): Int {
        var x = seed * 374761393 + salt * 668265263
        x = (x xor (x shr 13)) * 1274126177
        return (x xor (x shr 16)) and 0x7FFFFFFF
    }

    fun keyPressed(key: Int): Boolean {
        if (key == Raylib.KEY_ESCAPE) {
            S.gameState = GameState.WORLD_SELECT
            WorldSelectUi.enter()
            return true
        }
        return false
    }
}
