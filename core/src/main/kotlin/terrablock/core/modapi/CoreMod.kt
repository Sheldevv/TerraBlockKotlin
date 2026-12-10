package terrablock.core.modapi

import terrablock.core.data.BlockDef
import terrablock.core.data.Consumable
import terrablock.core.data.Ingredient
import terrablock.core.data.ItemDef
import terrablock.core.data.Recipe
import terrablock.core.data.Rgb
import terrablock.core.data.SmeltRecipe
import terrablock.core.data.ToolDef
import terrablock.core.S
import terrablock.core.data.Defs
import terrablock.core.model.Block
import terrablock.core.systems.Behavior
import terrablock.core.systems.Registry

/** Block hooks a mod can attach; the vanilla loop calls them. */
typealias BlockHooks = Behavior

/**
 * A core mod: everything that changes the shared game — blocks, items, tools,
 * recipes, behaviours, wrench modes and logic flags.
 *
 * Implementations live in `mods/<name>.jar` and are discovered with Java's
 * `ServiceLoader` (list the class in `META-INF/services/terrablock.core.modapi.CoreMod`),
 * so a mod jar is a plain Java/Kotlin library project with no build tricks.
 * Nothing is sandboxed: the jar runs with the game's privileges, like a
 * Minecraft coremod.
 */
interface CoreMod {

    /** Stable id used in logs and `ModsUi`; also the prefix convention for ids. */
    val id: String

    val name: String get() = id
    val version: String get() = "1.0"

    /** Before data packs are applied: the place to override vanilla ids. */
    fun onPreInit(registry: ModRegistry) {}

    /** After vanilla content, packs and lower-priority mods: add or replace. */
    fun onInit(registry: ModRegistry) {}

    /** Every fixed tick (20/s), after vanilla systems. */
    fun onTick() {}
}

/**
 * The registration surface handed to a mod.
 *
 * Every call writes the same tables the JSON packs write, so a mod block and a
 * pack block are indistinguishable afterwards — which is what makes the wrench
 * (`configure`), the wire renderer (`wireable`) and the inventory work for both
 * without a special case.
 */
class ModRegistry(val modId: String) {

    private val idPattern = Regex("^[A-Za-z][A-Za-z0-9_]{0,31}$")

    /** Registers or replaces a block. Returns false when the id is not legal. */
    fun block(def: BlockDef): Boolean {
        if (!idPattern.matches(def.id)) {
            log("invalid block id '${def.id}'")
            return false
        }
        val replaced = Defs.blocks.containsKey(def.id)
        Defs.blocks[def.id] = def
        if (replaced) log("replaced block ${def.id}")
        return true
    }

    fun item(id: String, color: Rgb, name: String = id, consumable: Consumable? = null): Boolean {
        if (!idPattern.matches(id)) return false
        Defs.items[id] = ItemDef(id, color, name)
        consumable?.let { Defs.consumables[id] = it }
        return true
    }

    fun tool(def: ToolDef): Boolean {
        if (!idPattern.matches(def.id)) return false
        Defs.tools[def.id] = def
        return true
    }

    fun recipe(
        name: String,
        ingredients: List<Pair<String, Int>>,
        resultId: String,
        count: Int = 1,
        cat: String = "misc",
        station: String = "workbench",
    ): Boolean {
        if (!idPattern.matches(resultId)) return false
        val list = ingredients.mapNotNull { (id, n) ->
            if (id.isBlank() || n <= 0) null else Ingredient(id, n)
        }
        if (list.isEmpty()) return false
        S.recipes += Recipe(cat, station, name, list, resultId, count)
        return true
    }

    fun smelt(inId: String, outId: String, outCount: Int = 1, fuel: Int = 1) {
        S.smeltRecipes += SmeltRecipe(inId, outId, outCount, fuel)
    }

    fun tag(id: String, vararg tags: String) = Registry.tagItem(id, *tags)

    fun lang(id: String, value: String) = Registry.setLang(id, value)

    /** Replaces a sprite by logical id. The file must be on disk (ship it next to the jar). */
    fun texture(id: String, path: String) {
        S.textureOverrides[id] = path
    }

    fun behavior(type: String, hooks: BlockHooks) = Registry.registerBehavior(type, hooks)

    fun interaction(type: String, handler: (Block) -> Boolean) =
        Registry.registerInteraction(type, handler)

    /**
     * Gives an existing block (vanilla or another mod's) a wrench mode, so a
     * mod can make, say, every lamp rotate without owning its definition.
     */
    fun configure(type: String, mode: String, menu: String? = null): Boolean {
        val def = Defs.blocks[type] ?: return false
        val next = BlockDef(
            id = def.id, color = def.color, hard = def.hard, tool = def.tool,
            drop = def.drop, solid = def.solid, cat = def.cat, interact = def.interact,
            falls = def.falls, liquid = def.liquid, climb = def.climb,
            platform = def.platform, light = def.light, alpha = def.alpha,
            texture = def.texture, shape = def.shape, wire = def.wire,
            wireable = def.wireable, configure = mode, menu = menu ?: def.menu,
            hidden = def.hidden,
        )
        Defs.blocks[type] = next
        return true
    }

    /** Marks a block as a conductor or as an attachment point for wires. */
    fun wireable(type: String, wire: Boolean = false): Boolean {
        val def = Defs.blocks[type] ?: return false
        Defs.blocks[type] = BlockDef(
            id = def.id, color = def.color, hard = def.hard, tool = def.tool,
            drop = def.drop, solid = def.solid, cat = def.cat, interact = def.interact,
            falls = def.falls, liquid = def.liquid, climb = def.climb,
            platform = def.platform, light = def.light, alpha = def.alpha,
            texture = def.texture, shape = def.shape, wire = wire || def.wire,
            wireable = true, configure = def.configure, menu = def.menu,
            hidden = def.hidden,
        )
        return true
    }

    fun log(message: String) = println("[mod:$modId] $message")
}
