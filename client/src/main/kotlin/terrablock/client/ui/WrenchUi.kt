package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.model.Block
import terrablock.core.systems.Configure
import terrablock.core.systems.Logic
import terrablock.core.systems.Mining

/**
 * Multi-block configuration: hold Alt with the wrench and drag a box.
 *
 * Releasing configures every block inside it once, exactly as if each had been
 * clicked, so a row of wires can be switched to 8 bits or a group of gates
 * rotated in one gesture. The action per block still comes from its definition
 * (`BlockDef.configure`), which is what keeps this from being a switch on ids.
 */
object WrenchUi {

    private var active = false
    private var x0 = 0
    private var y0 = 0
    private var x1 = 0
    private var y1 = 0

    fun isActive(): Boolean = active

    fun altDown(): Boolean =
        Raylib.IsKeyDown(Raylib.KEY_LEFT_ALT) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_ALT)

    /** Starts a selection from a screen-space click. */
    fun begin(screenX: Int, screenY: Int): Boolean {
        if (S.selectedId() != "Wrench") return false
        val (wx, wy) = Mining.worldMouse(screenX.toDouble(), screenY.toDouble())
        val gx = Math.floorDiv(Math.floor(wx).toInt(), Cfg.GRID) * Cfg.GRID
        val gy = Math.floorDiv(Math.floor(wy).toInt(), Cfg.GRID) * Cfg.GRID
        active = true
        x0 = gx
        y0 = gy
        x1 = gx
        y1 = gy
        return true
    }

    /** Follows the cursor and applies the selection when the button is released. */
    fun update() {
        if (!active) return
        if (!Raylib.IsMouseButtonDown(0) || !altDown()) {
            apply()
            return
        }
        val (wx, wy) = Mining.worldMouse(Raylib.GetMouseX().toDouble(), Raylib.GetMouseY().toDouble())
        x1 = Math.floorDiv(Math.floor(wx).toInt(), Cfg.GRID) * Cfg.GRID
        y1 = Math.floorDiv(Math.floor(wy).toInt(), Cfg.GRID) * Cfg.GRID
    }

    fun cancel() {
        active = false
    }

    private fun selected(): List<Block> {
        if (!active) return emptyList()
        val left = Math.min(x0, x1)
        val right = Math.max(x0, x1)
        val top = Math.min(y0, y1)
        val bottom = Math.max(y0, y1)
        val out = ArrayList<Block>()
        var y = top
        while (y <= bottom) {
            var x = left
            while (x <= right) {
                S.blocks[S.key(x, y)]?.let { out += it }
                x += Cfg.GRID
            }
            y += Cfg.GRID
        }
        return out
    }

    /** Applies one configure step to the whole box. */
    fun apply() {
        if (!active) return
        val blocks = selected()
        active = false
        if (blocks.isEmpty()) {
            S.showMsg("Nothing in the selection", 1.2)
            return
        }
        S.showMsg(Configure.cycleAll(blocks), 2.2)
    }

    fun draw(sw: Float, sh: Float) {
        if (!active) return
        val offX = (sw / 2f - S.camera.x).toFloat()
        val offY = (sh / 2f - S.camera.y).toFloat()
        val grid = Cfg.GRID.toFloat()
        val left = Math.min(x0, x1).toFloat() + offX
        val top = Math.min(y0, y1).toFloat() + offY
        val right = Math.max(x0, x1).toFloat() + grid + offX
        val bottom = Math.max(y0, y1).toFloat() + grid + offY

        Draw.rect(left, top, right - left, bottom - top, Draw.c(Theme.gold, 0.12f))
        Draw.rectOutline(left, top, right - left, bottom - top, Draw.c(Theme.gold, 0.75f))

        var count = 0
        var configurable = 0
        var y = Math.min(y0, y1)
        while (y <= Math.max(y0, y1)) {
            var x = Math.min(x0, x1)
            while (x <= Math.max(x0, x1)) {
                val block = S.blocks[S.key(x, y)]
                if (block != null) {
                    count++
                    if (Configure.isConfigurable(block.type) || Logic.isLogic(block.type)) configurable++
                }
                x += Cfg.GRID
            }
            y += Cfg.GRID
        }

        val label = "${configurable}/${count} configurable   release to apply"
        val width = Fonts.width(label, TextRole.CAPTION) + Theme.LG * 2
        val bx = (left + right) / 2f - width / 2f
        val by = top - Theme.px(26f)
        Draw.rectRound(bx, by, width, Theme.px(20f), Theme.radiusSm, Draw.c(Theme.surfaceLo, 0.94f))
        Draw.textCentered(
            label, bx, by + Fonts.baseline(Fonts.size(TextRole.CAPTION), Theme.px(20f)),
            width, TextRole.CAPTION, Draw.c(Theme.text),
        )
    }
}
