package terrablock.core.entities

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.model.Damageable
import terrablock.core.model.Enemy
import terrablock.core.model.centerX
import terrablock.core.model.centerY
import terrablock.core.world.Noise

/** Enemy spawning and AI, usable by singleplayer and the server. */
object Enemies {

    private const val G = Cfg.GRID

    fun spawnEnemy(x: Double, y: Double, kind: String? = null) {
        if (S.enemies.size >= Cfg.maxEnemies) return
        val resolved = kind ?: "slime"
        val enemy = Enemy(S.nextEnemyId++, resolved, x, y)
        enemy.speed = 50 + Math.random() * 35
        enemy.w = 28.0
        enemy.h = 26.0

        when (resolved) {
            "bat" -> {
                enemy.w = 22.0; enemy.h = 18.0
                enemy.health = 12; enemy.max = 12
                enemy.dmg = 4; enemy.speed = 90.0; enemy.flying = true
            }
            "zombie" -> {
                enemy.w = 26.0; enemy.h = 36.0
                enemy.health = 30; enemy.max = 30
                enemy.dmg = 8; enemy.speed = 40.0
            }
            "blood" -> {
                enemy.w = 30.0; enemy.h = 30.0
                enemy.health = 40; enemy.max = 40
                enemy.dmg = 12; enemy.speed = 70.0
            }
        }

        if (S.bloodMoon) {
            enemy.health = Math.floor(enemy.health * 1.35).toInt()
            enemy.max = enemy.health
            enemy.dmg = Math.floor(enemy.dmg * 1.25).toInt()
            enemy.speed *= 1.12
        }
        S.enemies += enemy
    }

    /** Line of sight between two points; solid tiles block it. */
    private fun hasLineOfSight(x1: Double, y1: Double, x2: Double, y2: Double): Boolean {
        val steps = 14
        for (i in 1 until steps) {
            val t = i.toDouble() / steps
            val sx = x1 + (x2 - x1) * t
            val sy = y1 + (y2 - y1) * t
            val gx = Math.floorDiv(Math.floor(sx).toInt(), G) * G
            val gy = Math.floorDiv(Math.floor(sy).toInt(), G) * G
            val b = S.blocks[S.key(gx, gy)] ?: continue
            if (!S.isNonCollide(b.type, b.x, b.y)) return false
        }
        return true
    }

    fun updateEnemies(dt: Double, targetsIn: List<Damageable>? = null) {
        if (!S.hostilesEnabled || S.creativeMode) return
        val targets = targetsIn ?: listOfNotNull(S.player)
        if (targets.isEmpty()) return

        val night = S.timeOfDay < 0.2 || S.timeOfDay > 0.82
        val spawnRate = when {
            S.bloodMoon -> 0.025
            night -> 0.01
            else -> 0.002
        }
        val maxEnemies = if (S.bloodMoon) 14 else 8

        if (S.enemies.size < maxEnemies && Math.random() < spawnRate) {
            val target = targets[(Math.random() * targets.size).toInt().coerceIn(0, targets.size - 1)]
            val sx = target.centerX + (if (Math.random() > 0.5) 1 else -1) *
                (Cfg.monsterSpawnRadius + Math.random() * Cfg.monsterSpawnSpread)
            val col = Math.floorDiv(Math.floor(sx).toInt(), G) * G
            val sy = Noise.surfaceY(col, S.currentSeed)
            val kinds = arrayOf("slime", "slime", "bat", "zombie")
            spawnEnemy(sx, sy - 50.0, kinds[(Math.random() * kinds.size).toInt()])
        }

        for (i in S.enemies.indices.reversed()) {
            val e = S.enemies[i]
            e.hurt = Math.max(0.0, e.hurt - dt)
            e.atkCd = Math.max(0.0, e.atkCd - dt)

            val cx = e.centerX
            val cy = e.centerY
            var target = targets[0]
            var dx = 0.0
            var dy = 0.0
            var dist = Double.MAX_VALUE
            for (candidate in targets) {
                val cdx = candidate.centerX - cx
                val cdy = candidate.centerY - cy
                val d = Math.sqrt(cdx * cdx + cdy * cdy)
                if (d < dist) {
                    target = candidate
                    dx = cdx
                    dy = cdy
                    dist = d
                }
            }
            val pcx = target.centerX
            val pcy = target.centerY

            if (dist < 520 && hasLineOfSight(cx, cy, pcx, pcy)) {
                e.vx = (if (dx > 0) 1 else -1) * e.speed
            } else {
                e.vx = 0.0
            }

            if (e.flying) {
                e.vy = (if (dy > 0) 1 else -1) * e.speed * 0.6
                e.x += e.vx * dt
                e.y += e.vy * dt
            } else {
                e.vy += 920 * dt

                // Look one tile ahead: hop over walls.
                if (Math.abs(e.vx) > 1 && e.onGround) {
                    val aheadX = e.x + (if (e.vx > 0) e.w + 2 else -2.0)
                    val feet = e.y + e.h
                    val aheadGy = Math.floorDiv(feet.toInt(), G) * G - 1
                    val aheadGx = Math.floorDiv(Math.floor(aheadX).toInt(), G) * G
                    val wall = S.blocks[S.key(aheadGx, aheadGy)]
                    val platform = wall?.let { S.blockDefs[it.type]?.platform } ?: false
                    if (wall != null && !S.isNonCollide(wall.type, wall.x, wall.y) && !platform) {
                        e.vy = -420.0
                    }
                }

                e.x += e.vx * dt
                PlayerSystem.collideEntity(e, Axis.X)
                e.y += e.vy * dt
                PlayerSystem.collideEntity(e, Axis.Y)
            }

            // Attack only when adjacent and in sight.
            val adjacent = dx * dx + dy * dy < 34 * 34
            if (adjacent && e.atkCd <= 0 && e.hurt <= 0 &&
                hasLineOfSight(cx, cy, pcx, pcy)
            ) {
                // A worn armor set softens the hit; mobs hit each other raw.
                val dmg = if (target === S.player) {
                    terrablock.core.systems.ArmorSystem.reduce(e.dmg)
                } else {
                    e.dmg
                }
                target.health = Math.max(0, target.health - dmg)
                target.hurt = 0.4
                e.atkCd = 1.15
                if (target === S.player) S.showMsg("Hit -$dmg HP", 1.0)
            }

            if (e.health <= 0) {
                Drops.spawnDrop(e.x.toInt(), e.y.toInt(), "Gel", 1 + (Math.random() * 2).toInt())
                if (Math.random() > 0.6) Drops.spawnDrop(e.x.toInt(), e.y.toInt(), "Coal", 1)
                S.enemies.removeAt(i)
            }
        }
    }

    /** Melee attack against the nearest mob in reach (singleplayer). */
    fun tryAttack() {
        val player = S.player ?: return
        val tool = S.equippedTool()
        val dmg = tool?.dmg ?: 3
        val reach = 52.0
        for (e in S.enemies) {
            val dx = e.centerX - player.centerX
            val dy = e.centerY - player.centerY
            if (dx * dx + dy * dy < reach * reach) {
                e.health -= dmg
                e.hurt = 0.3
                e.vx = (if (dx > 0) 1 else -1) * 130.0
                Drops.spawnParts(e.x, e.y, terrablock.core.data.Rgb(0.85f, 0.2f, 0.2f), 5)
                Drops.spawnDamageNumber(e.centerX, e.y, dmg, floatArrayOf(1f, 0.8f, 0.2f))
                return
            }
        }
    }
}
