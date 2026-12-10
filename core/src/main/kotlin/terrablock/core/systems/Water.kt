package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.entities.BlockEntity
import terrablock.core.entities.BlockEntities
import terrablock.core.world.Chunks

/**
 * Flowing water. Source blocks are level 8, flowing blocks 1..7.
 *
 * Per update: push level 8 down, otherwise spread level-1 sideways, and decay
 * a flowing block that could neither push nor spread.
 */
object Water {

    private const val G = Cfg.GRID
    private const val WATER_PERIOD = 4L // ticks between updates (~0.2 s)

    private fun isWater(x: Int, y: Int): Boolean = S.blocks[S.key(x, y)]?.type == "Water"

    private fun waterLevel(x: Int, y: Int): Int = BlockEntities.get(x, y)?.level ?: 0

    private fun setLevel(x: Int, y: Int, level: Int) {
        BlockEntities.get(x, y)?.level = level
    }

    private class Pending(var x: Int, var y: Int, var level: Int)

    private fun tryFlowTo(x: Int, y: Int, newLevel: Int, pending: HashMap<Long, Pending>) {
        val b = S.blocks[S.key(x, y)]
        if (b != null) {
            if (b.type != "Water") return
            if (waterLevel(x, y) >= newLevel) return
        }
        val k = S.key(x, y)
        val existing = pending[k]
        if (existing == null || existing.level < newLevel) {
            pending[k] = Pending(x, y, newLevel)
        }
    }

    fun tick() {
        if (Math.floorMod(S.tickCount, WATER_PERIOD) != 0L) return

        val pending = HashMap<Long, Pending>()
        val decays = ArrayList<Pair<Int, Int>>()

        for (b in S.blocks.values.toList()) {
            if (b.type != "Water") continue

            var level = waterLevel(b.x, b.y)
            if (level == 0) {
                level = 8
                setLevel(b.x, b.y, 8)
            }
            val belowY = b.y + G
            val below = S.blocks[S.key(b.x, belowY)]
            var acted = false

            // 1. Push down.
            if (below == null || below.type != "Water") {
                val canDown = below == null || S.blockDefs[below.type]?.solid != true
                if (canDown && below == null) {
                    tryFlowTo(b.x, belowY, 8, pending)
                    acted = true
                }
            }

            // 2. Spread sideways.
            if (!acted && level in 2..7) {
                val spread = level - 1
                tryFlowTo(b.x - G, b.y, spread, pending)
                tryFlowTo(b.x + G, b.y, spread, pending)
            }

            // 3. Decay when isolated.
            if (!acted && level < 8) {
                val left = isWater(b.x - G, b.y)
                val right = isWater(b.x + G, b.y)
                val above = isWater(b.x, b.y - G)
                if (!left && !right && !above) decays += b.x to b.y
            }
        }

        for ((k, p) in pending) {
            if (S.blocks[k] == null) {
                Chunks.place(p.x, p.y, "Water", false)
                BlockEntities.set(p.x, p.y, BlockEntity("Water", p.x, p.y).also { it.level = p.level })
            } else {
                setLevel(p.x, p.y, p.level)
            }
        }

        for ((x, y) in decays) {
            Chunks.removeAt(x, y, false)
            BlockEntities.destroy(x, y)
            Chunks.remember(x, y, false, null)
        }
    }
}
