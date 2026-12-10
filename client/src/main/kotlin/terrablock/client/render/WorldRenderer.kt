package terrablock.client.render

import com.raylib.Raylib
import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.data.Rgb
import terrablock.core.entities.PlayerSystem
import terrablock.core.model.PosKey
import terrablock.core.network.NetClient
import terrablock.core.systems.Logic
import terrablock.core.systems.Mining

/** Draws the world layer: sky, blocks, entities, particles and darkness. */
object WorldRenderer {

    private fun sky(): Rgb {
        val t = S.timeOfDay
        if (S.bloodMoon && (t < 0.22 || t > 0.78)) return Rgb(0.25f, 0.05f, 0.08f)
        return when {
            t < 0.2 -> {
                val f = (t / 0.2).toFloat()
                Rgb(0.02f + f * 0.22f, 0.02f + f * 0.28f, 0.07f + f * 0.42f)
            }

            t < 0.3 -> {
                val f = ((t - 0.2) / 0.1).toFloat()
                Rgb(0.24f + f * 0.3f, 0.3f + f * 0.4f, 0.49f + f * 0.36f)
            }

            t < 0.7 -> Rgb(0.52f, 0.70f, 0.88f)

            t < 0.8 -> {
                val f = ((t - 0.7) / 0.1).toFloat()
                Rgb(0.52f - f * 0.18f, 0.7f - f * 0.32f, 0.88f - f * 0.48f)
            }

            else -> {
                val f = ((t - 0.8) / 0.2).toFloat()
                Rgb(0.34f - f * 0.32f, 0.38f - f * 0.36f, 0.4f - f * 0.33f)
            }
        }
    }

    fun draw(sw: Float, sh: Float) {
        Draw.rect(0f, 0f, sw, sh, Draw.c(sky()))

        val cam = S.camera
        val offX = (sw / 2f - cam.x).toFloat()
        val offY = (sh / 2f - cam.y).toFloat()
        val grid = Cfg.GRID.toFloat()

        val left = cam.x - sw / 2 - Cfg.GRID
        val right = cam.x + sw / 2 + Cfg.GRID
        val top = cam.y - sh / 2 - Cfg.GRID
        val bottom = cam.y + sh / 2 + Cfg.GRID

        for (block in S.bgBlocks.values) {
            if (block.x + Cfg.GRID < left || block.x > right || block.y + Cfg.GRID < top || block.y > bottom) continue
            Icons.drawBlock(block.type, block.x + offX, block.y + offY, grid, true, block)
        }
        for (block in S.blocks.values) {
            if (block.x + Cfg.GRID < left || block.x > right || block.y + Cfg.GRID < top || block.y > bottom) continue
            // Logic parts read their live state: levers and buttons swap sprites,
            // wires are tinted by the value running through them and pick the
            // connected sprite that matches their neighbouring wires.
            val cell = if (Logic.isLogic(block.type)) Logic.get(block.x, block.y) else null
            // A wire arm reaches any wireable component, not just other wires.
            val links = if (Logic.isWire(block.type)) {
                Logic.wireLinks { side ->
                    val neighbour = Logic.get(block.x + side.dx * Cfg.GRID, block.y + side.dy * Cfg.GRID)
                    neighbour != null && Logic.connects(neighbour.type)
                }
            } else {
                -1
            }
            // Configuration changes the sprite: a rotated gate looks rotated.
            val state = when {
                cell?.facing != null -> cell.facing!!.name
                S.blockDefs[block.type]?.configure == terrablock.core.systems.Configure.PLATFORM ->
                    terrablock.core.entities.BlockEntities.get(block.x, block.y)?.position
                        ?.replaceFirstChar { it.uppercase() }

                else -> null
            }
            Icons.drawBlock(block.type, block.x + offX, block.y + offY, grid, false, block, cell, links, state)
        }

        drawLogic(offX, offY, grid, left.toInt(), right.toInt(), top.toInt(), bottom.toInt())

        for (drop in S.drops) {
            Icons.drawIcon(drop.id, drop.x.toFloat() + 8f + offX, drop.y.toFloat() + 8f + offY, 15f)
        }

        for (enemy in S.enemies) {
            Icons.drawEnemy(enemy, offX, offY)
            Draw.rectOutline(
                enemy.x.toFloat() + offX, enemy.y.toFloat() + offY,
                enemy.w.toFloat(), enemy.h.toFloat(), Draw.c(0f, 0f, 0f, 0.35f),
            )
            if (enemy.health < enemy.max) {
                val pct = (enemy.health.toFloat() / enemy.max).coerceIn(0f, 1f)
                Draw.rect(
                    enemy.x.toFloat() + offX, enemy.y.toFloat() + offY - 5f,
                    enemy.w.toFloat() * pct, 3f, Draw.c(Rgb(0.85f, 0.15f, 0.15f)),
                )
            }
        }

        for (particle in S.particles) {
            val alpha = (particle.life / particle.max).toFloat()
            Draw.rect(
                particle.x.toFloat() + offX, particle.y.toFloat() + offY,
                particle.size.toFloat(), particle.size.toFloat(),
                Draw.c(particle.color, alpha),
            )
        }

        for (float in S.combatFloats) {
            val alpha = Math.min(1.0, Math.min(float.life / 0.35, float.life / float.max + 0.4)).toFloat()
            Draw.text(
                float.text, float.x.toFloat() - 8f + offX, float.y.toFloat() + offY,
                Draw.FONT_SMALL, Draw.c(float.color, alpha),
            )
        }

        S.player?.let { Icons.drawPlayer(it, offX, offY) }
        for (remote in NetClient.players.values) {
            Icons.drawRemotePlayer(remote.x, remote.y, remote.facing, remote.name, offX, offY)
        }

        // Tile highlight under the cursor.
        if (!S.inventoryOpen && !S.stationOpen && !S.paused && !CommandsState.open && !NetClient.chatOpen) {
            val (wx, wy) = Mining.worldMouse(Raylib.GetMouseX().toDouble(), Raylib.GetMouseY().toDouble())
            val tx = S.snapX(wx)
            val ty = S.snapY(wy)
            Draw.rectOutline(
                tx + offX, ty + offY, grid, grid,
                Draw.c(1f, 1f, 1f, 0.45f),
            )
        }

        drawDarkness(sw, sh, offX, offY)
    }

    /**
     * Live circuit readout drawn over the tiles: displays always show their
     * number, programmable circuits show an error dot or a compute pulse, and
     * the debug overlay prints every logic cell's value.
     */
    private fun drawLogic(
        offX: Float, offY: Float, grid: Float,
        left: Int, right: Int, top: Int, bottom: Int,
    ) {
        if (S.logic.isEmpty()) return
        for (cell in S.logic.values) {
            if (cell.x < left || cell.x > right || cell.y < top || cell.y > bottom) continue
            val px = cell.x + offX
            val py = cell.y + offY
            when {
                cell.type == "Display" -> {
                    Draw.rect(px + 2f, py + 2f, grid - 4f, grid - 4f, Draw.c(0.03f, 0.05f, 0.08f, 0.88f))
                    Draw.textCentered(
                        cell.value.toString().take(4), px,
                        py + (grid - Fonts.size(TextRole.CAPTION)) / 2f,
                        grid, TextRole.CAPTION,
                        Draw.c(if (cell.value > 0) Theme.accent else Theme.textDim),
                    )
                }

                cell.type == "ProgrammableCircuit" -> {
                    if (cell.error != null) {
                        Draw.circle(px + grid - 6f, py + 6f, 3f, Draw.c(Theme.danger))
                    } else if (cell.value > 0L) {
                        Draw.circle(px + grid - 6f, py + 6f, 2.5f, Draw.c(Theme.gold, 0.9f))
                    }
                }

                S.debugMode -> {
                    Draw.textCentered(
                        cell.value.toString().take(4), px, py + 1f, grid,
                        TextRole.CAPTION, Draw.c(Theme.gold, 0.9f),
                    )
                    if (cell.widthNote != null) {
                        Draw.circle(px + 4f, py + grid - 4f, 2f, Draw.c(Theme.info))
                    }
                }
            }
        }
    }

    private fun drawDarkness(sw: Float, sh: Float, offX: Float, offY: Float) {
        val night = S.timeOfDay < 0.22 || S.timeOfDay > 0.82
        if (!night) return
        var base = if (S.bloodMoon) 0.38 else 0.55
        base = if (S.timeOfDay < 0.22) {
            base * ((0.22 - S.timeOfDay) / 0.22)
        } else {
            base * ((S.timeOfDay - 0.82) / 0.18)
        }

        val player = S.player ?: return
        val px = player.x + player.w / 2
        val py = player.y + player.h / 2
        val torch = PlayerSystem.nearestTorchDist(px, py)
        var light = 0.0
        if (torch < Cfg.torchRadius) light = (1 - torch / Cfg.torchRadius) * 0.72
        val darkness = Math.max(0.0, base - light).toFloat()
        if (darkness <= 0f) return

        val color = if (S.bloodMoon) Rgb(0.15f, 0f, 0.02f) else Rgb(0f, 0f, 0.03f)
        Draw.rect(0f, 0f, sw, sh, Draw.c(color, darkness))
    }
}

/** Shared reference to the command console state, avoids a circular import. */
object CommandsState {
    var open: Boolean
        get() = terrablock.core.systems.Commands.open
        set(value) {
            terrablock.core.systems.Commands.open = value
        }
}
