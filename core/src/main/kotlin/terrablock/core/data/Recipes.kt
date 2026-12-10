package terrablock.core.data

/** One ingredient requirement: item id plus how many are consumed. */
data class Ingredient(val id: String, val count: Int)

/** A recipe row shown in the crafting tab. */
class Recipe(
    val cat: String,
    val station: String,
    val name: String,
    val ingredients: List<Ingredient>,
    val resultId: String,
    val resultCount: Int,
)

/** A furnace conversion. */
class SmeltRecipe(val inId: String, val outId: String, val outN: Int, val fuel: Int)

class CraftCategory(val id: String, val name: String)

object Recipes {

    val craftCategories: MutableList<CraftCategory> = mutableListOf(
        CraftCategory("basic", "Basic"),
        CraftCategory("tools", "Tools"),
        CraftCategory("weapons", "Weapons"),
        CraftCategory("armor", "Armor"),
        CraftCategory("blocks", "Blocks"),
        CraftCategory("stations", "Stations"),
        CraftCategory("logic", "Logic"),
        CraftCategory("misc", "Misc"),
    )

    val recipes: MutableList<Recipe> = mutableListOf()

    val smeltRecipes: MutableList<SmeltRecipe> = mutableListOf(
        SmeltRecipe("Sand", "Glass", 1, 1),
        SmeltRecipe("Iron", "IronBar", 1, 2),
        SmeltRecipe("Copper", "CopperBar", 1, 2),
        SmeltRecipe("Gold", "GoldBar", 1, 3),
        SmeltRecipe("Clay", "Brick", 1, 1),
        SmeltRecipe("Cobble", "Stone", 1, 1),
        SmeltRecipe("Log", "Coal", 1, 1),
        SmeltRecipe("Mushroom", "CookedMushroom", 1, 1),
    )

    private fun r(
        cat: String,
        station: String,
        name: String,
        ingredients: List<Pair<String, Int>>,
        out: String,
        count: Int,
    ) {
        recipes += Recipe(
            cat, station, name,
            ingredients.map { Ingredient(it.first, it.second) },
            out, count,
        )
    }

    init {
        // ------------------------------------------------------------- basic --
        r("basic", "hand", "Planks", listOf("Log" to 1), "Planks", 4)
        r("basic", "hand", "Pine Planks", listOf("Log" to 1), "PinePlanks", 4)
        r("basic", "hand", "Torch", listOf("Coal" to 1, "Log" to 1), "Torch", 4)
        r("basic", "hand", "Workbench", listOf("Planks" to 8), "Workbench", 1)
        r("basic", "hand", "Platform", listOf("Planks" to 1), "Platform", 2)
        r("basic", "hand", "Ladder", listOf("Planks" to 2), "Ladder", 2)
        r("basic", "hand", "Rope", listOf("String" to 3), "Rope", 3)
        r("basic", "hand", "Gel Torch", listOf("Gel" to 1, "Torch" to 1), "Torch", 3)
        r("basic", "workbench", "Bed", listOf("Planks" to 6, "String" to 2), "Bed", 1)
        r("basic", "hand", "Birch Planks", listOf("BirchLog" to 1), "BirchPlanks", 4)

        // ------------------------------------------------------------- tools --
        r("tools", "workbench", "Wood Pickaxe", listOf("Planks" to 6, "Log" to 2), "WoodPickaxe", 1)
        r("tools", "workbench", "Stone Pickaxe", listOf("Stone" to 8, "Log" to 2), "StonePickaxe", 1)
        r("tools", "workbench", "Iron Pickaxe", listOf("IronBar" to 8, "Log" to 2), "IronPickaxe", 1)
        r("tools", "workbench", "Gold Pickaxe", listOf("GoldBar" to 8, "Log" to 2), "GoldPickaxe", 1)
        r("tools", "workbench", "Crystal Pick", listOf("Crystal" to 10, "IronBar" to 4), "CrystalPick", 1)
        r("tools", "workbench", "Wood Axe", listOf("Planks" to 5, "Log" to 2), "WoodAxe", 1)
        r("tools", "workbench", "Stone Axe", listOf("Stone" to 6, "Log" to 2), "StoneAxe", 1)
        r("tools", "workbench", "Iron Axe", listOf("IronBar" to 6, "Log" to 2), "IronAxe", 1)
        r("tools", "workbench", "Wood Hammer", listOf("Planks" to 6, "Log" to 2), "WoodHammer", 1)
        r("tools", "workbench", "Stone Hammer", listOf("Stone" to 7, "Log" to 2), "StoneHammer", 1)
        r("tools", "workbench", "Wrench", listOf("Planks" to 3), "Wrench", 1)

        // ----------------------------------------------------------- weapons --
        r("weapons", "workbench", "Wood Sword", listOf("Planks" to 4, "Log" to 1), "WoodSword", 1)
        r("weapons", "workbench", "Stone Sword", listOf("Stone" to 5, "Log" to 1), "StoneSword", 1)
        r("weapons", "workbench", "Iron Sword", listOf("IronBar" to 6, "Log" to 1), "IronSword", 1)
        r("weapons", "workbench", "Gold Sword", listOf("GoldBar" to 6, "Log" to 1), "GoldSword", 1)
        r("weapons", "workbench", "Crystal Sword", listOf("Crystal" to 8, "IronBar" to 3), "CrystalSword", 1)

        // ------------------------------------------------------------- armor --
        // Four pieces per material, like Minecraft; no durability, like Terraria.
        r("armor", "hand", "Cloth Hood", listOf("String" to 3), "ClothHelmet", 1)
        r("armor", "hand", "Cloth Vest", listOf("String" to 5), "ClothChestplate", 1)
        r("armor", "hand", "Cloth Leggings", listOf("String" to 4), "ClothLeggings", 1)
        r("armor", "hand", "Cloth Boots", listOf("String" to 2), "ClothBoots", 1)
        r("armor", "workbench", "Copper Helmet", listOf("CopperBar" to 4), "CopperHelmet", 1)
        r("armor", "workbench", "Copper Chestplate", listOf("CopperBar" to 7), "CopperChestplate", 1)
        r("armor", "workbench", "Copper Leggings", listOf("CopperBar" to 6), "CopperLeggings", 1)
        r("armor", "workbench", "Copper Boots", listOf("CopperBar" to 3), "CopperBoots", 1)
        r("armor", "workbench", "Iron Helmet", listOf("IronBar" to 4), "IronHelmet", 1)
        r("armor", "workbench", "Iron Chestplate", listOf("IronBar" to 7), "IronChestplate", 1)
        r("armor", "workbench", "Iron Leggings", listOf("IronBar" to 6), "IronLeggings", 1)
        r("armor", "workbench", "Iron Boots", listOf("IronBar" to 3), "IronBoots", 1)
        r("armor", "workbench", "Gold Helmet", listOf("GoldBar" to 4), "GoldHelmet", 1)
        r("armor", "workbench", "Gold Chestplate", listOf("GoldBar" to 7), "GoldChestplate", 1)
        r("armor", "workbench", "Gold Leggings", listOf("GoldBar" to 6), "GoldLeggings", 1)
        r("armor", "workbench", "Gold Boots", listOf("GoldBar" to 3), "GoldBoots", 1)
        r("armor", "anvil", "Crystal Helmet", listOf("Crystal" to 5, "IronBar" to 2), "CrystalHelmet", 1)
        r("armor", "anvil", "Crystal Chestplate", listOf("Crystal" to 8, "IronBar" to 3), "CrystalChestplate", 1)
        r("armor", "anvil", "Crystal Leggings", listOf("Crystal" to 7, "IronBar" to 2), "CrystalLeggings", 1)
        r("armor", "anvil", "Crystal Boots", listOf("Crystal" to 4, "IronBar" to 1), "CrystalBoots", 1)

        // ------------------------------------------------------------ blocks --
        r("blocks", "workbench", "Glass", listOf("Sand" to 2), "Glass", 1)
        r("blocks", "workbench", "Brick Wall", listOf("Brick" to 2), "Brick", 1)
        r("blocks", "workbench", "Cobble", listOf("Stone" to 1), "Cobble", 1)
        r("blocks", "workbench", "Sandstone", listOf("Sand" to 4), "Sandstone", 1)
        r("blocks", "workbench", "Bookshelf", listOf("Planks" to 6, "Book" to 3), "Bookshelf", 1)
        r("blocks", "workbench", "Door", listOf("Planks" to 6), "Door", 1)
        r("blocks", "workbench", "Chest", listOf("Planks" to 8, "IronBar" to 2), "Chest", 1)
        r("blocks", "hand", "Snow Block", listOf("Snow" to 2), "Snow", 1)
        r("blocks", "workbench", "Ice Brick", listOf("Ice" to 2), "Ice", 1)

        // ---------------------------------------------------------- stations --
        r("stations", "workbench", "Furnace", listOf("Stone" to 12, "Coal" to 3), "Furnace", 1)
        r("stations", "workbench", "Anvil", listOf("IronBar" to 8), "Anvil", 1)

        // -------------------------------------------------------------- misc --
        r("misc", "hand", "String", listOf("Leaves" to 4), "String", 1)
        r("misc", "hand", "Paper", listOf("Log" to 1), "Paper", 2)
        r("misc", "workbench", "Book", listOf("Paper" to 3, "String" to 1), "Book", 1)
        r("misc", "hand", "TNT", listOf("Sand" to 2, "Coal" to 2), "Tnt", 1)

        // ------------------------------------------------------------- logic --
        r("logic", "workbench", "AND Gate", listOf("IronBar" to 1, "Redstone" to 1), "ANDGate", 1)
        r("logic", "workbench", "OR Gate", listOf("IronBar" to 1, "Redstone" to 1), "ORGate", 1)
        r("logic", "workbench", "XOR Gate", listOf("IronBar" to 1, "Redstone" to 2), "XORGate", 1)
        r("logic", "workbench", "NOT Gate", listOf("IronBar" to 1, "Redstone" to 1), "NOTGate", 1)
        r("logic", "workbench", "NAND Gate", listOf("IronBar" to 1, "Redstone" to 2), "NANDGate", 1)
        r("logic", "workbench", "NOR Gate", listOf("IronBar" to 1, "Redstone" to 2), "NORGate", 1)
        // One wire, one lever, one button: the width is a wrench setting.
        r("logic", "workbench", "Wire x4", listOf("CopperBar" to 1, "String" to 1), "Wire", 4)
        r("logic", "workbench", "Circuit Board 16",
            listOf("IronBar" to 4, "Redstone" to 4, "Planks" to 2), "CircuitBoard16", 1)
        r("logic", "workbench", "Circuit Board 32",
            listOf("IronBar" to 8, "Redstone" to 8, "Planks" to 4), "CircuitBoard32", 1)
        r("logic", "workbench", "Circuit Board 64",
            listOf("IronBar" to 16, "Redstone" to 16, "Crystal" to 4), "CircuitBoard64", 1)

        r("logic", "workbench", "Lever", listOf("Planks" to 2, "CopperBar" to 1), "Lever", 1)
        r("logic", "workbench", "Button", listOf("Planks" to 1, "CopperBar" to 1), "Button", 1)
        r("logic", "workbench", "Display", listOf("IronBar" to 1, "Glass" to 2), "Display", 1)
        r("logic", "workbench", "Programmable Circuit",
            listOf("IronBar" to 6, "Redstone" to 8, "Crystal" to 1), "ProgrammableCircuit", 1)
    }
}
