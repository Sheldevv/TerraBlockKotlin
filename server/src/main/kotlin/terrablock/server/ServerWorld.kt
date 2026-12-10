package terrablock.server

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.entities.BlockEntities
import terrablock.core.entities.Enemies
import terrablock.core.model.Damageable
import terrablock.core.model.EditKey
import terrablock.core.model.Player
import terrablock.core.model.WorldEdit
import terrablock.core.systems.Logic
import terrablock.core.systems.Tnt
import terrablock.core.world.Chunks

/**
 * Server-side world: owns terrain, edits, mobs and the clock.
 *
 * The client never simulates mobs while connected — it renders the snapshots
 * this object produces (same split as `server/world.lua`).
 */
object ServerWorld {

    /** Stub player so shared systems that assume `S.player` keep working. */
    private val stub = Player()

    fun start(seed: Int) {
        S.player = stub
        S.nextEnemyId = 1
        S.creativeMode = false
        S.hostilesEnabled = true
        S.currentSeed = seed
        Chunks.resetWorld(seed)
        S.timeOfDay = 0.28
    }

    fun update(dt: Double, players: List<Peer>) {
        if (players.isEmpty()) return

        // Mirror the first player onto the shared stub so logic/water/lighting
        // code paths that read S.player stay valid.
        players.first().let { first ->
            stub.x = first.x
            stub.y = first.y
            stub.w = first.w
            stub.h = first.h
            stub.health = first.health
            stub.hurt = first.hurt
        }
        S.creativeMode = false
        S.timeOfDay = (S.timeOfDay + dt / Cfg.dayLength) % 1.0
        for (player in players) player.hurt = Math.max(0.0, player.hurt - dt)

        ensurePlayerChunks(players)
        Enemies.updateEnemies(dt, players.map { it as Damageable })
    }

    private fun ensurePlayerChunks(players: List<Peer>) {
        val wanted = HashSet<Int>()
        for (player in players) {
            val center = S.chunkIdx(player.x)
            for (index in center - 2..center + 2) {
                wanted += index
                Chunks.ensureChunkLoaded(index)
            }
        }
        for (index in S.loadedChunks.keys.toList()) {
            if (index !in wanted) Chunks.unloadChunk(index)
        }
    }

    fun applyEdit(x: Int, y: Int, background: Boolean, blockType: String?) {
        val key = S.key(x, y)
        S.worldEdits[EditKey(x, y, background)] = WorldEdit(x, y, background, blockType)

        val chunk = S.loadedChunks[S.chunkIdx(x)] ?: return
        val k = key
        val oldBlock = if (background) chunk.bgBlocks[k] else chunk.blocks[k]

        val previous = S.generatingChunk
        S.generatingChunk = true
        try {
            Chunks.removeAt(x, y, background)
            if (oldBlock != null && !background) {
                BlockEntities.destroy(x, y)
                S.openDoors.remove(k)
                if (Logic.isLogic(oldBlock.type)) Logic.onDestroy(x, y)
            }
            if (blockType != null) Chunks.place(x, y, blockType, background)
        } finally {
            S.generatingChunk = previous
        }
    }

    fun attack(player: Peer, mobId: Int, damage: Int): Boolean {
        val px = player.x + player.w / 2
        val py = player.y + player.h / 2
        for (enemy in S.enemies) {
            if (enemy.id == mobId) {
                val dx = enemy.centerX - px
                val dy = enemy.centerY - py
                if (dx * dx + dy * dy > 52 * 52) return false
                enemy.health -= damage
                enemy.hurt = 0.3
                enemy.vx = (if (dx > 0) 1 else -1) * 130.0
                return true
            }
        }
        return false
    }

    fun damageEnemiesAt(x: Int, y: Int) {
        Tnt.damageEnemiesAt(x, y, false)
    }

    fun enemies() = S.enemies

    fun mobCount() = S.enemies.size
}
