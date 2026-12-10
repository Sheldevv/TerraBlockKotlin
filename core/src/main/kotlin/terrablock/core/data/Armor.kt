package terrablock.core.data

/**
 * One wearable piece. [slot] is one of [Armor.HEAD], [Armor.CHEST], [Armor.LEGS]
 * or [Armor.FEET]; [defense] is the flat number the damage formula reads.
 *
 * Inspired by Minecraft (four slots, a set per material) and Terraria (armor
 * has no durability, and a complete set gives a small bonus).
 */
class ArmorDef(
    val id: String,
    val name: String,
    val slot: String,
    val defense: Int,
    val color: Rgb,
    val set: String,
)

/** The armor catalog: five tiers of four pieces plus the slot helpers. */
object Armor {

    const val HEAD = "head"
    const val CHEST = "chest"
    const val LEGS = "legs"
    const val FEET = "feet"

    /** Slot order as stored on the player (index 0 is the head). */
    val slots: List<String> = listOf(HEAD, CHEST, LEGS, FEET)

    val defs: LinkedHashMap<String, ArmorDef> = LinkedHashMap()

    /** Full-set bonus, added once all four pieces come from the same material. */
    const val SET_BONUS = 2

    private fun piece(
        tier: String, slot: String, defense: Int, r: Float, g: Float, b: Float,
    ) {
        val id = tier + when (slot) {
            HEAD -> "Helmet"
            CHEST -> "Chestplate"
            LEGS -> "Leggings"
            else -> "Boots"
        }
        val noun = when (slot) {
            HEAD -> "Helmet"
            CHEST -> "Chestplate"
            LEGS -> "Leggings"
            else -> "Boots"
        }
        defs[id] = ArmorDef(id, "$tier $noun", slot, defense, Rgb(r, g, b), tier)
    }

    private fun set(tier: String, head: Int, chest: Int, legs: Int, feet: Int, r: Float, g: Float, b: Float) {
        piece(tier, HEAD, head, r, g, b)
        piece(tier, CHEST, chest, r, g, b)
        piece(tier, LEGS, legs, r, g, b)
        piece(tier, FEET, feet, r, g, b)
    }

    init {
        set("Cloth", 1, 2, 1, 1, .82f, .78f, .66f)
        set("Copper", 2, 3, 2, 1, .85f, .55f, .30f)
        set("Iron", 3, 5, 4, 2, .75f, .75f, .80f)
        set("Gold", 4, 6, 5, 3, .95f, .82f, .25f)
        set("Crystal", 5, 8, 6, 4, .55f, .35f, .90f)
    }

    fun of(id: String?): ArmorDef? = if (id == null) null else defs[id]

    fun isArmor(id: String?): Boolean = id != null && defs.containsKey(id)

    /** 1-based slot index for a slot name, or 0 when the name is unknown. */
    fun slotIndex(slot: String): Int = slots.indexOf(slot) + 1

    /** Slot name for a 1-based index. */
    fun slotName(index: Int): String = slots[(index - 1).coerceIn(0, slots.size - 1)]

    /** Short hint drawn inside an empty armor slot. */
    fun slotLetter(slot: String): String = when (slot) {
        HEAD -> "H"
        CHEST -> "C"
        LEGS -> "L"
        else -> "B"
    }

    fun fits(slot: String, id: String?): Boolean {
        val def = of(id) ?: return false
        return def.slot == slot
    }
}
