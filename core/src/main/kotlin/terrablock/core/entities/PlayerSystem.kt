package terrablock.core.entities

import terrablock.core.Cfg
import terrablock.core.ClientHooks
import terrablock.core.S
import terrablock.core.StationContext
import terrablock.core.data.Defs
import terrablock.core.model.Damageable
import terrablock.core.model.Player
import terrablock.core.systems.Registry
import terrablock.core.world.Noise

enum class Axis { X, Y }

/** Per-frame movement intent, filled in by whichever frontend is running. */
class Controls(
    var left: Boolean = false,
    var right: Boolean = false,
    var up: Boolean = false,
    var down: Boolean = false,
)

/**
 * Everything the player does that is not rendering: physics, collision,
 * hunger, interaction and respawn (port of `src/entities/player.lua`).
 */
object PlayerSystem {

    private const val G = Cfg.GRID

    fun createPlayer(): Player = Player()

    // --------------------------------------------------------- collision --
    /** Generic tile collision, shared with mobs. */
    fun collideEntity(e: Damageable, axis: Axis, dropThrough: Boolean = false) {
        val px = e.x
        val py = e.y
        val pw = e.w
        val ph = e.h
        val startX = Math.floorDiv(Math.floor(px).toInt(), G) * G - G
        val endX = Math.floorDiv(Math.floor(px + pw).toInt(), G) * G + G
        val startY = Math.floorDiv(Math.floor(py).toInt(), G) * G - G
        val endY = Math.floorDiv(Math.floor(py + ph).toInt(), G) * G + G
        e.onGround = false

        var x = startX
        while (x <= endX) {
            var y = startY
            while (y <= endY) {
                val b = S.blocks[S.key(x, y)]
                if (b != null) {
                    val def = S.blockDefs[b.type]
                    if (def != null && def.platform) {
                        if (axis == Axis.Y && e.vy >= 0 && !dropThrough) {
                            val ent = BlockEntities.get(b.x, b.y)
                            val pos = ent?.position ?: "top"
                            val platTop = b.y + BlockEntities.platformOffset(pos)
                            val feet = py + ph
                            if (feet >= platTop - 2 && feet <= platTop + 12) {
                                if (px < b.x + G && px + pw > b.x) {
                                    e.y = platTop - ph
                                    e.onGround = true
                                    e.vy = 0.0
                                }
                            }
                        }
                    } else if (!S.isNonCollide(b.type, b.x, b.y)) {
                        val bx = b.x
                        val by = b.y
                        if (px < bx + G && px + pw > bx && py < by + G && py + ph > by) {
                            if (axis == Axis.X) {
                                if (e.vx > 0) e.x = bx - pw
                                else if (e.vx < 0) e.x = bx + G.toDouble()
                                e.vx = 0.0
                            } else {
                                if (e.vy > 0) {
                                    e.y = by - ph
                                    e.onGround = true
                                    e.vy = 0.0
                                } else if (e.vy < 0) {
                                    e.y = by + G.toDouble()
                                    e.vy = 0.0
                                }
                            }
                        }
                    }
                }
                y += G
            }
            x += G
        }
    }

    // ------------------------------------------------------------ queries --
    fun playerOnClimbable(): Boolean {
        val p = S.player ?: return false
        val gx = Math.floorDiv(Math.floor(p.centerX).toInt(), G) * G
        val gy = Math.floorDiv(Math.floor(p.centerY).toInt(), G) * G
        for (ox in intArrayOf(-G, 0, G)) {
            for (oy in intArrayOf(-G, 0, G)) {
                val b = S.blocks[S.key(gx + ox, gy + oy)] ?: continue
                val def = S.blockDefs[b.type] ?: continue
                if (!def.climb) continue
                if (p.x < b.x + G && p.x + p.w > b.x &&
                    p.y < b.y + G && p.y + p.h > b.y
                ) {
                    return true
                }
            }
        }
        return false
    }

    fun playerInWater(): Boolean {
        val p = S.player ?: return false
        val cx = p.x + p.w / 2
        val cy = p.y + p.h * 0.6
        val gx = Math.floorDiv(Math.floor(cx).toInt(), G) * G
        val gy = Math.floorDiv(Math.floor(cy).toInt(), G) * G
        val b = S.blocks[S.key(gx, gy)] ?: return false
        return S.blockDefs[b.type]?.liquid == true
    }

    fun nearestTorchDist(px: Double, py: Double): Double {
        var best = 1e9
        for (b in S.blocks.values) {
            // Any block flagged "light" in its definition counts, so a content pack
            // can add lamps rather than being limited to the vanilla Torch.
            if (b.type == "Torch" || S.blockDefs[b.type]?.light == true) {
                val dx = (b.x + G / 2.0) - px
                val dy = (b.y + G / 2.0) - py
                val d = dx * dx + dy * dy
                if (d < best) best = d
            }
        }
        return Math.sqrt(best)
    }

    fun findInteractable(): terrablock.core.model.Block? {
        val p = S.player ?: return null
        val reach = Cfg.interactReach.toDouble()
        var best: terrablock.core.model.Block? = null
        var bestD = reach * reach
        for (b in S.blocks.values) {
            val def = S.blockDefs[b.type] ?: continue
            if (def.interact == null && !Registry.isUsable(b.type)) continue
            val dx = (b.x + G / 2.0) - p.centerX
            val dy = (b.y + G / 2.0) - p.centerY
            val d = dx * dx + dy * dy
            if (d < bestD) {
                bestD = d
                best = b
            }
        }
        return best
    }

    /** The block under the cursor if interactable, else the nearest one. */
    fun findInteractionTarget(): terrablock.core.model.Block? {
        val p = S.player ?: return findInteractable()
        val mx = S.viewWidth / 2.0 + pointerX()
        val my = S.viewHeight / 2.0 + pointerY()
        val wx = S.camera.x + (mx - S.viewWidth / 2.0)
        val wy = S.camera.y + (my - S.viewHeight / 2.0)
        val gx = Math.floorDiv(Math.floor(wx).toInt(), G) * G
        val gy = Math.floorDiv(Math.floor(wy).toInt(), G) * G
        val hovered = S.blocks[S.key(gx, gy)]
        if (hovered != null) {
            if (Registry.isUsable(hovered.type)) {
                val dx = (hovered.x + G / 2.0) - p.centerX
                val dy = (hovered.y + G / 2.0) - p.centerY
                val reach = Cfg.interactReach.toDouble()
                if (dx * dx + dy * dy < reach * reach) return hovered
            }
        }
        return findInteractable()
    }

    /** Screen-space pointer offset from the viewport centre (set by the client). */
    var pointer: PointProvider? = null

    fun pointerX(): Double = pointer?.x() ?: 0.0

    fun pointerY(): Double = pointer?.y() ?: 0.0

    interface PointProvider {
        fun x(): Double
        fun y(): Double
    }

    // -------------------------------------------------------- interaction --
    fun doInteract(blockIn: terrablock.core.model.Block? = null) {
        val b = blockIn ?: findInteractionTarget()
        if (b == null) {
            S.showMsg("Nothing to use nearby", 1.2)
            return
        }
        val def = S.blockDefs[b.type] ?: return

        // Mod hooks win over the built-in names, so a pack can replace a chest.
        if (Registry.runInteraction(b.type, b)) return
        Registry.getBehavior(b.type)?.onUse?.invoke(b)

        val kind = def.interact ?: return

        when (kind) {
            "door" -> {
                val k = S.key(b.x, b.y)
                val open = !(S.openDoors[k] ?: false)
                S.openDoors[k] = open
                S.showMsg(if (open) "Door opened" else "Door closed", 1.0)
            }

            "bed" -> {
                val p = S.plr()
                p.spawnX = b.x.toDouble()
                p.spawnY = b.y - p.h
                S.showMsg("Spawn set", 1.5)
                if (S.timeOfDay < 0.2 || S.timeOfDay > 0.8) {
                    if (S.bloodMoon) {
                        S.showMsg("Can't sleep during Blood Moon!", 2.5)
                    } else {
                        S.timeOfDay = 0.28
                        S.showMsg("Slept until morning", 2.0)
                    }
                }
            }

            "workbench", "anvil", "furnace", "chest" -> {
                S.stationOpen = true
                S.stationContext = StationContext()
                when (kind) {
                    "furnace" -> {
                        S.stationContext.furnaceKey = S.key(b.x, b.y)
                        BlockEntities.create(b.x, b.y, "Furnace")
                        ClientHooks.setStationTab?.invoke(2)
                    }
                    "chest" -> {
                        S.stationContext.chestKey = S.key(b.x, b.y)
                        S.chestStorage.getOrPut(S.key(b.x, b.y)) { HashMap() }
                        ClientHooks.setStationTab?.invoke(3)
                    }
                    else -> ClientHooks.setStationTab?.invoke(1)
                }
                S.inventoryOpen = false
            }

            "logic" -> {
                val logic = terrablock.core.systems.Logic
                val cell = logic.get(b.x, b.y)
                val wrench = S.selectedId() == "Wrench"
                if (wrench) {
                    // Bits, rotation or a menu, decided by the block definition.
                    terrablock.core.systems.Configure.cycle(b)?.let { S.showMsg(it, 1.6) }
                    return
                }
                when {
                    cell == null -> Unit
                    logic.isLever(b.type) -> logic.toggleLever(b.x, b.y)
                    logic.isButton(b.type) -> logic.pressButton(b.x, b.y)
                    else -> S.showMsg(
                        "${logic.displayType(cell.type)}: ${logic.inspect(cell)}",
                        2.4,
                    )
                }
            }

            "circuitboard" -> {
                // The design lives on the logic cell; create it if a save or a
                // block from before this system existed left it missing.
                terrablock.core.systems.Logic.onPlace(b.x, b.y, b.type)
                val cell = terrablock.core.systems.Logic.get(b.x, b.y) ?: return
                ClientHooks.openBoardEditor?.invoke(cell)
            }

            "programmable" -> {
                terrablock.core.systems.Logic.onPlace(b.x, b.y, b.type)
                val cell = terrablock.core.systems.Logic.get(b.x, b.y) ?: return
                ClientHooks.openProgramEditor?.invoke(cell)
            }
        }
    }

    fun tryEat() {
        val p = S.player ?: return
        val id = S.selectedId()
        val info = id?.let { S.consumable[it] }
        if (id == null || info == null) {
            S.showMsg("Select food (Mushroom, Apple, Gel…)", 1.5)
            return
        }
        if (p.health >= p.maxHealth && p.hunger >= p.maxHunger) {
            S.showMsg("Already full", 1.2)
            return
        }
        if (S.remInv(id, 1)) {
            p.health = Math.min(p.maxHealth, p.health + info.hp)
            p.hunger = Math.min(p.maxHunger, p.hunger + info.hunger)
            S.showMsg("+${info.hp} HP  +${info.hunger} food", 1.4)
        }
    }

    fun updateBloodMoon() {
        val isNight = S.timeOfDay < 0.18 || S.timeOfDay > 0.82
        if (!isNight) {
            S.bloodMoon = false
            return
        }
        val cycle = Math.floor(S.elapsed / Cfg.dayLength).toLong()
        if (S.bloodMoonChecked == cycle) return
        S.bloodMoonChecked = cycle
        if (Math.floorMod(cycle, 8L) == 0L && S.hash1(cycle.toInt(), S.currentSeed, 200) < 0.03) {
            S.bloodMoon = true
            S.showMsg("A Blood Moon is rising…", 4.0)
        } else {
            S.bloodMoon = false
        }
    }

    // ------------------------------------------------------------- update --
    fun updatePlayer(dt: Double, controls: Controls) {
        val p = S.player ?: return
        p.hurt = Math.max(0.0, p.hurt - dt)

        if (!S.creativeMode) p.flying = false

        if (!S.creativeMode) {
            val drain = 0.05 + Math.abs(p.vx) / p.speed * 0.08
            p.hunger = Math.max(0.0, p.hunger - dt * drain)
            if (p.hunger <= 0) p.health = Math.max(0, p.health - (dt * 1.0).toInt())
            if (p.hunger > 55 && p.health < p.maxHealth) {
                p.health = Math.min(p.maxHealth, p.health + (dt * 2.0).toInt().coerceAtLeast(0))
                p.hunger = Math.max(0.0, p.hunger - dt * 1.2)
            }
        }

        var move = 0
        if (controls.left) move -= 1
        if (controls.right) move += 1
        p.vx = move * p.speed
        if (move != 0) p.facing = move

        val climbing = playerOnClimbable()
        p.climbing = climbing
        val inWater = playerInWater()

        when {
            S.creativeMode && p.flying -> {
                p.vy = 0.0
                if (controls.up) p.vy = -240.0
                if (controls.down) p.vy = 240.0
                p.fallSpeed = 0.0
            }
            climbing && !S.ghostMode -> {
                p.vy = 0.0
                if (controls.up) p.vy = -120.0
                if (controls.down) p.vy = 120.0
                p.fallSpeed = 0.0
            }
            S.ghostMode -> {
                p.vy = 0.0
                if (controls.up) p.y -= 210 * dt
                if (controls.down) p.y += 210 * dt
            }
            inWater -> {
                p.vy += p.grav * 0.18 * dt
                p.vy *= (1 - 2.4 * dt)
                if (controls.up) p.vy = Math.max(-160.0, p.vy - 900 * dt)
                else if (controls.down) p.vy = Math.min(160.0, p.vy + 600 * dt)
                p.vx *= 0.72
                p.fallSpeed = 0.0
            }
            else -> {
                p.vy += p.grav * dt
                if (p.vy > 0) p.fallSpeed = p.vy
            }
        }

        p.x += p.vx * dt
        if (!S.ghostMode) collideEntity(p, Axis.X)

        p.y += p.vy * dt
        if (!S.ghostMode) {
            val wasFalling = p.fallSpeed
            collideEntity(p, Axis.Y, dropThrough = controls.down)
            if (p.onGround && !S.creativeMode && wasFalling > 560) {
                val dmg = Math.floor((wasFalling - 560) / 75).toInt()
                if (dmg > 0) {
                    val taken = terrablock.core.systems.ArmorSystem.reduce(dmg)
                    p.health = Math.max(0, p.health - taken)
                    S.showMsg("Fall -$taken", 1.4)
                }
            }
            if (p.onGround) {
                p.fallSpeed = 0.0
                p.lastJump = null
            }
        }

        // Safety net: a very long frame, a hole, or a bad save can drop the
        // player below the world. Put them back instead of falling forever.
        if (p.y > 3000.0) {
            S.showMsg("You fell out of the world — back to spawn", 2.5)
            p.x = p.spawnX
            p.y = if (p.spawnY != 0.0) p.spawnY
            else Noise.surfaceY(0, S.currentSeed) - p.h - 2
            p.vx = 0.0
            p.vy = 0.0
            p.fallSpeed = 0.0
            p.onGround = false
        }

        if (p.health <= 0) {
            S.showMsg("You died — returning to spawn", 3.0)
            p.health = p.maxHealth
            p.hunger = p.maxHunger
            p.x = p.spawnX
            p.y = if (p.spawnY != 0.0) p.spawnY
            else Noise.surfaceY(0, S.currentSeed) - p.h - 2
            p.vx = 0.0
            p.vy = 0.0
        }
    }

    // --------------------------------------------- jump / double-tap fly --
    fun jumpOrDrop(controls: Controls) {
        val p = S.player ?: return
        val now = S.elapsed

        if (S.creativeMode) {
            if (p.onGround) {
                p.vy = -p.jump
                p.onGround = false
                p.lastJump = now
                return
            }
            val last = p.lastJump
            if (last != null && now - last < 0.35) {
                p.flying = !p.flying
                p.vy = 0.0
                p.lastJump = null
                S.showMsg(
                    if (p.flying) "Fly: ON   (W up / S down)" else "Fly: OFF",
                    1.6,
                )
                return
            }
            p.lastJump = now
            return
        }

        if (!p.onGround || S.ghostMode || p.climbing) return
        if (controls.down) {
            p.y += 4
            p.onGround = false
        } else {
            p.vy = -p.jump
            p.onGround = false
        }
    }

    /** Rebuilds content-dependent state after mods or datapacks load. */
    fun contentLoaded() {
        if (S.creativeMode && S.player != null) CreativeInventory.fill()
    }

    init {
        // Touch the definitions so the object graph is initialised predictably.
        Defs.blocks.size
    }
}
