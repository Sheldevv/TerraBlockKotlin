package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.MiningTarget
import terrablock.core.S
import terrablock.core.entities.BlockEntity
import terrablock.core.entities.BlockEntities
import terrablock.core.entities.Enemies
import terrablock.core.entities.PlayerSystem
import terrablock.core.network.NetClient
import terrablock.core.world.Chunks

/** Mining, placement and interaction driven by mouse buttons. */
object Mining {

    private const val G = Cfg.GRID

    fun worldMouse(screenX: Double, screenY: Double): Pair<Double, Double> {
        val wx = S.camera.x + (screenX - S.viewWidth / 2.0)
        val wy = S.camera.y + (screenY - S.viewHeight / 2.0)
        return wx to wy
    }

    fun mineSpeed(btype: String): Double {
        val def = S.blockDefs[btype] ?: return 99.0
        if (def.hard <= 0) return 99.0
        if (S.creativeMode) return 99.0
        val tool = S.equippedTool()
        var mult = 0.35
        if (tool != null) {
            mult = if (def.tool == "any" || def.tool == tool.type ||
                (tool.type == "hammer" && def.tool != "sword")
            ) {
                tool.speed * (tool.power / Math.max(def.hard, 0.4))
            } else {
                0.22
            }
        } else if (def.tool == "any") {
            mult = 0.65
        }
        return mult
    }

    fun blockAction(screenX: Double, screenY: Double, button: Int) {
        val (wx, wy) = worldMouse(screenX, screenY)
        val gx = Math.floorDiv(Math.floor(wx).toInt(), G) * G
        val gy = Math.floorDiv(Math.floor(wy).toInt(), G) * G
        val k = S.key(gx, gy)
        val p = S.player ?: return
        val dx = (gx + G / 2.0) - p.centerX
        val dy = (gy + G / 2.0) - p.centerY
        if (dx * dx + dy * dy > Cfg.mineReach * Cfg.mineReach) return

        when (button) {
            1 -> unitUse(gx, gy, k)
            2 -> unitBreak(gx, gy, k)
            3 -> unitPick(gx, k)
        }
    }

    private fun unitUse(gx: Int, gy: Int, k: Long) {
        val sel = S.selectedId()
        val existing = S.blocks[k]

        // 1. Sword: attack.
        if (sel != null && S.isTool(sel) && S.toolDefs[sel]?.type == "sword") {
            if (NetClient.connected) NetClient.attack() else Enemies.tryAttack()
            return
        }

        // 2. Wrench: one configure step, decided by the block definition.
        //    Bits, facing, platform height or the block's own menu.
        if (sel == "Wrench" && existing != null) {
            val message = Configure.cycle(existing)
            if (message != null) {
                S.showMsg(message, 1.6)
                return
            }
            // Nothing to configure: a chest still opens, anything else reports.
            val def = S.blockDefs[existing.type]
            if (def?.interact != null) {
                PlayerSystem.doInteract(existing)
                return
            }
            S.showMsg(Configure.describe(existing), 1.6)
            return
        }

        // 3. Torch on TNT: ignite.
        if (existing != null && existing.type == "Tnt" && sel == "Torch") {
            Tnt.ignite(gx, gy)
            return
        }

        // 4. Usable blocks: mod interactions and hooks first, then the built-in
        //    interaction names (chests, doors, workbenches, …).
        if (existing != null) {
            if (Registry.runInteraction(existing.type, existing)) return
            Registry.getBehavior(existing.type)?.onUse?.invoke(existing)
            val edef = S.blockDefs[existing.type]
            if (edef?.interact != null) {
                PlayerSystem.doInteract(existing)
                return
            }
        }

        // 5. Otherwise place the held block.
        if (sel != null && S.isBlock(sel) && sel != "CaveBlock") {
            if (S.blocks[k] == null) {
                if (S.creativeMode || S.remInv(sel, 1)) {
                    Chunks.place(gx, gy, sel, S.backgroundMode)
                } else {
                    S.showMsg("No ${S.displayName(sel)}", 1.3)
                }
            }
        }
    }

    private fun unitBreak(gx: Int, gy: Int, k: Long) {
        val b = if (S.backgroundMode) S.bgBlocks[k] else S.blocks[k]
        if (b != null && b.type != "CaveBlock") {
            val speed = mineSpeed(b.type)
            val target = S.miningTarget
            if (target != null && target.x == gx && target.y == gy &&
                target.bg == S.backgroundMode
            ) {
                S.miningProgress += speed * 0.018 * 9
            } else {
                S.miningTarget = MiningTarget(gx, gy, S.backgroundMode)
                S.miningProgress = speed * 0.12
            }
            val hard = S.blockDefs[b.type]?.hard ?: 1.0
            if (S.creativeMode || S.miningProgress >= hard) {
                Chunks.destroy(gx, gy, S.backgroundMode)
                S.miningProgress = 0.0
                S.miningTarget = null
            }
        } else {
            S.miningProgress = 0.0
            S.miningTarget = null
        }
    }

    private fun unitPick(gx: Int, k: Long) {
        val target = S.blocks[k] ?: return
        val targetId = target.type
        val inv = S.plr().inv
        val total = S.totalSlots()

        var found = -1
        for (i in 1..total) {
            val slot = inv[i]
            if (slot != null && slot.id == targetId) { found = i; break }
        }
        if (found < 0) {
            for (i in 1..total) {
                val slot = inv[i] ?: continue
                if (S.blockDefs[slot.id]?.drop == targetId) { found = i; break }
            }
        }
        if (found < 0) {
            S.showMsg("Not in inventory: $targetId", 1.2)
            return
        }
        if (found <= 10) {
            inv.hot = found
        } else {
            val tmp = inv[inv.hot]
            inv[inv.hot] = inv[found]
            inv[found] = tmp
        }
        S.showMsg("Selected ${S.displayName(targetId)}", 0.9)
    }

    /** Sand/gravel sweep, run every third tick. */
    private fun sandSweep() {
        var moved = 0
        for (b in S.blocks.values.toList()) {
            val def = S.blockDefs[b.type] ?: continue
            if (!def.falls) continue
            val below = S.blocks[S.key(b.x, b.y + G)]
            val belowLiquid = below != null && S.blockDefs[below.type]?.liquid == true
            if (below == null || S.isNonCollide(below.type, below.x, below.y) || belowLiquid) {
                Chunks.removeAt(b.x, b.y, false)
                Chunks.remember(b.x, b.y, false, null)
                Chunks.place(b.x, b.y + G, b.type, false)
                moved++
                if (moved > 35) break
            }
        }
    }

    fun updateFallingBlocks() {
        if (Math.floorMod(S.tickCount, 3L) == 0L) sandSweep()
    }

    init {
        Ticks.register(::updateFallingBlocks)
        Ticks.register(Water::tick)
        Ticks.register(Registry::tickBehaviors)
    }
}
