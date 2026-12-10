package terrablock.core.model

import terrablock.core.Cfg

/** Packs tile coordinates into a single map key. */
object PosKey {
    fun of(x: Int, y: Int): Long = (x.toLong() shl 32) xor (y.toLong() and 0xFFFF_FFFFL)

    fun xOf(key: Long): Int = (key shr 32).toInt()

    fun yOf(key: Long): Int = key.toInt()

    fun format(key: Long): String = "${xOf(key)},${yOf(key)}"

    /** Parses the `"x,y"` form used by the network protocol and save files. */
    fun parse(text: String): Long? {
        val comma = text.indexOf(',')
        if (comma <= 0) return null
        val x = text.substring(0, comma).trim().toIntOrNull() ?: return null
        val y = text.substring(comma + 1).trim().toIntOrNull() ?: return null
        return of(x, y)
    }
}

/** A single placed tile. Positions are always snapped to the grid. */
class Block(val x: Int, val y: Int, var type: String) {
    val key: Long get() = PosKey.of(x, y)
}

/** One world slice, kept loaded while its column is near the player. */
class Chunk(val index: Int) {
    val firstX: Int = index * Cfg.CHUNK_W
    val lastX: Int = (index + 1) * Cfg.CHUNK_W
    val blocks = LinkedHashMap<Long, Block>()
    val bgBlocks = LinkedHashMap<Long, Block>()

    fun contains(x: Int): Boolean = x >= firstX && x < lastX
}

/** A stack of items, matching the Lua `{ id = ..., count = ... }` table. */
class ItemStack(var id: String, var count: Int) {
    fun copyOf(): ItemStack = ItemStack(id, count)
    override fun toString(): String = "$id x$count"
}

/**
 * 1-based inventory, deliberately mirroring the Lua slot numbering so UI code
 * reads the same after the port (`inv[1]` is the first hotbar slot).
 */
class Inventory(val capacity: Int = Cfg.maxSlots) {
    private val slots = arrayOfNulls<ItemStack>(capacity + 1)
    var hot: Int = 1

    operator fun get(index: Int): ItemStack? =
        if (index in 1..capacity) slots[index] else null

    operator fun set(index: Int, value: ItemStack?) {
        if (index in 1..capacity) slots[index] = value
    }

    fun clear() {
        for (i in 0..capacity) slots[i] = null
    }
}

/** A recorded world modification, replayed onto freshly generated chunks. */
class WorldEdit(val x: Int, val y: Int, val bg: Boolean, val type: String?)

/** Key for [WorldEdit], including the layer flag. */
data class EditKey(val x: Int, val y: Int, val bg: Boolean)

class Player : Damageable {
    override var x = 0.0
    override var y = 0.0
    override var w = 32.0
    override var h = 32.0
    override var vx = 0.0
    override var vy = 0.0
    override var onGround = false
    var speed = 198.0
    var jump = 445.0
    var grav = 1280.0
    override var health = 100
    var maxHealth = 100
    override var hurt = 0.0
    var fallSpeed = 0.0
    var hunger = 100.0
    var maxHunger = 100.0
    val inv = Inventory()

    /** Worn armor, 1..4 in slot order: head, chest, legs, feet. */
    val armor = arrayOfNulls<ItemStack>(5)
    var facing = 1
    var spawnX = 0.0
    var spawnY = 0.0
    var climbing = false
    var flying = false
    var lastJump: Double? = null

    val centerX get() = x + w / 2
    val centerY get() = y + h / 2
}

/** Mobs. `kind` is one of slime / bat / zombie / blood. */
class Enemy(
    var id: Int,
    var kind: String,
    override var x: Double,
    override var y: Double,
) : Damageable {
    override var w = 28.0
    override var h = 26.0
    override var vx = 0.0
    override var vy = 0.0
    override var health = 18
    var max = 18
    var dmg = 5
    var speed = 50.0
    var atkCd = 0.0
    override var hurt = 0.0
    var flying = false
    override var onGround = false

    /** Server-side attack cooldown used by the headless world simulation. */
    var hurtTimer = 0.0

    val centerX get() = x + w / 2
    val centerY get() = y + h / 2
}

class Drop(
    var x: Double,
    var y: Double,
    var id: String,
    var count: Int,
    var life: Double,
    var bob: Double,
) {
    var vx = 0.0
    var vy = 0.0
}

class Particle(
    var x: Double,
    var y: Double,
    var vx: Double,
    var vy: Double,
    var life: Double,
    var max: Double,
    var color: FloatArray,
    var size: Double,
)

class CombatFloat(
    var x: Double,
    var y: Double,
    var text: String,
    var color: FloatArray,
    var life: Double = 1.15,
    var max: Double = 1.15,
) {
    var vy = -42.0
}

/** Camera position in world pixels. */
class Point2(var x: Double = 0.0, var y: Double = 0.0)
