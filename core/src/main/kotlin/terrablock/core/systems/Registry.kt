package terrablock.core.systems

import terrablock.core.S
import terrablock.core.model.Block

/** A block behaviour hook set, matching the original `behaviors` table. */
class Behavior(
    val onTick: ((Block) -> Unit)? = null,
    val onPlace: ((Block) -> Unit)? = null,
    val onBreak: ((Block) -> Unit)? = null,
    val onUse: ((Block) -> Unit)? = null,
)

/**
 * Central registry for tags, interactions, block behaviours and language.
 *
 * Mods and data packs extend the game here rather than patching hardcoded
 * string checks, which keeps the codebase maintainable.
 */
object Registry {

    val itemTags = LinkedHashMap<String, MutableMap<String, Boolean>>()
    val tagItems = LinkedHashMap<String, MutableList<String>>()
    val interactions = HashMap<String, (Block) -> Boolean>()
    val behaviors = HashMap<String, Behavior>()
    val lang = S.lang

    // ---------------------------------------------------------------- tags --
    fun tagItem(id: String, vararg tags: String) {
        val set = itemTags.getOrPut(id) { LinkedHashMap() }
        for (tag in tags) {
            set[tag] = true
            val list = tagItems.getOrPut(tag) { ArrayList() }
            if (!list.contains(id)) list += id
        }
    }

    fun hasTag(id: String, tag: String): Boolean = itemTags[id]?.get(tag) == true

    fun itemsWithTag(tag: String): List<String> = tagItems[tag] ?: emptyList()

    // -------------------------------------------------------- interactions --
    fun registerInteraction(blockType: String, handler: (Block) -> Boolean) {
        interactions[blockType] = handler
    }

    fun runInteraction(blockType: String, block: Block): Boolean =
        interactions[blockType]?.invoke(block) ?: false

    fun hasInteraction(blockType: String): Boolean = interactions.containsKey(blockType)

    /** True when the block can be used: a built-in interact, a scripted one or a hook. */
    fun isUsable(blockType: String): Boolean =
        interactions.containsKey(blockType) || behaviors[blockType]?.onUse != null ||
            S.blockDefs[blockType]?.interact != null

    // ---------------------------------------------------------- behaviours --
    fun registerBehavior(blockType: String, spec: Behavior) {
        behaviors[blockType] = spec
    }

    fun getBehavior(blockType: String): Behavior? = behaviors[blockType]

    /** Runs every registered per-tick hook once; a no-op with no mods loaded. */
    fun tickBehaviors() {
        if (behaviors.isEmpty()) return
        for (b in S.blocks.values) {
            val behavior = behaviors[b.type] ?: continue
            behavior.onTick?.invoke(b)
        }
    }

    // ----------------------------------------------------------- language --
    fun setLang(id: String, value: String) {
        lang[id] = value
    }

    fun getLang(id: String): String? = lang[id]

    /** Seeds the vanilla tags after all content has loaded. */
    fun seedVanilla() {
        for (id in S.blockDefs.keys.toList()) {
            if (id.endsWith("Log")) tagItem(id, "log")
            if (id.endsWith("Planks")) tagItem(id, "planks")
            if (id.endsWith("Leaves")) tagItem(id, "leaves")
        }
        tagItem("Stone", "stone")
        tagItem("Cobble", "stone")
        tagItem("DeepStone", "stone")
        tagItem("Coal", "ore", "fuel")
        tagItem("Iron", "ore")
        tagItem("Copper", "ore")
        tagItem("Gold", "ore")
        tagItem("Redstone", "ore")
        tagItem("Crystal", "ore")
        tagItem("Planks", "fuel")
        tagItem("PinePlanks", "fuel")
        tagItem("BirchPlanks", "fuel")
        tagItem("Torch", "light")
    }
}
