package terrablock.core.entities

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.data.Rgb
import terrablock.core.model.CombatFloat
import terrablock.core.model.Drop
import terrablock.core.model.Particle

/** Item drops, particles and damage numbers (port of `src/entities/drops.lua`). */
object Drops {

    private const val G = Cfg.GRID

    fun spawnDrop(x: Int, y: Int, id: String, count: Int = 1) {
        if (S.drops.size >= Cfg.maxDrops) S.drops.removeAt(0)
        val seed = S.currentSeed
        S.drops += Drop(
            x = x + G * 0.2 + S.hash2(x, y, seed, 1) * G * 0.6,
            y = y + G * 0.2,
            id = id,
            count = count,
            life = Cfg.dropLife,
            bob = S.hash2(x, y, seed, 4) * 6.28,
        ).also {
            it.vx = (S.hash2(x, y, seed, 2) - 0.5) * 90
            it.vy = -50 - S.hash2(x, y, seed, 3) * 50
        }
    }

    fun updateDrops(dt: Double) {
        val player = S.player ?: return
        for (i in S.drops.indices.reversed()) {
            val d = S.drops[i]
            d.life -= dt
            d.bob += dt * 3
            d.vy += 620 * dt
            d.x += d.vx * dt
            d.y += d.vy * dt
            d.vx *= (1 - 2.2 * dt)

            // Land on the solid tile below.
            val gx = Math.floorDiv(Math.floor(d.x).toInt(), G) * G
            val gy = Math.floorDiv(Math.floor(d.y).toInt(), G) * G + G
            val b = S.blocks[S.key(gx, gy)]
            if (b != null) {
                val def = S.blockDefs[b.type]
                if (def != null && def.solid && !S.isNonCollide(b.type, b.x, b.y)) {
                    d.y = gy - 8.0
                    d.vy = 0.0
                    d.vx *= 0.82
                }
            }

            // Forgiving pickup box: the icon is centred at (x+8, y+8).
            val adx = Math.abs((d.x + 8) - player.centerX)
            val ady = Math.abs((d.y + 8) - player.centerY)
            if (adx < 34 && ady < 62) {
                if (S.addInv(d.id, d.count)) {
                    S.drops.removeAt(i)
                    S.showMsg("+${d.count} ${S.displayName(d.id)}", 1.1)
                }
            } else if (d.life <= 0) {
                S.drops.removeAt(i)
            }
        }
    }

    fun spawnParts(x: Double, y: Double, col: Rgb?, n: Int = 7) {
        val color = floatArrayOf(
            col?.r ?: 0.55f,
            col?.g ?: 0.55f,
            col?.b ?: 0.55f,
        )
        for (i in 1..n) {
            S.particles += Particle(
                x = x + G / 2.0,
                y = y + G / 2.0,
                vx = (Math.random() - 0.5) * 130,
                vy = (Math.random() - 0.5) * 130 - 35,
                life = 0.35 + Math.random() * 0.4,
                max = 0.6,
                color = color,
                size = 2 + Math.random() * 3,
            )
        }
    }

    fun spawnParts(x: Int, y: Int, col: Rgb?, n: Int = 7) =
        spawnParts(x.toDouble(), y.toDouble(), col, n)

    fun updateParts(dt: Double) {
        for (i in S.particles.indices.reversed()) {
            val p = S.particles[i]
            p.life -= dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += 280 * dt
            if (p.life <= 0) S.particles.removeAt(i)
        }
    }

    fun spawnDamageNumber(x: Double, y: Double, amount: Int, color: FloatArray? = null) {
        S.combatFloats += CombatFloat(
            x = x,
            y = y,
            text = amount.toString(),
            color = color ?: floatArrayOf(1f, 0.35f, 0.2f),
        )
    }

    fun updateDamageNumbers(dt: Double) {
        for (i in S.combatFloats.indices.reversed()) {
            val f = S.combatFloats[i]
            f.life -= dt
            f.y += f.vy * dt
            f.vy += 28 * dt
            if (f.life <= 0) S.combatFloats.removeAt(i)
        }
    }
}
