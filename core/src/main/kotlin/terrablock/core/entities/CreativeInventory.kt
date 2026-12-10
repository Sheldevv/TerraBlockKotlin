package terrablock.core.entities

import terrablock.core.Cfg
import terrablock.core.S

/** Creative-mode inventory loading (port of `player.fillCreativeInventory`). */
object CreativeInventory {

    fun fill() {
        val p = S.plr()
        p.inv.clear()

        val ids = ArrayList<String>()
        // Hidden defs are legacy aliases: same block, different stored id.
        S.blockDefs.keys.sorted().filterTo(ids) {
            it != "CaveBlock" && S.blockDefs[it]?.hidden != true
        }
        ids += S.toolDefs.keys.sorted()
        ids += terrablock.core.data.Armor.defs.keys.sorted()
        ids += S.itemOnly.keys.sorted()

        // Slot 1..10 is the hotbar; the rest is the grid.  The bag size follows
        // Cfg.creativeSlots, so a bigger catalog simply leaves spare slots.
        val capacity = Math.min(Cfg.creativeSlots, p.inv.capacity)
        for ((index, id) in ids.withIndex()) {
            if (index + 1 > capacity) break
            p.inv[index + 1] = terrablock.core.model.ItemStack(
                id,
                if (S.maxStack(id) == 1) 1 else 999,
            )
        }
        p.inv.hot = 1
        S.showMsg("Creative inventory loaded (${ids.size} items)", 2.5)
    }
}
