package terrablock.core.systems

import terrablock.core.ClientHooks
import terrablock.core.S
import terrablock.core.entities.BlockEntities
import terrablock.core.model.Block

/**
 * What a wrench does to a placed block.
 *
 * The behaviour is data, not code: a definition names a [terrablock.core.data.BlockDef.configure]
 * mode and every block — vanilla or from a mod — gets the same handling here. That is also why the
 * sprite changes: a rotated gate renders `ANDGateS.png` when the file exists, because a part's look
 * follows its configuration instead of being baked into its id.
 */
object Configure {

    const val BITS = "bits"
    const val ROTATE = "rotate"
    const val PLATFORM = "platform"
    const val MENU = "menu"

    /** Facing order the wrench walks, with `null` (omnidirectional) last. */
    private val FACINGS = listOf(Side.E, Side.S, Side.W, Side.N, null)

    /** True when the block has anything at all for the wrench to change. */
    fun isConfigurable(type: String): Boolean = S.blockDefs[type]?.configure != null

    /**
     * Cycles one block's configuration and returns the line to show the player,
     * or null when there is nothing to configure.
     */
    fun cycle(block: Block): String? {
        val def = S.blockDefs[block.type] ?: return null
        val label = Logic.displayType(block.type)
        return when (def.configure) {
            BITS -> {
                val cell = Logic.get(block.x, block.y) ?: return null
                Logic.setBits(cell, Logic.nextBits(cell.bitWidth))
                "$label: ${cell.bitWidth} bit"
            }

            ROTATE -> {
                val cell = Logic.get(block.x, block.y) ?: return null
                val next = FACINGS[(FACINGS.indexOf(cell.facing) + 1).mod(FACINGS.size)]
                cell.facing = next
                if (next == null) "$label: all sides" else "$label: outputs ${next.name}"
            }

            PLATFORM -> {
                val be = BlockEntities.get(block.x, block.y)
                    ?: BlockEntities.create(block.x, block.y, "Platform")
                val order = listOf("top", "middle", "bottom")
                val index = order.indexOf(be.position).coerceAtLeast(0)
                be.position = order[(index + 1) % order.size]
                "$label: ${be.position}"
            }

            MENU -> {
                val opened = ClientHooks.openMenu(def.menu ?: def.interact ?: "", block)
                if (opened) "$label menu" else null
            }

            else -> null
        }
    }

    /**
     * Configures every block in a dragged selection. Returns a summary line; one
     * cycle per block, so dragging twice steps twice, exactly like clicking.
     */
    fun cycleAll(blocks: Collection<Block>): String {
        var cells = 0
        var skipped = 0
        val kinds = LinkedHashMap<String, Int>()
        for (block in blocks) {
            if (cycle(block) == null) {
                skipped++
                continue
            }
            cells++
            kinds[Logic.displayType(block.type)] = (kinds[Logic.displayType(block.type)] ?: 0) + 1
        }
        if (cells == 0) {
            return if (skipped == 0) "Nothing selected" else "Nothing to configure here"
        }
        val summary = kinds.entries.joinToString(", ") { "${it.value}x ${it.key}" }
        return "$summary" + if (skipped > 0) "  ($skipped unchanged)" else ""
    }

    /** Combined inspection line for the HUD tooltip. */
    fun describe(block: Block): String {
        val def = S.blockDefs[block.type] ?: return block.type
        val cell = Logic.get(block.x, block.y)
        if (cell != null) return "${Logic.displayType(block.type)}  ${Logic.inspect(cell)}"
        return when (def.configure) {
            PLATFORM -> "Platform  ${BlockEntities.get(block.x, block.y)?.position ?: "top"}"
            MENU -> "${Logic.displayType(block.type)}  wrench opens its menu"
            null -> Logic.displayType(block.type)
            else -> "${Logic.displayType(block.type)}  wrench: ${def.configure}"
        }
    }
}
