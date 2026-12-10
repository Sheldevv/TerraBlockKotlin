package terrablock.core.data

/** Floating-point colour in 0..1 range (graphics library agnostic). */
data class Rgb(val r: Float, val g: Float, val b: Float, val a: Float = 1f) {
    /** Multiplies RGB by [k], keeping alpha. Used for shading in the renderer. */
    fun scale(k: Float = 1f): Rgb = Rgb(r * k, g * k, b * k, a)
}

/** Definition of a placeable tile. Mirrors the Lua `defs[id]` table. */
class BlockDef(
    val id: String,
    val color: Rgb,
    val hard: Double,
    val tool: String = "any",
    val drop: String? = null,
    val solid: Boolean = false,
    val cat: String? = null,
    val interact: String? = null,
    val falls: Boolean = false,
    val liquid: Boolean = false,
    val climb: Boolean = false,
    val platform: Boolean = false,
    val light: Boolean = false,
    val alpha: Float? = null,
    /**
     * Sprite key under `assets/blocks/`. Defaults to the block id, and several
     * blocks may name the same key so one PNG covers a whole family.
     */
    val texture: String? = null,
    /** Placeholder shape drawn with raylib when no sprite exists (`wire`, `lever`, `button`, `gate`, `lamp`, `box`). */
    val shape: String? = null,
    /** A conductor: wires of any width join into one net. */
    val wire: Boolean = false,
    /** A component wires attach to, so a wire run visibly ends on it. */
    val wireable: Boolean = false,
    /**
     * Wrench behaviour, chosen per block so a mod block gets the same tools
     * for free: `bits` (1/4/8/16/32), `rotate` (output side), `platform`
     * (top/middle/bottom) or `menu` (open [menu]). Null means "nothing to
     * configure" and the wrench just inspects.
     */
    val configure: String? = null,
    /** Client screen opened by `configure = "menu"`; see `ClientHooks.menus`. */
    val menu: String? = null,
    /** Keeps legacy width aliases out of the inventory and the recipe list. */
    val hidden: Boolean = false,
)

/** An item that exists only in inventory space (bars, food, …). */
class ItemDef(val id: String, val color: Rgb, val name: String)

/** A tool definition; `type` drives mining speed and combat behaviour. */
class ToolDef(
    val id: String,
    val name: String,
    val power: Double,
    val speed: Double,
    val type: String,
    val color: Rgb,
    val dmg: Int,
)

/** Health/food restored by eating one unit. */
class Consumable(val hp: Int, val hunger: Int)

object Defs {

    val blocks: LinkedHashMap<String, BlockDef> = LinkedHashMap()
    val tools: LinkedHashMap<String, ToolDef> = LinkedHashMap()
    val items: LinkedHashMap<String, ItemDef> = LinkedHashMap()
    val consumables: LinkedHashMap<String, Consumable> = LinkedHashMap()

    /** Tiles the player and other entities pass through. */
    val nonCollide: MutableSet<String> = linkedSetOf(
        "Log", "BirchLog", "Leaves", "PineLeaves", "Water", "CaveBlock",
        "Torch", "Cactus", "Mushroom", "Platform", "Ladder", "Door", "Rope",
    )

    private fun block(
        id: String, r: Float, g: Float, b: Float, hard: Double,
        tool: String = "any", drop: String? = null, solid: Boolean = false,
        cat: String? = null, interact: String? = null, falls: Boolean = false,
        liquid: Boolean = false, climb: Boolean = false, platform: Boolean = false,
        light: Boolean = false, alpha: Float? = null,
        texture: String? = null, shape: String? = null,
        wire: Boolean = false, wireable: Boolean = false,
        configure: String? = null, menu: String? = null, hidden: Boolean = false,
    ) {
        blocks[id] = BlockDef(
            id = id, color = Rgb(r, g, b), hard = hard, tool = tool, drop = drop,
            solid = solid, cat = cat, interact = interact, falls = falls,
            liquid = liquid, climb = climb, platform = platform, light = light,
            alpha = alpha, texture = texture, shape = shape,
            wire = wire, wireable = wireable, configure = configure, menu = menu,
            hidden = hidden,
        )
    }

    private fun tool(
        id: String, name: String, power: Double, speed: Double, type: String,
        r: Float, g: Float, b: Float, dmg: Int
    ) {
        tools[id] = ToolDef(id, name, power, speed, type, Rgb(r, g, b), dmg)
    }

    private fun item(id: String, r: Float, g: Float, b: Float, name: String) {
        items[id] = ItemDef(id, Rgb(r, g, b), name)
    }

    init {
        seedBlocks()
        seedTools()
        seedItems()
    }

    private fun seedBlocks() {
        // ---------- natural ----------
        block("Grass", .34f, .70f, .26f, 0.55, "any", "Dirt", true, "nature")
        block("Dirt", .54f, .36f, .20f, 0.45, "any", "Dirt", true, "nature")
        block("Stone", .52f, .52f, .55f, 1.40, "pickaxe", "Stone", true, "stone")
        block("DeepStone", .38f, .38f, .42f, 2.00, "pickaxe", "Stone", true, "stone")
        block("Log", .44f, .27f, .12f, 0.95, "axe", "Log", false, "wood")
        block("Leaves", .20f, .52f, .18f, 0.15, "any", "Leaves", false, "nature")
        block("PineLeaves", .12f, .40f, .22f, 0.15, "any", "Leaves", false, "nature")
        block("Gold", .94f, .76f, .14f, 2.10, "pickaxe", "Gold", true, "ore")
        block("Iron", .72f, .58f, .48f, 1.70, "pickaxe", "Iron", true, "ore")
        block("Copper", .78f, .48f, .28f, 1.50, "pickaxe", "Copper", true, "ore")
        block("Redstone", .82f, .14f, .14f, 1.70, "pickaxe", "Redstone", true, "ore")
        block("Coal", .16f, .16f, .18f, 1.50, "pickaxe", "Coal", true, "ore")
        block("Sand", .88f, .80f, .42f, 0.35, "any", "Sand", true, "nature", falls = true)
        block("Sandstone", .78f, .68f, .40f, 1.00, "pickaxe", "Sandstone", true, "stone")
        block("Glass", .68f, .84f, .94f, 0.25, "any", "Glass", true, "crafted", alpha = 0.50f)
        block(
            "Water", .18f, .42f, .82f, 0.0, "any", null, false, "nature",
            liquid = true, alpha = 0.50f
        )
        block("Ice", .70f, .85f, .95f, 0.40, "any", "Ice", true, "nature", alpha = 0.70f)
        block("Tnt", .82f, .18f, .14f, 0.70, "any", "Tnt", true, "crafted")
        block("Planks", .70f, .52f, .28f, 0.75, "axe", "Planks", true, "wood")
        block("PinePlanks", .55f, .42f, .28f, 0.80, "axe", "PinePlanks", true, "wood")
        block("CaveBlock", .02f, .02f, .03f, 0.0, "any", null, false)
        block(
            "Workbench", .58f, .40f, .20f, 0.90, "axe", "Workbench", true, "station",
            interact = "workbench"
        )
        block(
            "Furnace", .40f, .40f, .44f, 1.20, "pickaxe", "Furnace", true, "station",
            interact = "furnace"
        )
        block("Torch", .94f, .74f, .22f, 0.08, "any", "Torch", false, "crafted", light = true)
        block("Brick", .62f, .32f, .22f, 1.30, "pickaxe", "Brick", true, "stone")
        block("Cobble", .48f, .48f, .50f, 1.20, "pickaxe", "Cobble", true, "stone")
        block("Clay", .68f, .52f, .40f, 0.50, "any", "Clay", true, "nature")
        block("Snow", .92f, .94f, .98f, 0.20, "any", "Snow", true, "nature")
        block("Cactus", .25f, .62f, .28f, 0.40, "any", "Cactus", false, "nature")
        block("Mushroom", .85f, .30f, .28f, 0.05, "any", "Mushroom", false, "nature")
        block("Crystal", .55f, .35f, .90f, 2.40, "pickaxe", "Crystal", true, "ore")
        block(
            "Platform", .60f, .45f, .25f, 0.50, "axe", "Platform", false, "wood",
            platform = true, configure = "platform",
        )
        block(
            "Chest", .65f, .42f, .15f, 0.80, "axe", "Chest", true, "station",
            interact = "chest"
        )
        block("Ladder", .55f, .38f, .18f, 0.40, "axe", "Ladder", false, "wood", climb = true)
        block("Door", .50f, .32f, .14f, 0.70, "axe", "Door", false, "wood", interact = "door")
        block("Bookshelf", .48f, .32f, .18f, 0.70, "axe", "Bookshelf", true, "wood")
        block(
            "Anvil", .35f, .35f, .38f, 1.80, "pickaxe", "Anvil", true, "station",
            interact = "anvil"
        )
        block("Rope", .70f, .60f, .35f, 0.10, "any", "Rope", false, "crafted", climb = true)
        block("Bed", .75f, .25f, .30f, 0.60, "axe", "Bed", true, "station", interact = "bed")
        block("Gravel", .55f, .52f, .48f, 0.40, "any", "Gravel", true, "nature", falls = true)
        block("BirchLog", .72f, .68f, .58f, 0.95, "axe", "BirchLog", false, "wood")
        block("BirchPlanks", .80f, .72f, .55f, 0.80, "axe", "BirchPlanks", true, "wood")

        // ---------- logic ----------
        // One block per role. The bit width is a property of the placed tile and
        // is set with a wrench, so every width shares an id, a sprite, a recipe
        // and a slot in the inventory.
        block(
            "Wire", .6f, .2f, .2f, 0.5, "any", "Wire", false, "logic",
            texture = "Wire", shape = "wire", wire = true, configure = "bits",
        )
        for (gate in listOf("AND", "OR", "XOR", "NOT", "NAND", "NOR")) {
            block(
                "${gate}Gate", .4f, .7f, .9f, 0.5, "any", "${gate}Gate", false, "logic",
                interact = "logic", shape = "gate", wireable = true, configure = "rotate",
            )
        }
        block(
            "Lamp", .95f, .85f, .35f, 0.40, "any", "Lamp", false, "logic",
            interact = "logic", shape = "lamp", wireable = true, configure = "rotate",
        )
        block(
            "AnalogLamp", .95f, .60f, .30f, 0.40, "any", "AnalogLamp", false, "logic",
            interact = "logic", shape = "lamp", wireable = true, configure = "rotate",
        )
        block(
            "CircuitBoard16", .28f, .48f, .28f, 1.50, "axe", "CircuitBoard16", true,
            "logic", interact = "circuitboard", wireable = true, configure = "menu",
            menu = "board",
        )
        block(
            "CircuitBoard32", .24f, .42f, .24f, 2.00, "axe", "CircuitBoard32", true,
            "logic", interact = "circuitboard", wireable = true, configure = "menu",
            menu = "board",
        )
        block(
            "CircuitBoard64", .20f, .36f, .20f, 2.50, "axe", "CircuitBoard64", true,
            "logic", interact = "circuitboard", wireable = true, configure = "menu",
            menu = "board",
        )

        block(
            "Lever", .50f, .50f, .50f, 0.5, "any", "Lever", false, "logic",
            interact = "logic", texture = "Lever", shape = "lever",
            wireable = true, configure = "bits",
        )
        block(
            "Button", .50f, .50f, .50f, 0.5, "any", "Button", false, "logic",
            interact = "logic", texture = "Button", shape = "button",
            wireable = true, configure = "bits",
        )
        block(
            "ProgrammableCircuit", .14f, .22f, .36f, 1.60, "axe", "ProgrammableCircuit",
            true, "logic", interact = "programmable", wireable = true,
            configure = "menu", menu = "program",
        )
        block(
            "Display", .08f, .10f, .14f, 0.80, "any", "Display", true, "logic",
            interact = "logic", wireable = true, configure = "rotate",
        )

        // Legacy width ids from older worlds and schematics. Same art and the
        // same behaviour, but hidden: the width lives on the placed tile now.
        for (w in intArrayOf(4, 8, 16, 32)) {
            block(
                "Wire$w", .6f, .2f, .2f, 0.5, "any", "Wire", false, "logic",
                texture = "Wire", shape = "wire", wire = true, configure = "bits",
                hidden = true,
            )
            block(
                "Lever$w", .50f, .50f, .50f, 0.5, "any", "Lever", false, "logic",
                interact = "logic", texture = "Lever", shape = "lever",
                wireable = true, configure = "bits", hidden = true,
            )
            block(
                "Button$w", .50f, .50f, .50f, 0.5, "any", "Button", false, "logic",
                interact = "logic", texture = "Button", shape = "button",
                wireable = true, configure = "bits", hidden = true,
            )
        }
    }

    private fun seedTools() {
        tool("WoodPickaxe", "Wood Pickaxe", 1.0, 1.00, "pickaxe", .55f, .38f, .18f, 2)
        tool("StonePickaxe", "Stone Pickaxe", 1.5, 1.30, "pickaxe", .55f, .55f, .58f, 3)
        tool("IronPickaxe", "Iron Pickaxe", 2.2, 1.60, "pickaxe", .72f, .58f, .48f, 4)
        tool("GoldPickaxe", "Gold Pickaxe", 2.6, 1.90, "pickaxe", .94f, .76f, .14f, 4)
        tool("CrystalPick", "Crystal Pick", 3.2, 2.20, "pickaxe", .55f, .35f, .90f, 5)
        tool("WoodAxe", "Wood Axe", 1.0, 1.10, "axe", .55f, .38f, .18f, 3)
        tool("StoneAxe", "Stone Axe", 1.5, 1.35, "axe", .55f, .55f, .58f, 4)
        tool("IronAxe", "Iron Axe", 2.1, 1.55, "axe", .72f, .58f, .48f, 5)
        tool("WoodSword", "Wood Sword", 1.0, 1.00, "sword", .55f, .38f, .18f, 8)
        tool("StoneSword", "Stone Sword", 1.0, 1.00, "sword", .55f, .55f, .58f, 12)
        tool("IronSword", "Iron Sword", 1.0, 1.00, "sword", .72f, .58f, .48f, 16)
        tool("GoldSword", "Gold Sword", 1.0, 1.00, "sword", .94f, .76f, .14f, 14)
        tool("CrystalSword", "Crystal Sword", 1.0, 1.00, "sword", .55f, .35f, .90f, 22)
        tool("WoodHammer", "Wood Hammer", 1.0, 0.90, "hammer", .55f, .38f, .18f, 5)
        tool("StoneHammer", "Stone Hammer", 1.4, 1.05, "hammer", .55f, .55f, .58f, 7)
        tool("Wrench", "Wrench", 1.0, 1.00, "wrench", .75f, .75f, .80f, 2)
    }

    private fun seedItems() {
        item("IronBar", .75f, .75f, .80f, "Iron Bar")
        item("CopperBar", .85f, .55f, .30f, "Copper Bar")
        item("GoldBar", .95f, .82f, .25f, "Gold Bar")
        item("Gel", .40f, .85f, .45f, "Gel")
        item("String", .90f, .90f, .85f, "String")
        item("Paper", .92f, .90f, .82f, "Paper")
        item("Book", .45f, .30f, .55f, "Book")
        item("CookedMushroom", .70f, .45f, .25f, "Cooked Mushroom")
        item("Apple", .85f, .20f, .18f, "Apple")

        consumables["Mushroom"] = Consumable(10, 12)
        consumables["CookedMushroom"] = Consumable(25, 40)
        consumables["Apple"] = Consumable(15, 20)
        consumables["Gel"] = Consumable(5, 4)
    }
}
