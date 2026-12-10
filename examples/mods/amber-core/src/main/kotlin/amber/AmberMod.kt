package amber

import terrablock.core.GameDirs
import terrablock.core.data.BlockDef
import terrablock.core.data.Rgb
import terrablock.core.data.ToolDef
import terrablock.core.modapi.CoreMod
import terrablock.core.modapi.ModRegistry
import java.nio.file.Files
import java.nio.file.Path

/**
 * Amber Workshop as a *core mod*: the same content as `examples/mods/amber/mod.json`,
 * but registered through [ModRegistry] from Java code inside a jar.
 *
 * It exists to exercise every part of the modding system end to end: the
 * `ServiceLoader` entry that discovers it, block/item/tool/recipe registration,
 * language keys, tags, smelting, and shipping sprites inside the jar.
 */
class AmberMod : CoreMod {

    override val id: String = "amber"

    override val name: String = "Amber Workshop"

    override val version: String = "1.0.0"

    override fun onPreInit(registry: ModRegistry) {
        // Sprites travel inside the jar; unpack them next to the mods folder and
        // point the renderer at the files.
        for ((id, resource) in SPRITES) {
            val target = unpack(resource) ?: continue
            registry.texture(id, target.toString())
        }
    }

    override fun onInit(registry: ModRegistry) {
        registry.lang("AmberGem", "Amber Gem")
        registry.lang("AmberBrick", "Amber Brick")
        registry.lang("AmberGlass", "Amber Glass")
        registry.lang("AmberLamp", "Amber Lamp")
        registry.lang("AmberAxe", "Amber Axe")

        registry.block(
            BlockDef(
                id = "AmberBrick",
                color = Rgb(0.80f, 0.50f, 0.13f),
                hard = 1.6,
                tool = "pickaxe",
                drop = "AmberBrick",
                solid = true,
                cat = "blocks",
            ),
        )
        registry.block(
            BlockDef(
                id = "AmberGlass",
                color = Rgb(1.0f, 0.82f, 0.47f, 0.55f),
                hard = 0.6,
                tool = "pickaxe",
                drop = "AmberGlass",
                solid = true,
                alpha = 0.55f,
                cat = "blocks",
            ),
        )
        registry.block(
            BlockDef(
                id = "AmberLamp",
                color = Rgb(1.0f, 0.76f, 0.32f),
                hard = 0.8,
                tool = "pickaxe",
                drop = "AmberLamp",
                solid = true,
                light = true,
                cat = "blocks",
            ),
        )

        registry.item("AmberGem", Rgb(0.94f, 0.63f, 0.16f), "Amber Gem")

        registry.tool(
            ToolDef(
                id = "AmberAxe",
                name = "Amber Axe",
                power = 1.7,
                speed = 1.5,
                type = "axe",
                color = Rgb(0.94f, 0.63f, 0.16f),
                dmg = 7,
            ),
        )

        registry.recipe(
            "Amber Brick",
            listOf("AmberGem" to 1, "Stone" to 1),
            "AmberBrick", count = 4, cat = "blocks",
        )
        registry.recipe(
            "Amber Glass",
            listOf("AmberGem" to 1, "Sand" to 2),
            "AmberGlass", count = 3, cat = "blocks",
        )
        registry.recipe(
            "Amber Lamp",
            listOf("AmberGem" to 2, "Torch" to 1),
            "AmberLamp", count = 1, cat = "blocks",
        )
        registry.recipe(
            "Amber Axe",
            listOf("AmberGem" to 3, "Planks" to 2),
            "AmberAxe", count = 1, cat = "tools",
        )

        registry.smelt("Crystal", "AmberGem", outCount = 1, fuel = 2)
        registry.tag("AmberGem", "gem")

        registry.log("registered 3 blocks, 1 item, 1 tool, 4 recipes")
    }

    /** Copies one bundled sprite into `mods/amber/<path>` and returns it. */
    private fun unpack(resource: String): Path? {
        return try {
            val target = GameDirs.mods.resolve("amber").resolve(resource)
            Files.createDirectories(target.parent)
            val stream = javaClass.getResourceAsStream("/$resource") ?: return null
            stream.use { input ->
                Files.copy(input, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            target
        } catch (e: Exception) {
            println("[mod:amber] cannot unpack $resource: ${e.message}")
            null
        }
    }

    private companion object {
        val SPRITES = listOf(
            "AmberBrick" to "textures/blocks/AmberBrick.png",
            "AmberGlass" to "textures/blocks/AmberGlass.png",
            "AmberLamp" to "textures/blocks/AmberLamp.png",
            "AmberGem" to "textures/items/AmberGem.png",
            "AmberAxe" to "textures/tools/AmberAxe.png",
        )
    }
}
