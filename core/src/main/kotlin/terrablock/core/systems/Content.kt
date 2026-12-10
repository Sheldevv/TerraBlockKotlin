package terrablock.core.systems

import terrablock.core.use

import terrablock.core.GameDirs
import terrablock.core.S
import terrablock.core.data.BlockDef
import terrablock.core.data.Consumable
import terrablock.core.data.Ingredient
import terrablock.core.data.ItemDef
import terrablock.core.data.Recipe
import terrablock.core.data.Rgb
import terrablock.core.data.SmeltRecipe
import terrablock.core.data.ToolDef
import terrablock.core.util.Json
import terrablock.core.util.asBool
import terrablock.core.util.asDouble
import terrablock.core.util.asList
import terrablock.core.util.asMap
import terrablock.core.util.asString
import terrablock.core.util.bool
import terrablock.core.util.dbl
import terrablock.core.util.int
import terrablock.core.util.list
import terrablock.core.util.obj
import terrablock.core.util.str
import java.nio.file.Files
import java.nio.file.Path

/** A loaded data pack or mod, as shown in the in-game browser. */
class ContentEntry(
    val kind: String,
    val folder: String,
    val name: String,
    val version: String,
    val description: String,
    val path: Path,
)

/**
 * Content loading for mods and data packs.
 *
 * The Lua build executed mod scripts. Kotlin has no portable sandboxed Lua, so
 * content is declarative JSON instead: blocks, items, tools, recipes, smelting,
 * tags, language strings and texture overrides. That keeps third-party content
 * safe to load and trivial to validate.
 *
 * Layout (in the user data directory, or the project when running from source):
 *
 * ```
 * mods/<name>/mod.json
 * mods/<name>/icon.png
 * data/<name>/pack.json          (with optional "priority")
 * data/<name>/textures/blocks/<name>.png
 * ```
 */
object Content {

    const val KIND_MOD = "mod"
    const val KIND_DATAPACK = "datapack"

    val entries = ArrayList<ContentEntry>()
    val errors = ArrayList<String>()

    /** Logical `kind:id` -> replacement PNG path. */
    val textureOverrides = HashMap<String, Path>()

    fun loadAll() {
        loadDatapacks()
        loadMods()
        Registry.seedVanilla()
    }

    fun getTexture(kind: String, id: String): Path? = textureOverrides["$kind:$id"]

    // --------------------------------------------------------------- packs --
    private fun loadDatapacks() {
        val root = GameDirs.dataPacks
        val packs = discover(root, "pack.json").sortedBy { readPriority(it) }
        for (dir in packs) loadPack(dir)
    }

    private fun readPriority(dir: Path): Int {
        val manifest = dir.resolve("pack.json")
        return try {
            Json.parseObject(Files.readString(manifest)).int("priority", 0)
        } catch (_: Exception) {
            0
        }
    }

    private fun loadPack(dir: Path) {
        val manifestPath = dir.resolve("pack.json")
        val manifest = try {
            Json.parseObject(Files.readString(manifestPath))
        } catch (e: Exception) {
            errors += "${dir.fileName}: ${e.message}"
            return
        }
        val folder = dir.fileName.toString()
        applyContent(manifest, folder, KIND_DATAPACK)
        scanTextures(dir, KIND_DATAPACK)
        entries += ContentEntry(
            KIND_DATAPACK, folder,
            manifest.str("name") ?: folder,
            manifest.str("version") ?: "1.0",
            manifest.str("description") ?: "",
            dir,
        )
    }

    // --------------------------------------------------------------- mods --
    private fun loadMods() {
        for (dir in discover(GameDirs.mods, "mod.json")) loadMod(dir)
    }

    private fun loadMod(dir: Path) {
        val manifestPath = dir.resolve("mod.json")
        val manifest = try {
            Json.parseObject(Files.readString(manifestPath))
        } catch (e: Exception) {
            errors += "${dir.fileName}: ${e.message}"
            println("[mods] ${dir.fileName} failed: ${e.message}")
            return
        }
        val folder = dir.fileName.toString()
        applyContent(manifest, folder, KIND_MOD)
        scanTextures(dir, KIND_MOD)
        entries += ContentEntry(
            KIND_MOD, folder,
            manifest.str("name") ?: folder,
            manifest.str("version") ?: "1.0",
            manifest.str("description") ?: "",
            dir,
        )
        println("[mods] loaded ${manifest.str("name") ?: folder}")
    }

    private fun discover(root: Path, manifestName: String): List<Path> {
        if (!Files.isDirectory(root)) return emptyList()
        return try {
            Files.list(root).use { stream ->
                stream.filter { Files.isDirectory(it) }
                    .filter { Files.isRegularFile(it.resolve(manifestName)) }
                    .toList()
            }.sortedBy { it.fileName.toString() }
        } catch (e: Exception) {
            errors += "cannot scan $root: ${e.message}"
            emptyList()
        }
    }

    // ------------------------------------------------------------- content --
    private fun applyContent(manifest: Map<String, Any?>, folder: String, kind: String) {
        manifest.obj("lang")?.forEach { (id, value) ->
            value.asString()?.let { Registry.setLang(id, it) }
        }

        manifest.obj("blocks")?.forEach { (id, raw) ->
            val def = raw.asMap() ?: return@forEach
            S.blockDefs[id] = parseBlock(id, def)
        }

        manifest.obj("items")?.forEach { (id, raw) ->
            val def = raw.asMap() ?: return@forEach
            S.itemOnly[id] = ItemDef(
                id,
                parseColor(def["color"]) ?: Rgb(0.7f, 0.7f, 0.7f),
                def.str("name") ?: id,
            )
            (def.obj("consumable"))?.let {
                S.consumable[id] = Consumable(it.int("hp", 0), it.int("hunger", 0))
            }
        }

        manifest.obj("tools")?.forEach { (id, raw) ->
            val def = raw.asMap() ?: return@forEach
            S.toolDefs[id] = ToolDef(
                id = id,
                name = def.str("name") ?: id,
                power = def.dbl("power", 1.0),
                speed = def.dbl("speed", 1.0),
                type = def.str("type") ?: "pickaxe",
                color = parseColor(def["color"]) ?: Rgb(0.7f, 0.7f, 0.7f),
                dmg = def.int("dmg", 1),
            )
        }

        for (raw in manifest.list("recipes")) {
            val r = raw.asMap() ?: continue
            val ingredients = r.list("ingredients").mapNotNull { entry ->
                val pair = entry.asList() ?: return@mapNotNull null
                if (pair.size < 2) return@mapNotNull null
                Ingredient(pair[0].asString() ?: return@mapNotNull null, pair[1].asDouble()?.toInt() ?: 1)
            }
            val result = r["result"].asList()
            val resultId = result?.getOrNull(0)?.asString() ?: r.str("result") ?: continue
            val resultCount = result?.getOrNull(1)?.asDouble()?.toInt() ?: 1
            if (ingredients.isEmpty()) continue
            S.recipes += Recipe(
                cat = r.str("cat") ?: "misc",
                station = r.str("station") ?: "hand",
                name = r.str("name") ?: resultId,
                ingredients = ingredients,
                resultId = resultId,
                resultCount = resultCount,
            )
        }

        for (raw in manifest.list("smelt")) {
            val r = raw.asMap() ?: continue
            S.smeltRecipes += SmeltRecipe(
                inId = r.str("in") ?: continue,
                outId = r.str("out") ?: continue,
                outN = r.int("outN", 1),
                fuel = r.int("fuel", 1),
            )
        }

        manifest.obj("tags")?.forEach { (id, raw) ->
            val tags = raw.asList()?.mapNotNull { it.asString() } ?: return@forEach
            Registry.tagItem(id, *tags.toTypedArray())
        }
    }

    private fun parseBlock(id: String, def: Map<String, Any?>): BlockDef = BlockDef(
        id = id,
        color = parseColor(def["color"]) ?: Rgb(0.6f, 0.6f, 0.6f),
        hard = def.dbl("hard", 1.0),
        tool = def.str("tool") ?: "any",
        drop = def.str("drop") ?: id,
        solid = def.bool("solid", true),
        cat = def.str("cat"),
        interact = def.str("interact"),
        falls = def.bool("falls", false),
        liquid = def.bool("liquid", false),
        climb = def.bool("climb", false),
        platform = def.bool("platform", false),
        light = def.bool("light", false),
        alpha = (def["alpha"] as? Number)?.toFloat(),
        texture = def.str("texture"),
        shape = def.str("shape"),
    )

    private fun parseColor(raw: Any?): Rgb? {
        val list = raw.asList() ?: return null
        val r = list.getOrNull(0).asDouble()?.toFloat() ?: return null
        val g = list.getOrNull(1).asDouble()?.toFloat() ?: return null
        val b = list.getOrNull(2).asDouble()?.toFloat() ?: return null
        val a = list.getOrNull(3).asDouble()?.toFloat() ?: 1f
        return Rgb(r, g, b, a)
    }

    // ------------------------------------------------------------ textures --
    private fun scanTextures(dir: Path, kind: String) {
        for (group in listOf("blocks", "items", "tools", "entities", "ui")) {
            val textureDir = dir.resolve("textures").resolve(group)
            if (!Files.isDirectory(textureDir)) continue
            try {
                Files.list(textureDir).use { stream ->
                    for (file in stream.toList()) {
                        val name = file.fileName.toString()
                        if (!name.lowercase().endsWith(".png")) continue
                        val logicalId = name.substringBeforeLast('.')
                        textureOverrides["$group:$logicalId"] = file
                        // Consumed by Icons.resolvePath so a pack sprite wins.
                        S.textureOverrides[logicalId] = file.toString()
                    }
                }
            } catch (e: Exception) {
                errors += "${dir.fileName}/textures/$group: ${e.message}"
            }
        }
    }

    /** Copies the example content packs into the data directory once. */
    fun installExamplesIfMissing() {
        // Intentionally a no-op: examples live in the repository docs so a
        // fresh install never gains surprise content.
    }

    /** Writes a starter config next to the saves if none exists yet. */
    fun writeDefaultConfig() {
        val target = GameDirs.configFile
        if (Files.exists(target)) return
        try {
            Files.writeString(target, DEFAULT_CONFIG)
        } catch (e: Exception) {
            println("[config] could not write default config: ${e.message}")
        }
    }

    val DEFAULT_CONFIG: String = """
        {
          "window": { "width": 1280, "height": 720, "fps": 60 },
          "world": {
            "dayLengthSeconds": 520,
            "dropLifeSeconds": 100,
            "maxDrops": 140,
            "maxEnemies": 14,
            "torchRadiusPixels": 224,
            "monsterSpawnRadius": 380,
            "monsterSpawnSpread": 320
          },
          "gameplay": { "ticksPerSecond": 20, "mineReachPixels": 150, "interactReachPixels": 160 },
          "inventory": { "creativeSlots": 180, "survivalSlots": 50 },
          "tnt": {
            "fuse": 1.4, "playerDamage": 70, "enemyDamage": 100,
            "blockRadius": 3, "entityRadius": 5, "blastPower": 3, "knockback": 320
          },
          "network": { "port": 22120, "seed": 424242, "maxClients": 16 }
        }
    """.trimIndent()
}
