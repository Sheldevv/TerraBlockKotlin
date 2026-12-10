package terrablock.core.world

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.entities.BlockEntity
import terrablock.core.entities.CreativeInventory
import terrablock.core.entities.BlockEntities
import terrablock.core.entities.Drops
import terrablock.core.model.Block
import terrablock.core.model.Chunk
import terrablock.core.model.EditKey
import terrablock.core.model.PosKey
import terrablock.core.model.WorldEdit
import terrablock.core.systems.Logic

/**
 * Chunk storage and all world mutations.
 *
 * Both layers (foreground and background) are kept in the global maps, exactly
 * like `S.blocks` / `S.bgBlocks` in the Lua build, plus a per-chunk map so that
 * unloading a chunk is cheap.
 */
object Chunks {

    /**
     * Set by the client when a local edit should be sent to a server. Kept as a
     * hook so this module never depends on networking or UI code.
     */
    var editListener: ((x: Int, y: Int, bg: Boolean, type: String?) -> Unit)? = null

    fun remember(x: Int, y: Int, bg: Boolean, type: String?) {
        S.worldEdits[EditKey(x, y, bg)] = WorldEdit(x, y, bg, type)
        if (!S.generatingChunk) editListener?.invoke(x, y, bg, type)
    }

    fun place(x: Int, y: Int, btype: String, bgIn: Boolean = false): Boolean {
        val gx = Math.floorDiv(x, Cfg.GRID) * Cfg.GRID
        val gy = Math.floorDiv(y, Cfg.GRID) * Cfg.GRID
        val k = S.key(gx, gy)
        val ci = S.chunkIdx(gx)
        var chunk = S.activeChunk ?: S.loadedChunks[ci]
        if (chunk == null) chunk = ensureChunkLoaded(ci)
        val active = S.activeChunk
        if (active != null && (gx < active.firstX || gx >= active.lastX)) return false

        val bg = bgIn || btype == "CaveBlock"
        val targetMap = if (bg) chunk.bgBlocks else chunk.blocks
        val globalMap = if (bg) S.bgBlocks else S.blocks

        if (targetMap.containsKey(k)) return false
        if (btype != "CaveBlock" && !S.blockDefs.containsKey(btype)) return false

        val b = Block(gx, gy, btype)
        targetMap[k] = b
        globalMap[k] = b

        if (!S.generatingChunk) remember(gx, gy, bg, btype)
        if (btype == "Door") S.openDoors[k] = false
        if (btype == "Platform") BlockEntities.create(gx, gy, "Platform")
        if (Logic.isLogic(btype)) Logic.onPlace(gx, gy, btype)
        terrablock.core.systems.Registry.getBehavior(btype)?.onPlace?.invoke(b)
        return true
    }

    /** Removes a tile and returns its type, or null when nothing was there. */
    fun removeAt(x: Int, y: Int, bg: Boolean): String? {
        val k = S.key(x, y)
        val chunk = S.loadedChunks[S.chunkIdx(x)] ?: return null
        val targetMap = if (bg) chunk.bgBlocks else chunk.blocks
        val globalMap = if (bg) S.bgBlocks else S.blocks
        val b = targetMap.remove(k) ?: return null
        globalMap.remove(k)
        terrablock.core.systems.Registry.getBehavior(b.type)?.onBreak?.invoke(b)
        return b.type
    }

    /**
     * Player-initiated break: drops loot, refreshes block entities and logic,
     * and records the edit for chunk regeneration.
     */
    fun destroy(x: Int, y: Int, bg: Boolean): Boolean {
        val gx = Math.floorDiv(x, Cfg.GRID) * Cfg.GRID
        val gy = Math.floorDiv(y, Cfg.GRID) * Cfg.GRID
        val btype = removeAt(gx, gy, bg) ?: return false
        if (S.generatingChunk) return true

        remember(gx, gy, bg, null)
        BlockEntities.destroy(gx, gy)
        if (Logic.isLogic(btype)) Logic.onDestroy(gx, gy)

        val def = S.blockDefs[btype]
        if (def?.drop != null) Drops.spawnDrop(gx, gy, def.drop!!, 1)
        if (def != null) Drops.spawnParts(gx, gy, def.color)
        if ((btype == "Leaves" || btype == "PineLeaves") && Math.random() < 0.08) {
            Drops.spawnDrop(gx, gy, "Apple", 1)
        }
        return true
    }

    /** Replays recorded edits onto a freshly generated chunk. */
    fun applyEdits(chunk: Chunk) {
        for (edit in S.worldEdits.values.toList()) {
            if (edit.x >= chunk.firstX && edit.x < chunk.lastX) {
                removeAt(edit.x, edit.y, edit.bg)
                if (edit.type != null) place(edit.x, edit.y, edit.type!!, edit.bg)
            }
        }
    }

    fun unloadChunk(index: Int) {
        val chunk = S.loadedChunks.remove(index) ?: return
        for (b in chunk.blocks.values) S.blocks.remove(PosKey.of(b.x, b.y))
        for (b in chunk.bgBlocks.values) S.bgBlocks.remove(PosKey.of(b.x, b.y))
    }

    fun ensureChunkLoaded(index: Int): Chunk {
        S.loadedChunks[index]?.let { return it }
        val chunk = Chunk(index)
        S.loadedChunks[index] = chunk
        S.activeChunk = chunk
        TerrainGen.generateChunkData(chunk)
        applyEdits(chunk)
        S.activeChunk = null
        return chunk
    }

    fun updateStreaming() {
        val player = S.player ?: return
        val center = S.chunkIdx(player.x)
        val radius = 2
        if (S.lastStreamCenter == center && S.lastStreamRadius == radius) return
        S.lastStreamCenter = center
        S.lastStreamRadius = radius
        for (i in center - radius..center + radius) ensureChunkLoaded(i)
        for (idx in S.loadedChunks.keys.toList()) {
            if (idx < center - radius - 1 || idx > center + radius + 1) unloadChunk(idx)
        }
    }

    /** Full world reset — used for new games, seeds and server worlds. */
    fun resetWorld(seed: Int = (1..99999).random()) {
        // A world can exist before the client has spawned its player (a server
        // welcome, for example); creating one here keeps this call total.
        if (S.player == null) S.player = terrablock.core.entities.PlayerSystem.createPlayer()
        S.currentSeed = seed
        S.clearWorld()
        S.timeOfDay = 0.28
        S.bloodMoon = false
        S.bloodMoonChecked = -1

        val p = S.plr()
        p.x = 0.0
        p.y = -Cfg.GRID * 10.0
        p.vx = 0.0
        p.vy = 0.0
        p.health = p.maxHealth
        p.hunger = p.maxHunger
        p.flying = false
        p.lastJump = null
        p.spawnX = 0.0
        p.spawnY = -Cfg.GRID * 10.0
        for (i in 1..4) p.armor[i] = null
        S.openChestKey = null
        S.giveStartingItems()
        p.inv.hot = 1

        if (S.creativeMode) CreativeInventory.fill()

        ensureChunkLoaded(0)
        ensureChunkLoaded(-1)
        ensureChunkLoaded(1)

        val sy = Noise.surfaceY(0, S.currentSeed)
        p.y = sy - p.h - 2
        p.spawnX = p.x
        p.spawnY = p.y
        S.camera.x = p.x
        S.camera.y = p.y
        S.showMsg("Seed ${S.currentSeed} — smooth world", 3.0)
    }
}
