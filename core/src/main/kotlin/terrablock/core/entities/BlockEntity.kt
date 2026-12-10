package terrablock.core.entities

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.data.SmeltRecipe
import terrablock.core.model.ItemStack
import terrablock.core.systems.Ticks

/** State attached to a tile position (chest contents, furnace progress, …). */
class BlockEntity(val type: String, val x: Int, val y: Int) {
    /** Chest contents, 1-based like inventories. */
    var slots: Array<ItemStack?>? = null

    // Furnace
    var input: ItemStack? = null
    var fuel: ItemStack? = null
    var output: ItemStack? = null
    var progress = 0
    var fuelTime = 0
    var maxFuelTime = 0

    /** Water level: 8 = source, 1..7 = flowing. */
    var level = 8

    /** Platform surface: top / middle / bottom. */
    var position = "top"

    /** Virtual entities are not tied to a physical block. */
    var virtual = false
}

object BlockEntities {

    private val entities = HashMap<Long, BlockEntity>()

    fun all(): Map<Long, BlockEntity> = entities

    fun clear() = entities.clear()

    fun get(x: Int, y: Int): BlockEntity? = entities[S.key(x, y)]

    fun set(x: Int, y: Int, ent: BlockEntity) {
        entities[S.key(x, y)] = ent
    }

    fun destroy(x: Int, y: Int) {
        entities.remove(S.key(x, y))
    }

    fun create(x: Int, y: Int, btype: String): BlockEntity {
        val k = S.key(x, y)
        entities[k]?.let { return it }
        val ent = BlockEntity(btype, x, y)
        when (btype) {
            "Chest" -> ent.slots = arrayOfNulls(21)
            "Furnace" -> {
                ent.input = null
                ent.fuel = null
                ent.output = null
                ent.progress = 0
                ent.fuelTime = 0
                ent.maxFuelTime = 0
            }
            "Water" -> ent.level = 8
            "Platform" -> ent.position = "top"
        }
        entities[k] = ent
        return ent
    }

    // --------------------------------------------------------- platforms --
    private val platformOffsets = mapOf(
        "top" to 0,
        "middle" to 12,
        "bottom" to Cfg.GRID - 8,
    )

    fun platformOffset(position: String?): Int = platformOffsets[position ?: "top"] ?: 0

    // ----------------------------------------------------------- furnaces --
    private val fuelTicks = mapOf(
        "Coal" to 1600,
        "Log" to 300,
        "BirchLog" to 300,
        "Planks" to 300,
        "PinePlanks" to 300,
        "BirchPlanks" to 300,
        "Torch" to 100,
    )

    const val SMELT_TICKS = 200

    private fun findRecipe(inputId: String): SmeltRecipe? =
        S.smeltRecipes.firstOrNull { it.inId == inputId }

    /** Runs once per game tick (20 TPS); registered from the static initialiser. */
    fun tickFurnaces() {
        for (ent in entities.values.toList()) {
            if (ent.type != "Furnace") continue

            val stale = !ent.virtual && run {
                val b = S.blocks[S.key(ent.x, ent.y)]
                b == null || b.type != "Furnace"
            }
            if (stale) {
                entities.remove(S.key(ent.x, ent.y))
                continue
            }

            val input = ent.input
            val rec = if (input != null) findRecipe(input.id) else null
            val canSmelt = rec != null && run {
                val out = ent.output
                out == null || (out.id == rec!!.outId &&
                    out.count + rec.outN <= S.maxStack(rec.outId))
            }

            if (ent.fuelTime <= 0 && canSmelt && ent.fuel != null) {
                val ticks = fuelTicks[ent.fuel!!.id] ?: 0
                if (ticks > 0) {
                    ent.maxFuelTime = ticks
                    ent.fuelTime = ticks
                    val fuel = ent.fuel!!
                    fuel.count -= 1
                    if (fuel.count <= 0) ent.fuel = null
                }
            }

            if (ent.fuelTime > 0 && canSmelt) {
                ent.fuelTime -= 1
                ent.progress += 1
                if (ent.progress >= SMELT_TICKS) {
                    ent.progress = 0
                    val inp = ent.input!!
                    inp.count -= 1
                    if (inp.count <= 0) ent.input = null
                    val out = ent.output
                    if (out != null) {
                        out.count += rec!!.outN
                    } else {
                        ent.output = ItemStack(rec!!.outId, rec.outN)
                    }
                }
            } else {
                ent.progress = Math.max(0, ent.progress - 2)
            }
        }
    }

    init {
        Ticks.register(::tickFurnaces)
    }

    /** Convenience accessor used by the UI: chest slots for a position. */
    fun chestSlots(x: Int, y: Int): Array<ItemStack?> {
        val ent = get(x, y) ?: create(x, y, "Chest")
        if (ent.slots == null) ent.slots = arrayOfNulls(21)
        return ent.slots!!
    }
}
