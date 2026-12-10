package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.TntFuse
import terrablock.core.entities.Drops
import terrablock.core.network.NetClient
import terrablock.core.world.Chunks

/** TNT: fuse timers, chained blasts, block damage and knockback. */
object Tnt {

    private const val G = Cfg.GRID

    private fun falloff(distTiles: Double, radius: Double): Double {
        if (distTiles >= radius) return 0.0
        val t = 1.0 - distTiles / radius
        return Cfg.tnt.minFrac + (1.0 - Cfg.tnt.minFrac) * t
    }

    private fun damageAt(maxDmg: Int, distTiles: Double, radius: Double): Int {
        val f = falloff(distTiles, radius)
        if (f <= 0) return 0
        return Math.max(1, Math.floor(maxDmg * f + 0.5).toInt())
    }

    fun damageEnemiesAt(x: Int, y: Int, showNumbers: Boolean = true) {
        val cx = x + G / 2.0
        val cy = y + G / 2.0
        for (e in S.enemies) {
            val edx = e.centerX - cx
            val edy = e.centerY - cy
            val distTiles = Math.sqrt(edx * edx + edy * edy) / G
            val dmg = damageAt(Cfg.tnt.enemyDamage, distTiles, Cfg.tnt.entityRadius)
            if (dmg > 0) {
                e.health -= dmg
                e.hurt = 0.4
                if (edx != 0.0) e.vx += (if (edx > 0) 1 else -1) * 180.0
                if (showNumbers) {
                    Drops.spawnDamageNumber(e.centerX, e.y, dmg, floatArrayOf(1f, 0.7f, 0.2f))
                }
            }
        }
    }

    fun ignite(x: Int, y: Int, fuse: Double = Cfg.tnt.fuse) {
        if (S.tntFuses.any { it.x == x && it.y == y }) return
        S.tntFuses += TntFuse(x, y, fuse)
        S.showMsg(
            "TNT lit!  (${Cfg.tnt.playerDamage} / ${Cfg.tnt.enemyDamage} dmg)",
            1.2,
        )
    }

    private fun explode(x: Int, y: Int) {
        val cx = x + G / 2.0
        val cy = y + G / 2.0
        Drops.spawnParts(x.toDouble(), y.toDouble(), terrablock.core.data.Rgb(0.95f, 0.45f, 0.08f), 28)
        Drops.spawnParts(x.toDouble(), y.toDouble(), terrablock.core.data.Rgb(1f, 0.85f, 0.3f), 12)

        val toKill = ArrayList<terrablock.core.model.Block>()
        val chained = ArrayList<terrablock.core.model.Block>()
        for (b in S.blocks.values.toList()) {
            val bdx = (b.x + G / 2.0) - cx
            val bdy = (b.y + G / 2.0) - cy
            val distTiles = Math.sqrt(bdx * bdx + bdy * bdy) / G
            if (b.type == "Tnt" && !(b.x == x && b.y == y) && distTiles <= Cfg.tnt.blockRadius + 1) {
                chained += b
            } else if (distTiles < Cfg.tnt.blockRadius) {
                val def = S.blockDefs[b.type]
                val power = Cfg.tnt.blastPower * falloff(distTiles, Cfg.tnt.blockRadius)
                if (def != null && b.type != "CaveBlock" && def.hard < power) toKill += b
            }
        }
        for (b in toKill) Chunks.destroy(b.x, b.y, false)
        for (b in chained) ignite(b.x, b.y, Cfg.tnt.chainDelay)

        val p = S.player
        if (p != null) {
            val pdx = p.centerX - cx
            val pdy = p.centerY - cy
            val pDist = Math.sqrt(pdx * pdx + pdy * pdy) / G
            val dmg = damageAt(Cfg.tnt.playerDamage, pDist, Cfg.tnt.entityRadius)
            if (dmg > 0) {
                val taken = ArmorSystem.reduce(dmg)
                p.health = Math.max(0, p.health - taken)
                p.hurt = 0.5
                val knockback = Cfg.tnt.knockback * (1 - pDist / Cfg.tnt.entityRadius)
                if (pdx != 0.0 || pdy != 0.0) {
                    val len = Math.sqrt(pdx * pdx + pdy * pdy)
                    p.vx += (pdx / len) * knockback
                    p.vy += (pdy / len) * knockback * 0.7 - 80
                } else {
                    p.vy -= 180
                }
                Drops.spawnDamageNumber(p.centerX, p.y, dmg, floatArrayOf(1f, 0.28f, 0.2f))
                S.showMsg("TNT  -$dmg HP  (max ${Cfg.tnt.playerDamage})", 2.0)
            }
        }

        if (NetClient.connected) NetClient.blast(x, y) else damageEnemiesAt(x, y, true)
    }

    fun updateTnt(dt: Double) {
        for (i in S.tntFuses.indices.reversed()) {
            val fuse = S.tntFuses[i]
            fuse.timer -= dt
            if (fuse.timer <= 0) {
                val b = S.blocks[S.key(fuse.x, fuse.y)]
                if (b != null && b.type == "Tnt") {
                    Chunks.removeAt(fuse.x, fuse.y, false)
                    Chunks.remember(fuse.x, fuse.y, false, null)
                }
                explode(fuse.x, fuse.y)
                S.tntFuses.removeAt(i)
            }
        }
    }
}
