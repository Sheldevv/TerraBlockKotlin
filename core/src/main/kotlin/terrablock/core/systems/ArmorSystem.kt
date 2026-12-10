package terrablock.core.systems

import terrablock.core.S
import terrablock.core.data.Armor
import terrablock.core.model.ItemStack
import terrablock.core.model.Player

/**
 * Wearing and reading armor.
 *
 * Terraria rules: a piece has no durability, defense adds up, and a complete
 * set of one material gives a small bonus. Minecraft's four slots decide what
 * may go where.
 */
object ArmorSystem {

    /** Total defense of all worn pieces, including the full-set bonus. */
    fun defense(p: Player): Int {
        var sum = 0
        var sets = 0
        var set: String? = null
        for (i in 1..4) {
            val stack = p.armor[i] ?: continue
            val def = Armor.of(stack.id) ?: continue
            sum += def.defense
            if (set == null) set = def.set else if (set != def.set) set = ""
        }
        if (set != null && set.isNotEmpty()) sets = 1
        return sum + sets * Armor.SET_BONUS
    }

    fun defense(): Int = S.player?.let { defense(it) } ?: 0

    /**
     * Damage after armor. Defense softens the hit with diminishing returns
     * (defense / (defense + 30)), so a good set never makes the player immune:
     * 14 defense turns 12 damage into 8, 23 defense turns it into 7.
     */
    fun reduce(raw: Int): Int {
        if (raw <= 0) return 0
        val def = defense()
        if (def <= 0) return raw
        val scaled = raw * (1.0 - def / (def + 30.0))
        return Math.max(1, Math.round(scaled).toInt())
    }

    /** True when the piece fits the given slot name. */
    fun fits(slot: String, id: String?): Boolean = Armor.fits(slot, id)

    /**
     * Moves the best piece for each slot from the inventory onto the player.
     * Returns how many pieces were equipped.
     */
    fun equipBest(p: Player): Int {
        var equipped = 0
        for (i in 1..4) {
            val slot = Armor.slotName(i)
            val current = p.armor[i]
            val worn = Armor.of(current?.id)?.defense ?: -1
            var bestIndex = 0
            var bestDef = worn
            for (j in 1..S.totalSlots()) {
                val stack = p.inv[j] ?: continue
                val def = Armor.of(stack.id) ?: continue
                if (def.slot != slot) continue
                if (def.defense > bestDef) {
                    bestDef = def.defense
                    bestIndex = j
                }
            }
            if (bestIndex == 0) continue
            val incoming = p.inv[bestIndex] ?: continue
            p.inv[bestIndex] = current
            p.armor[i] = ItemStack(incoming.id, 1)
            equipped++
        }
        return equipped
    }
}
