package terrablock.core.systems

import terrablock.core.use

import terrablock.core.GameDirs
import terrablock.core.S
import terrablock.core.entities.BlockEntity
import terrablock.core.entities.BlockEntities
import terrablock.core.model.EditKey
import terrablock.core.model.Enemy
import terrablock.core.model.ItemStack
import terrablock.core.model.WorldEdit
import terrablock.core.util.Json
import terrablock.core.util.asBool
import terrablock.core.util.asDouble
import terrablock.core.util.asInt
import terrablock.core.util.asMap
import terrablock.core.util.asList
import terrablock.core.util.asString
import terrablock.core.util.dbl
import terrablock.core.util.int
import terrablock.core.util.list
import terrablock.core.util.obj
import terrablock.core.util.str
import terrablock.core.world.Chunks
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Summary row for the world-select screen. */
class SaveInfo(
    val seed: Int,
    val name: String,
    val mode: String,
    val hostiles: Boolean,
    val modified: String,
) {
    /** What the list shows: the player's name, or `World <seed>` for older saves. */
    val title: String get() = if (name.isBlank()) "World $seed" else name
}

/**
 * World persistence.
 *
 * Format: a one-line `META:{json}` header (so the world list never has to
 * decompress anything) followed by a zlib-compressed JSON document. Keeping it
 * JSON means saves stay inspectable and easy to migrate.
 */
object SaveGame {

    private const val SAVE_VERSION = 2
    private const val SAVE_FILE = "world.sav"

    private fun saveDir(seed: Int): Path = GameDirs.saves.resolve(seed.toString())

    // ------------------------------------------------------------ writing --
    private fun metaMap(): Map<String, Any?> = mapOf(
        "seed" to S.currentSeed,
        "name" to S.worldName,
        "timeOfDay" to (Math.round(S.timeOfDay * 10000) / 10000.0),
        "mode" to if (S.creativeMode) "creative" else "survival",
        "hostiles" to S.hostilesEnabled,
        "version" to SAVE_VERSION,
    )

    private fun serializePlayer(): Map<String, Any?> {
        val p = S.plr()
        val inv = ArrayList<Map<String, Any?>>()
        for (i in 1..S.totalSlots()) {
            val slot = p.inv[i] ?: continue
            inv += mapOf("i" to i, "id" to slot.id, "count" to slot.count)
        }
        val armor = ArrayList<Map<String, Any?>>()
        for (i in 1..4) {
            val piece = p.armor[i] ?: continue
            armor += mapOf("i" to i, "id" to piece.id)
        }
        return mapOf(
            "x" to p.x,
            "y" to p.y,
            "health" to p.health,
            "hunger" to p.hunger,
            "hot" to p.inv.hot,
            "facing" to p.facing,
            "spawnX" to p.spawnX,
            "spawnY" to p.spawnY,
            "inv" to inv,
            "armor" to armor,
        )
    }

    private fun serializeEntities(): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        for ((key, ent) in BlockEntities.all()) {
            val base = mapOf<String, Any?>(
                "k" to terrablock.core.model.PosKey.format(key),
                "t" to ent.type,
            )
            when (ent.type) {
                "Chest" -> {
                    val slots = ArrayList<Map<String, Any?>>()
                    ent.slots?.forEachIndexed { index, stack ->
                        if (stack != null) {
                            slots += mapOf(
                                "i" to index,
                                "id" to stack.id,
                                "count" to stack.count,
                            )
                        }
                    }
                    out += base + mapOf("slots" to slots)
                }
                "Furnace" -> out += base + mapOf(
                    "input" to stackMap(ent.input),
                    "fuel" to stackMap(ent.fuel),
                    "output" to stackMap(ent.output),
                    "progress" to ent.progress,
                    "fuelTime" to ent.fuelTime,
                    "maxFuelTime" to ent.maxFuelTime,
                )
                "Platform" -> out += base + mapOf("position" to ent.position)
                else -> out += base
            }
        }
        return out
    }

    private fun stackMap(stack: ItemStack?): Map<String, Any?>? =
        stack?.let { mapOf("id" to it.id, "count" to it.count) }

    private fun serializeLogic(): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        for (cell in S.logic.values) {
            val entry = LinkedHashMap<String, Any?>()
            entry["x"] = cell.x
            entry["y"] = cell.y
            entry["t"] = cell.type
            entry["bw"] = cell.bitWidth
            entry["v"] = cell.value
            entry["timer"] = cell.timer
            if (cell.delay != 0) entry["delay"] = cell.delay
            cell.facing?.let { entry["facing"] = it.name }
            cell.code?.let { entry["code"] = it }
            if (cell.memory.isNotEmpty()) entry["mem"] = LinkedHashMap(cell.memory)
            cell.board?.let { entry["board"] = CircuitBoard.serialize(cell) }
            out += entry
        }
        return out
    }

    private fun buildDocument(): Map<String, Any?> = mapOf(
        "meta" to metaMap(),
        "player" to serializePlayer(),
        "edits" to S.worldEdits.values.map {
            mapOf("x" to it.x, "y" to it.y, "bg" to it.bg, "t" to it.type)
        },
        "entities" to serializeEntities(),
        "logic" to serializeLogic(),
    )

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(6)
        return try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun inflate(bytes: ByteArray): String {
        val inflater = Inflater()
        return try {
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                }
                out.write(buffer, 0, n)
            }
            out.toString(Charsets.UTF_8.name())
        } finally {
            inflater.end()
        }
    }

    /** Writes the current world. Returns false (with a message) on failure. */
    fun save(): Boolean {
        if (S.heldStack != null) S.returnHeldStack()
        val dir = saveDir(S.currentSeed)
        return try {
            Files.createDirectories(dir)
            val header = "META:" + Json.write(metaMap()) + "\n"
            val body = deflate(Json.write(buildDocument()).toByteArray(Charsets.UTF_8))
            val payload = header.toByteArray(Charsets.UTF_8) + body
            val target = dir.resolve(SAVE_FILE)
            Files.write(target, payload)
            removeLegacyFiles(dir)
            S.showMsg("World saved (compressed) to saves/${S.currentSeed}", 2.5)
            true
        } catch (e: Exception) {
            S.showMsg("Could not write world save: ${e.message}", 4.0)
            false
        }
    }

    private fun removeLegacyFiles(dir: Path) {
        for (name in listOf(
            "world.lua", "meta.lua", "player.lua", "edits.lua", "entities.lua", "logic.lua",
        )) {
            try {
                Files.deleteIfExists(dir.resolve(name))
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------ reading --
    private fun readDocument(path: Path): Map<String, Any?>? {
        val raw = Files.readAllBytes(path)
        val text = String(raw, Charsets.ISO_8859_1)
        val headerEnd = text.indexOf('\n')
        val bodyBytes = if (text.startsWith("META:") && headerEnd > 0) {
            raw.copyOfRange(headerEnd + 1, raw.size)
        } else {
            raw
        }
        val json = inflate(bodyBytes)
        return Json.parseObject(json)
    }

    fun load(seedIn: Int? = null): Boolean {
        val seed = seedIn ?: newestSeed() ?: run {
            S.showMsg("No saves found", 2.0)
            return false
        }
        val dir = saveDir(seed)
        val file = dir.resolve(SAVE_FILE)
        if (!Files.isRegularFile(file)) {
            if (Files.isRegularFile(dir.resolve("world.lua"))) {
                S.showMsg("saves/$seed uses the old Lua format and cannot be loaded", 5.0)
            } else {
                S.showMsg("Save not found: $seed", 2.0)
            }
            return false
        }

        val document = try {
            readDocument(file)
        } catch (e: Exception) {
            S.showMsg("Could not load save: ${e.message}", 5.0)
            return false
        } ?: return false

        val meta = document.obj("meta") ?: run {
            S.showMsg("Save is missing metadata", 4.0)
            return false
        }

        // The name lives in the plain-text header, so renaming never has to
        // touch the compressed body.
        val header = try {
            parseMeta(readHead(file, 512))
        } catch (_: Exception) {
            null
        }
        S.worldName = header?.str("name") ?: meta.str("name") ?: ""
        S.currentSeed = seed

        Chunks.resetWorld(meta.int("seed", seed))
        S.timeOfDay = meta.dbl("timeOfDay", 0.28)
        S.creativeMode = meta.str("mode") == "creative"
        S.hostilesEnabled = meta["hostiles"].asBool(true)

        // Re-apply creative mode after the world reset chose the inventory.
        if (S.creativeMode) terrablock.core.entities.CreativeInventory.fill()

        val player = S.plr()
        document.obj("player")?.let { p ->
            player.x = p.dbl("x", player.x)
            player.y = p.dbl("y", player.y)
            player.health = p.int("health", player.maxHealth)
            player.hunger = p.dbl("hunger", player.maxHunger)
            player.inv.hot = p.int("hot", 1).coerceIn(1, 10)
            player.facing = p.int("facing", 1)
            player.spawnX = p.dbl("spawnX", player.x)
            player.spawnY = p.dbl("spawnY", player.y)
            player.inv.clear()
            for (raw in p.list("inv")) {
                val m = raw.asMap() ?: continue
                val index = m.int("i", 0)
                if (index !in 1..S.totalSlots()) continue
                val id = m.str("id") ?: continue
                if (!S.isItem(id)) continue
                player.inv[index] = ItemStack(id, m.int("count", 1))
            }
            for (i in 1..4) player.armor[i] = null
            for (raw in p.list("armor")) {
                val m = raw.asMap() ?: continue
                val index = m.int("i", 0)
                if (index !in 1..4) continue
                val id = m.str("id") ?: continue
                if (!S.isArmor(id)) continue
                player.armor[index] = ItemStack(id, 1)
            }
        }

        // Edits replay onto regenerated chunks, so the chunk data itself is
        // never stored — only the deltas.
        S.worldEdits.clear()
        for (raw in document.list("edits")) {
            val m = raw.asMap() ?: continue
            val x = m.int("x", 0)
            val y = m.int("y", 0)
            val bg = m["bg"].asBool(false)
            val type = m.str("t")
            S.worldEdits[EditKey(x, y, bg)] = WorldEdit(x, y, bg, type)
        }

        BlockEntities.clear()
        for (raw in document.list("entities")) {
            val m = raw.asMap() ?: continue
            val key = terrablock.core.model.PosKey.parse(m.str("k") ?: continue) ?: continue
            val x = terrablock.core.model.PosKey.xOf(key)
            val y = terrablock.core.model.PosKey.yOf(key)
            when (m.str("t")) {
                "Chest" -> {
                    val ent = BlockEntities.create(x, y, "Chest")
                    for (sraw in m.list("slots")) {
                        val sm = sraw.asMap() ?: continue
                        val index = sm.int("i", 0)
                        if (index !in 1..20) continue
                        ent.slots!![index] = ItemStack(sm.str("id") ?: continue, sm.int("count", 1))
                    }
                }
                "Furnace" -> {
                    val ent = BlockEntities.create(x, y, "Furnace")
                    ent.input = readStack(m.obj("input"))
                    ent.fuel = readStack(m.obj("fuel"))
                    ent.output = readStack(m.obj("output"))
                    ent.progress = m.int("progress", 0)
                    ent.fuelTime = m.int("fuelTime", 0)
                    ent.maxFuelTime = m.int("maxFuelTime", 0)
                }
                "Platform" -> {
                    val ent = BlockEntities.create(x, y, "Platform")
                    ent.position = m.str("position") ?: "top"
                }
            }
        }

        // Logic cells must be restored after block defs are known.
        S.logic.clear()
        for (raw in document.list("logic")) {
            val m = raw.asMap() ?: continue
            val x = m.int("x", 0)
            val y = m.int("y", 0)
            val type = m.str("t") ?: continue
            val cell = Logic.cellDefault(type)
            cell.x = x
            cell.y = y
            cell.value = (m["v"] as? Number)?.toLong() ?: 0L
            cell.timer = m.int("timer", 0)
            cell.bitWidth = m.int("bw", cell.bitWidth)
            cell.delay = m.int("delay", 0).coerceIn(0, CircuitBoard.MAX_DELAY)
            cell.facing = terrablock.core.systems.Side.named(m.str("facing"))
            cell.pending = cell.value
            cell.dueAt = 0
            m.obj("mem")?.forEach { (name, raw) ->
                val value = (raw as? Number)?.toLong() ?: return@forEach
                cell.memory[name] = value
            }
            m.str("code")?.let { cell.code = it }
            m.obj("board")?.let { CircuitBoard.deserialize(cell, it) }
            S.logic[S.key(x, y)] = cell
        }

        // Drop cached chunk data so edits replay through generation again.
        S.loadedChunks.clear()
        S.blocks.clear()
        S.bgBlocks.clear()
        S.lastStreamCenter = null
        S.lastStreamRadius = -1
        S.drops.clear()
        S.enemies.clear()
        S.particles.clear()
        Chunks.updateStreaming()

        S.showMsg("Loaded world $seed", 2.0)
        return true
    }

    private fun readStack(map: Map<String, Any?>?): ItemStack? {
        val m = map ?: return null
        val id = m.str("id") ?: return null
        return ItemStack(id, m.int("count", 1))
    }

    // ---------------------------------------------------------- discovery --
    private fun parseMeta(text: String): Map<String, Any?>? {
        if (!text.startsWith("META:")) return null
        val end = text.indexOf('\n')
        val json = if (end > 0) text.substring(5, end) else text.substring(5)
        return try {
            Json.parseObject(json)
        } catch (_: Exception) {
            null
        }
    }

    fun listWorlds(): List<SaveInfo> {
        if (!Files.isDirectory(GameDirs.saves)) return emptyList()
        val out = ArrayList<SaveInfo>()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())

        Files.list(GameDirs.saves).use { stream ->
            for (dir in stream.toList()) {
                val seed = dir.fileName.toString().toIntOrNull() ?: continue
                val file = dir.resolve(SAVE_FILE)
                if (!Files.isRegularFile(file)) continue
                val meta = try {
                    val head = readHead(file, 512)
                    parseMeta(head) ?: readDocument(file)?.obj("meta")
                } catch (_: Exception) {
                    null
                } ?: continue
                val modified = try {
                    formatter.format(Files.getLastModifiedTime(file).toInstant())
                } catch (_: Exception) {
                    "—"
                }
                out += SaveInfo(
                    seed = seed,
                    name = meta.str("name") ?: "",
                    mode = meta.str("mode") ?: "survival",
                    hostiles = meta["hostiles"].asBool(true),
                    modified = modified,
                )
            }
        }
        return out.sortedByDescending { it.modified }
    }

    private fun readHead(path: Path, bytes: Int): String {
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(bytes)
            val n = input.read(buffer)
            return if (n <= 0) "" else String(buffer, 0, n, Charsets.ISO_8859_1)
        }
    }

    private fun newestSeed(): Int? =
        listWorlds().firstOrNull()?.seed
            ?: Files.list(GameDirs.saves).use { stream ->
                stream.toList().mapNotNull { it.fileName.toString().toIntOrNull() }.maxOrNull()
            }

    /**
     * Renames a world by rewriting the one-line `META:` header.
     *
     * The compressed body stays byte-for-byte the same, so this is cheap and
     * cannot corrupt edits or entities.
     */
    fun rename(seed: Int, name: String): Boolean {
        val trimmed = name.trim().take(24)
        if (trimmed.isEmpty()) return false
        val file = saveDir(seed).resolve(SAVE_FILE)
        if (!Files.isRegularFile(file)) return false
        return try {
            val raw = Files.readAllBytes(file)
            val text = String(raw, Charsets.ISO_8859_1)
            val end = text.indexOf('\n')
            if (!text.startsWith("META:") || end <= 0) {
                S.showMsg("This save has no header to rename", 3.0)
                return false
            }
            val meta = parseMeta(text.substring(0, end)) ?: return false
            val updated = LinkedHashMap(meta)
            updated["name"] = trimmed
            val header = ("META:" + Json.write(updated) + "\n").toByteArray(Charsets.ISO_8859_1)
            Files.write(file, header + raw.copyOfRange(end + 1, raw.size))
            if (S.currentSeed == seed) S.worldName = trimmed
            S.showMsg("Renamed world to $trimmed", 2.0)
            true
        } catch (e: Exception) {
            S.showMsg("Could not rename world: ${e.message}", 3.5)
            false
        }
    }

    fun deleteWorld(seed: Int): Boolean {
        val dir = saveDir(seed)
        if (!Files.isDirectory(dir)) return false
        return try {
            Files.walk(dir).use { walk ->
                walk.sorted(Comparator.reverseOrder<Path>()).forEach { p -> Files.deleteIfExists(p) }
            }
            S.showMsg("Deleted world $seed", 2.0)
            true
        } catch (e: Exception) {
            S.showMsg("Could not delete world: ${e.message}", 3.0)
            false
        }
    }

}
