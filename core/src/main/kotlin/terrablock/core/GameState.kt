package terrablock.core

import terrablock.core.data.Armor
import terrablock.core.data.BlockDef
import terrablock.core.data.Consumable
import terrablock.core.data.CraftCategory
import terrablock.core.data.Defs
import terrablock.core.data.ItemDef
import terrablock.core.data.Recipe
import terrablock.core.data.Recipes
import terrablock.core.data.Rgb
import terrablock.core.data.SmeltRecipe
import terrablock.core.data.ToolDef
import terrablock.core.model.Block
import terrablock.core.model.Chunk
import terrablock.core.model.CombatFloat
import terrablock.core.model.Drop
import terrablock.core.model.EditKey
import terrablock.core.model.Enemy
import terrablock.core.model.Inventory
import terrablock.core.model.ItemStack
import terrablock.core.model.Particle
import terrablock.core.model.Player
import terrablock.core.model.Point2
import terrablock.core.model.PosKey
import terrablock.core.model.WorldEdit
import terrablock.core.systems.LogicCell

/**
 * Central mutable game state — the Kotlin equivalent of `src/state.lua`.
 *
 * The client and the headless server both drive this same object, so world
 * generation, block edits, logic circuits and inventories behave identically
 * in singleplayer and on a hosted server.
 */
object S {

    // ------------------------------------------------------------- content --
    val blockDefs: MutableMap<String, BlockDef> get() = Defs.blocks
    val toolDefs: MutableMap<String, ToolDef> get() = Defs.tools
    val itemOnly: MutableMap<String, ItemDef> get() = Defs.items
    val consumable: MutableMap<String, Consumable> get() = Defs.consumables
    val nonCollide: MutableSet<String> get() = Defs.nonCollide
    val recipes: MutableList<Recipe> get() = Recipes.recipes
    val smeltRecipes: MutableList<SmeltRecipe> get() = Recipes.smeltRecipes
    val craftCategories: MutableList<CraftCategory> get() = Recipes.craftCategories

    /** Localised display names, filled by datapacks. */
    val lang = LinkedHashMap<String, String>()

    /** Optional sprite path overrides, filled from content packs and saves. */
    val textureOverrides = HashMap<String, String>()

    // ----------------------------------------------------------- world data --
    val blocks = LinkedHashMap<Long, Block>()
    val bgBlocks = LinkedHashMap<Long, Block>()
    val loadedChunks = LinkedHashMap<Int, Chunk>()
    val worldEdits = LinkedHashMap<EditKey, WorldEdit>()

    var activeChunk: Chunk? = null
    var generatingChunk = false
    var lastStreamCenter: Int? = null
    var lastStreamRadius: Int = -1

    // -------------------------------------------------------- player/camera --
    var player: Player? = null
    val camera = Point2()

    // ------------------------------------------------------------ entities --
    val drops = ArrayList<Drop>()
    val enemies = ArrayList<Enemy>()
    val particles = ArrayList<Particle>()
    val combatFloats = ArrayList<CombatFloat>()
    var nextEnemyId = 1

    // ---------------------------------------------------------------- time --
    var timeOfDay = 0.28
    var currentSeed = 1

    /** Display name of the loaded world. Saved in the world file's header. */
    var worldName = ""
    var bloodMoon = false
    var bloodMoonChecked = -1L

    /** Seconds since the game started; replaces `love.timer.getTime()`. */
    var elapsed = 0.0

    /** Fixed-rate tick counter, used by logic, water and falling blocks. */
    var tickCount = 0L
    var tickAccumulator = 0.0

    // ------------------------------------------------------------ ui state --
    var gameState: GameState = GameState.MENU

    /** Viewport size, updated by the renderer every frame. */
    var viewWidth: Int = Cfg.windowWidth
    var viewHeight: Int = Cfg.windowHeight

    var backgroundMode = false
    var inventoryOpen = false
    var stationOpen = false
    var paused = false
    var ghostMode = false
    var debugMode = false

    var heldStack: ItemStack? = null
    var messageText = ""
    var messageTimer = 0.0
    var tooltipText: String? = null
    var tooltipX = 0f
    var tooltipY = 0f
    var interactHint: String? = null

    var blockActionTimer = 0.0
    var miningProgress = 0.0
    var miningTarget: MiningTarget? = null

    var craftCategory = 1
    var craftScroll = 0
    var craftClickDebounce = -1L

    var stationContext = StationContext()
    var openDoors = HashMap<Long, Boolean>()
    var chestStorage = HashMap<Long, MutableMap<Int, ItemStack?>>()
    var openChestKey: Long? = null
    var openFurnaceKey: Long? = null
    var tntFuses = ArrayList<TntFuse>()

    var creativeMode = false
    var hostilesEnabled = true
    var worldSettings = WorldSettings()

    /** Logic network, keyed by tile position. */
    var logic = HashMap<Long, LogicCell>()

    /** Whether the signal-source prompt is open (board/program editors own this). */
    var signalSourceOpen = false

    // --------------------------------------------------------------- utils --
    fun key(x: Int, y: Int): Long = PosKey.of(x, y)

    fun chunkIdx(x: Int): Int = Math.floorDiv(x, Cfg.CHUNK_W)

    fun chunkIdx(x: Double): Int = Math.floorDiv(Math.floor(x).toInt(), Cfg.CHUNK_W)

    fun snapX(x: Double): Int = Math.floorDiv(Math.floor(x).toInt(), Cfg.GRID) * Cfg.GRID

    fun snapY(y: Double): Int = Math.floorDiv(Math.floor(y).toInt(), Cfg.GRID) * Cfg.GRID

    fun totalSlots(): Int = if (creativeMode) Cfg.creativeSlots else Cfg.survivalSlots

    /**
     * Deterministic value hash, the Kotlin twin of `S.hash2`. Integer maths
     * keeps it reproducible on every JVM, which world generation relies on.
     */
    fun hash2(x: Int, y: Int, seed: Int, salt: Int): Double {
        var n = x.toLong() * 374761393L + y.toLong() * 668265263L +
            seed.toLong() * 1274126177L + salt.toLong() * 2246822519L
        n = Math.floorMod(n, 2147483647L)
        n = Math.floorMod(n * 1103515245L + 12345L, 2147483648L)
        return Math.floorMod(n, 100000L) / 100000.0
    }

    fun hash1(x: Int, seed: Int, salt: Int): Double = hash2(x, 0, seed, salt)

    fun showMsg(text: String, duration: Double = 2.2) {
        messageText = text
        messageTimer = duration
    }

    fun isNonCollide(type: String, x: Int, y: Int): Boolean {
        if (type == "Door") return openDoors[key(x, y)] == true
        return nonCollide.contains(type)
    }

    fun isTool(id: String?): Boolean = id != null && toolDefs.containsKey(id)

    fun isArmor(id: String?): Boolean = Armor.isArmor(id)

    /** Total defense of the worn armor, full-set bonus included. */
    fun armorDefense(): Int = player?.let { terrablock.core.systems.ArmorSystem.defense(it) } ?: 0

    fun isBlock(id: String?): Boolean = id != null && blockDefs.containsKey(id)

    fun isItem(id: String?): Boolean =
        id != null && (itemOnly.containsKey(id) || isTool(id) || isBlock(id) || isArmor(id))

    fun getColor(id: String): Rgb =
        blockDefs[id]?.color ?: toolDefs[id]?.color ?: itemOnly[id]?.color
            ?: Armor.of(id)?.color ?: Rgb(.5f, .5f, .5f)

    fun displayName(id: String): String =
        lang[id] ?: toolDefs[id]?.name ?: itemOnly[id]?.name ?: Armor.of(id)?.name ?: id

    // ----------------------------------------------------------- inventory --
    fun plr(): Player = player ?: error("Player has not been created yet")

    fun addInv(id: String, count: Int = 1): Boolean {
        val inv = plr().inv
        val total = totalSlots()
        if (isTool(id) || isArmor(id)) {
            for (i in 1..total) {
                if (inv[i] == null) { inv[i] = ItemStack(id, 1); return true }
            }
            return false
        }
        for (i in 1..total) {
            val slot = inv[i]
            if (slot != null && slot.id == id) { slot.count += count; return true }
        }
        for (i in 1..total) {
            if (inv[i] == null) { inv[i] = ItemStack(id, count); return true }
        }
        return false
    }

    fun remInv(id: String, count: Int = 1): Boolean {
        val inv = plr().inv
        for (i in 1..totalSlots()) {
            val slot = inv[i]
            if (slot != null && slot.id == id) {
                if (slot.count > count) { slot.count -= count; return true }
                if (slot.count == count) { inv[i] = null; return true }
            }
        }
        return false
    }

    fun countInv(id: String): Int {
        val inv = plr().inv
        var n = 0
        for (i in 1..totalSlots()) {
            val slot = inv[i]
            if (slot != null && slot.id == id) n += slot.count
        }
        return n
    }

    fun selectedId(): String? = plr().inv[plr().inv.hot]?.id

    fun equippedTool(): ToolDef? = selectedId()?.let { toolDefs[it] }

    fun maxStack(id: String): Int = if (isTool(id) || isArmor(id)) 1 else 999

    /** Puts the cursor-held stack back into the inventory (drop if full). */
    fun returnHeldStack() {
        val held = heldStack ?: return
        val inv = plr().inv
        val total = totalSlots()
        if (!isTool(held.id)) {
            for (i in 1..total) {
                val slot = inv[i]
                if (slot != null && slot.id == held.id) {
                    slot.count += held.count
                    heldStack = null
                    return
                }
            }
        }
        for (i in 1..total) {
            if (inv[i] == null) {
                inv[i] = held
                heldStack = null
                return
            }
        }
        heldStack = null
    }

    // ------------------------------------------------------------- queries --
    fun nearStation(type: String): Boolean {
        val p = player ?: return false
        val reach = Cfg.GRID * 5.0
        for (b in blocks.values) {
            if (b.type == type) {
                val dx = (b.x + Cfg.GRID / 2.0) - p.centerX
                val dy = (b.y + Cfg.GRID / 2.0) - p.centerY
                if (dx * dx + dy * dy < reach * reach) return true
            }
        }
        return false
    }

    fun canCraft(recipe: Recipe): Boolean =
        recipe.ingredients.all { countInv(it.id) >= it.count }

    fun blockAt(x: Int, y: Int): Block? = blocks[key(x, y)]

    fun bgBlockAt(x: Int, y: Int): Block? = bgBlocks[key(x, y)]

    /** Wipes everything that belongs to a single world (not content defs). */
    fun clearWorld() {
        blocks.clear()
        bgBlocks.clear()
        loadedChunks.clear()
        worldEdits.clear()
        activeChunk = null
        lastStreamCenter = null
        lastStreamRadius = -1
        drops.clear()
        enemies.clear()
        particles.clear()
        combatFloats.clear()
        openDoors.clear()
        chestStorage.clear()
        tntFuses.clear()
        logic.clear()
        miningProgress = 0.0
        miningTarget = null
    }

    /** Fresh inventory for a new world; creative mode fills it with everything. */
    fun giveStartingItems() {
        val p = plr()
        p.inv.clear()
        p.inv.hot = 1
        if (creativeMode) return
        addInv("WoodPickaxe", 1)
        addInv("WoodSword", 1)
        addInv("Torch", 12)
        addInv("Planks", 30)
        addInv("Workbench", 1)
    }
}

enum class GameState { MENU, WORLD_SELECT, WORLD_CREATE, MODS, SETTINGS, PLAYING }

class MiningTarget(var x: Int, var y: Int, var bg: Boolean)

class StationContext(var furnaceKey: Long? = null, var chestKey: Long? = null)

class TntFuse(var x: Int, var y: Int, var timer: Double)

class WorldSettings(
    var seed: Int = 1,
    var mode: String = "survival",
    var hostiles: Boolean = true,
)

/** Convenience: the inventory of the current player (nullable). */
val S.inv: Inventory? get() = player?.inv
