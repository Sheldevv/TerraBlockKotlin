package terrablock.core.systems

import terrablock.core.S
import terrablock.core.network.NetClient
import terrablock.core.world.Chunks

/** A single line in the command log. */
class LogEntry(val text: String, val color: FloatArray)

/** Slash commands (port of `src/systems/commands.lua`). */
object Commands {

    var open = false
    var text = ""
    var skipNextText = false
    val history = ArrayList<String>()
    val log = ArrayList<LogEntry>()

    private fun note(message: String, color: FloatArray = floatArrayOf(1f, 1f, 1f)) {
        log += LogEntry(message, color)
        if (log.size > 8) log.removeAt(0)
    }

    fun close() {
        open = false
        text = ""
    }

    /** Executes the current input buffer. */
    fun submit() {
        val line = text
        text = ""
        open = false
        if (line.isEmpty()) return
        history += line
        execute(line)
    }

    fun handleTextInput(t: String) {
        if (text.length < 120) text += t
    }

    /** Returns true when the key was consumed. */
    fun handleKey(keyName: String): Boolean {
        when (keyName) {
            "backspace" -> text = text.dropLast(1)
            "enter", "return" -> submit()
            "escape" -> close()
            else -> return false
        }
        return true
    }

    // ----------------------------------------------------------- arguments --
    private fun execute(line: String) {
        val body = line.removePrefix("/")
        val args = body.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (args.isEmpty()) return
        val cmdArgs = args.drop(1)

        when (args[0].lowercase()) {
            "give" -> give(cmdArgs)
            "gamemode" -> gamemode(cmdArgs)
            "time" -> time(cmdArgs)
            "tp" -> teleport(cmdArgs)
            "heal" -> heal()
            "equip" -> equip()
            "clear" -> clearInventory()
            "seed" -> note("Seed: ${S.currentSeed}", floatArrayOf(0.7f, 0.9f, 1f))
            "killall" -> killAll()
            "help" -> help()
            else -> note("Unknown command: ${args[0]}", floatArrayOf(1f, 0.5f, 0.5f))
        }
    }

    fun help() {
        for (line in listOf(
            "/give <item> [count] — add items to inventory",
            "/gamemode <survival|creative>",
            "/time set <day|night|noon|midnight|0.0-1.0>",
            "/tp <x> <y>",
            "/heal",
            "/equip — wear the best armor from your bag",
            "/clear",
            "/seed",
            "/killall",
        )) {
            note(line, floatArrayOf(0.9f, 0.9f, 0.7f))
        }
    }

    private fun resolveItem(raw: String?): String? {
        if (raw == null) return null
        if (S.isItem(raw)) return raw
        val lower = raw.lowercase()
        return S.blockDefs.keys.firstOrNull { it.lowercase() == lower }
            ?: S.toolDefs.keys.firstOrNull { it.lowercase() == lower }
            ?: S.itemOnly.keys.firstOrNull { it.lowercase() == lower }
    }

    private fun give(args: List<String>) {
        val id = resolveItem(args.firstOrNull())
        if (id == null) {
            note("Usage: /give <item> [count]", floatArrayOf(1f, 0.6f, 0.5f))
            return
        }
        val count = args.getOrNull(1)?.toIntOrNull() ?: 1
        if (S.addInv(id, count)) {
            note("Gave $count x ${S.displayName(id)}", floatArrayOf(0.6f, 1f, 0.6f))
        } else {
            note("Inventory full", floatArrayOf(1f, 0.6f, 0.5f))
        }
    }

    private fun gamemode(args: List<String>) {
        when (args.firstOrNull()?.lowercase()) {
            "c", "creative" -> {
                S.creativeMode = true
                terrablock.core.entities.CreativeInventory.fill()
                note("Creative mode", floatArrayOf(0.6f, 0.9f, 1f))
            }
            "s", "survival" -> {
                S.creativeMode = false
                S.player?.flying = false
                note("Survival mode", floatArrayOf(1f, 0.9f, 0.6f))
            }
            else -> note("Usage: /gamemode <survival|creative>", floatArrayOf(1f, 0.6f, 0.5f))
        }
    }

    private fun time(args: List<String>) {
        if (args.firstOrNull()?.lowercase() != "set") {
            note("Usage: /time set <value>", floatArrayOf(1f, 0.6f, 0.5f))
            return
        }
        val raw = args.getOrNull(1)
        if (raw == null) {
            note("Usage: /time set <value>", floatArrayOf(1f, 0.6f, 0.5f))
            return
        }
        val named = mapOf(
            "day" to 0.28, "morning" to 0.28, "noon" to 0.5,
            "dusk" to 0.75, "night" to 0.9, "midnight" to 0.0,
        )
        val value = named[raw.lowercase()] ?: raw.toDoubleOrNull()
        if (value == null) {
            note("Unknown time: $raw", floatArrayOf(1f, 0.6f, 0.5f))
            return
        }
        S.timeOfDay = ((value % 1.0) + 1.0) % 1.0
        // No `%.2f`: the browser build's formatter has no float conversions.
        note("Time set to ${Math.round(S.timeOfDay * 100) / 100.0}", floatArrayOf(0.7f, 0.9f, 1f))
    }

    private fun teleport(args: List<String>) {
        val x = args.getOrNull(0)?.toDoubleOrNull()
        val y = args.getOrNull(1)?.toDoubleOrNull()
        if (x == null || y == null) {
            note("Usage: /tp <x> <y>", floatArrayOf(1f, 0.6f, 0.5f))
            return
        }
        val p = S.plr()
        p.x = x
        p.y = y
        p.vx = 0.0
        p.vy = 0.0
        note("Teleported to $x, $y", floatArrayOf(0.7f, 0.9f, 1f))
    }

    private fun equip() {
        val n = ArmorSystem.equipBest(S.plr())
        if (n == 0) {
            note("No better armor in the bag", floatArrayOf(1f, 0.8f, 0.5f))
        } else {
            note("Equipped $n piece(s)  —  defense ${S.armorDefense()}", floatArrayOf(0.6f, 1f, 0.6f))
        }
    }

    private fun heal() {
        val p = S.plr()
        p.health = p.maxHealth
        p.hunger = p.maxHunger
        note("Healed to full", floatArrayOf(0.6f, 1f, 0.6f))
    }

    private fun clearInventory() {
        val inv = S.plr().inv
        for (i in 1..S.totalSlots()) inv[i] = null
        note("Inventory cleared", floatArrayOf(1f, 0.9f, 0.6f))
    }

    private fun killAll() {
        if (NetClient.connected) {
            note("Mob control is server-owned", floatArrayOf(1f, 0.6f, 0.5f))
            return
        }
        val count = S.enemies.size
        S.enemies.clear()
        note("Killed $count enemies", floatArrayOf(1f, 0.7f, 0.7f))
    }

    /** Used by the pause menu shortcut: opens the prompt with a leading slash. */
    fun openPrompt() {
        open = true
        text = "/"
        skipNextText = true
    }

    /** Convenience for other systems (and tests) to run a command directly. */
    fun run(line: String) = execute(line)

    init {
        Chunks.editListener // touch to keep the import used in this module graph
    }
}
