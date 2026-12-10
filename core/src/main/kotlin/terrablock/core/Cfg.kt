package terrablock.core

import terrablock.core.util.Json
import terrablock.core.util.bool
import terrablock.core.util.dbl
import terrablock.core.util.int
import terrablock.core.util.obj
import terrablock.core.util.str
import java.nio.file.Files
import java.nio.file.Path

/** TNT blast tuning (mirrors the original `S.TNT`). */
class TntCfg(
    var fuse: Double = 1.4,
    var playerDamage: Int = 70,
    var enemyDamage: Int = 100,
    var minFrac: Double = 0.30,
    var entityRadius: Double = 5.0,
    var blockRadius: Double = 3.0,
    var blastPower: Double = 3.0,
    var knockback: Double = 320.0,
    var chainDelay: Double = 0.22,
)

/**
 * Every gameplay knob lives here, in one place.
 *
 * Structural constants are `const` because the save format and all coordinate
 * math assume a 32 px grid. Everything else is a `var` that `config.json` may
 * override, so contributors can tune the game without touching code.
 */
object Cfg {
    // ---------------------------------------------------- structural layout --
    const val GRID = 32
    const val CHUNK_COLS = 32
    const val CHUNK_W = GRID * CHUNK_COLS
    const val SEA = GRID * 3

    /**
     * Inventory slots per mode: ten hotbar slots plus the grid behind them.
     * Creative is a catalog, so it defaults to a much bigger bag than survival;
     * both are `config.json` keys (`inventory.creativeSlots` / `survivalSlots`).
     */
    var creativeSlots: Int = 120
    var survivalSlots: Int = 50

    /** Largest bag either mode asks for; the model allocates this many slots. */
    val maxSlots: Int get() = Math.max(creativeSlots, survivalSlots)

    // ------------------------------------------------------- gameplay knobs --
    var dropLife: Double = 100.0
    var maxDrops: Int = 140
    var maxEnemies: Int = 14
    var dayLength: Double = 520.0
    var torchRadius: Double = 7.0 * GRID
    var tickRate: Int = 20
    var monsterSpawnRadius: Double = 380.0
    var monsterSpawnSpread: Double = 320.0
    var mineReach: Double = 150.0
    var interactReach: Int = 5 * GRID
    var tnt: TntCfg = TntCfg()

    /**
     * Refuse connections that would lose bits instead of masking them.
     * Off by default: a signal always flows, the narrowest side wins, and the
     * receiving cell explains itself with `masked 4->1`.
     */
    var strictWidths: Boolean = false

    // ------------------------------------------------------------ window/app --
    var windowWidth: Int = 1280
    var windowHeight: Int = 720
    var windowTitle: String = "TerraBlock"
    var targetFps: Int = 60

    // --------------------------------------------------------------- network --
    var defaultPort: Int = 22120
    var defaultSeed: Int = 424242
    var maxClients: Int = 16

    /**
     * Applies overrides from a config file. Unknown keys are ignored so older
     * configs keep working; a malformed file is reported but never fatal.
     */
    /**
     * Writes the current knobs back to [path].
     *
     * `keys` and `ui` are the client-owned sections (keybinds and display
     * options); the core only formats them, so it never needs the UI classes.
     */
    fun save(
        path: Path,
        keys: Map<String, String> = emptyMap(),
        ui: Map<String, Any?> = emptyMap(),
        mouse: Map<String, String> = emptyMap(),
    ): Boolean {
        val document = LinkedHashMap<String, Any?>()
        document["window"] = linkedMapOf(
            "width" to windowWidth, "height" to windowHeight, "fps" to targetFps,
        )
        document["world"] = linkedMapOf(
            "dayLengthSeconds" to dayLength, "dropLifeSeconds" to dropLife,
            "maxDrops" to maxDrops, "maxEnemies" to maxEnemies,
            "torchRadiusPixels" to torchRadius, "monsterSpawnRadius" to monsterSpawnRadius,
            "monsterSpawnSpread" to monsterSpawnSpread,
        )
        document["inventory"] = linkedMapOf(
            "creativeSlots" to creativeSlots, "survivalSlots" to survivalSlots,
        )
        document["gameplay"] = linkedMapOf(
            "ticksPerSecond" to tickRate, "mineReachPixels" to mineReach,
            "interactReachPixels" to interactReach,
        )
        document["logic"] = linkedMapOf("strictWidths" to strictWidths)
        document["tnt"] = linkedMapOf(
            "fuse" to tnt.fuse, "playerDamage" to tnt.playerDamage,
            "enemyDamage" to tnt.enemyDamage, "blockRadius" to tnt.blockRadius,
            "entityRadius" to tnt.entityRadius, "blastPower" to tnt.blastPower,
            "knockback" to tnt.knockback,
        )
        document["network"] = linkedMapOf(
            "port" to defaultPort, "seed" to defaultSeed, "maxClients" to maxClients,
        )
        if (keys.isNotEmpty()) document["keys"] = LinkedHashMap(keys)
        if (mouse.isNotEmpty()) document["mouse"] = LinkedHashMap(mouse)
        if (ui.isNotEmpty()) document["ui"] = LinkedHashMap(ui)
        return try {
            path.parent?.let { Files.createDirectories(it) }
            Files.writeString(path, Json.write(document, pretty = true))
            true
        } catch (e: Exception) {
            System.err.println("[config] could not save ${path.fileName}: ${e.message}")
            false
        }
    }

    fun load(path: Path): Boolean {
        if (!Files.isRegularFile(path)) return false
        return try {
            val root = Json.parseObject(Files.readString(path))
            root.str("windowTitle")?.let { windowTitle = it }
            root.obj("window")?.let { w ->
                windowWidth = w.int("width", windowWidth).coerceAtLeast(640)
                windowHeight = w.int("height", windowHeight).coerceAtLeast(480)
                targetFps = w.int("fps", targetFps)
            }
            root.obj("world")?.let { w ->
                dayLength = w.dbl("dayLengthSeconds", dayLength)
                dropLife = w.dbl("dropLifeSeconds", dropLife)
                maxDrops = w.int("maxDrops", maxDrops)
                maxEnemies = w.int("maxEnemies", maxEnemies)
                torchRadius = w.dbl("torchRadiusPixels", torchRadius)
                monsterSpawnRadius = w.dbl("monsterSpawnRadius", monsterSpawnRadius)
                monsterSpawnSpread = w.dbl("monsterSpawnSpread", monsterSpawnSpread)
            }
            root.obj("inventory")?.let { i ->
                creativeSlots = i.int("creativeSlots", creativeSlots).coerceIn(10, 600)
                survivalSlots = i.int("survivalSlots", survivalSlots).coerceIn(10, 600)
            }
            root.obj("gameplay")?.let { g ->
                tickRate = g.int("ticksPerSecond", tickRate).coerceIn(1, 240)
                mineReach = g.dbl("mineReachPixels", mineReach)
                interactReach = g.int("interactReachPixels", interactReach)
            }
            root.obj("logic")?.let { l ->
                strictWidths = l.bool("strictWidths", strictWidths)
            }
            root.obj("tnt")?.let { t ->
                tnt.fuse = t.dbl("fuse", tnt.fuse)
                tnt.playerDamage = t.int("playerDamage", tnt.playerDamage)
                tnt.enemyDamage = t.int("enemyDamage", tnt.enemyDamage)
                tnt.blockRadius = t.dbl("blockRadius", tnt.blockRadius)
                tnt.entityRadius = t.dbl("entityRadius", tnt.entityRadius)
                tnt.blastPower = t.dbl("blastPower", tnt.blastPower)
                tnt.knockback = t.dbl("knockback", tnt.knockback)
            }
            root.obj("network")?.let { n ->
                defaultPort = n.int("port", defaultPort).coerceIn(1, 65535)
                defaultSeed = n.int("seed", defaultSeed)
                maxClients = n.int("maxClients", maxClients).coerceIn(1, 128)
            }
            root.bool("_loaded", true)
            true
        } catch (e: Exception) {
            System.err.println("[config] ${path.fileName}: ${e.message}")
            false
        }
    }
}
