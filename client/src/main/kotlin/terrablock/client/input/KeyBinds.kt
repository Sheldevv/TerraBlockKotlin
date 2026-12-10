package terrablock.client.input

import com.raylib.Raylib
import terrablock.core.util.Json
import terrablock.core.util.asString
import terrablock.core.util.obj
import java.nio.file.Files
import java.nio.file.Path

/**
 * Every key binding in one place, overridable from `config.json`:
 *
 * ```
 * "keys": { "inventory": "e", "station": "c", "fly": "space" }
 * ```
 */
object KeyBinds {

    var left = Raylib.KEY_A
    var right = Raylib.KEY_D
    var up = Raylib.KEY_W
    var down = Raylib.KEY_S
    var jump = Raylib.KEY_SPACE
    var inventory = Raylib.KEY_E
    var station = Raylib.KEY_C
    var interact = Raylib.KEY_F
    var drop = Raylib.KEY_Q
    var eat = Raylib.KEY_G
    var layer = Raylib.KEY_B
    var save = Raylib.KEY_F5
    var load = Raylib.KEY_F9
    var pause = Raylib.KEY_P
    var debug = Raylib.KEY_F3
    var ghost = Raylib.KEY_F4
    var commands = Raylib.KEY_SLASH
    var chat = Raylib.KEY_T
    var resetWorld = Raylib.KEY_R
    var quitToMenu = Raylib.KEY_M

    /** All bindable actions, in the order the docs list them. */
    val actions: Map<String, () -> Int> = linkedMapOf(
        "left" to { left }, "right" to { right }, "up" to { up }, "down" to { down },
        "jump" to { jump }, "inventory" to { inventory }, "station" to { station },
        "interact" to { interact }, "drop" to { drop }, "eat" to { eat }, "layer" to { layer },
        "save" to { save }, "load" to { load }, "pause" to { pause },
        "debug" to { debug }, "ghost" to { ghost }, "commands" to { commands },
        "chat" to { chat }, "resetWorld" to { resetWorld }, "quitToMenu" to { quitToMenu },
    )

    /** Reassigns one action from a raw raylib key code (Settings screen). */
    fun assign(action: String, code: Int) {
        when (action) {
            "left" -> left = code
            "right" -> right = code
            "up" -> up = code
            "down" -> down = code
            "jump" -> jump = code
            "inventory" -> inventory = code
            "station" -> station = code
            "interact" -> interact = code
            "drop" -> drop = code
            "eat" -> eat = code
            "layer" -> layer = code
            "save" -> save = code
            "load" -> load = code
            "pause" -> pause = code
            "debug" -> debug = code
            "ghost" -> ghost = code
            "commands" -> commands = code
            "chat" -> chat = code
            "resetWorld" -> resetWorld = code
            "quitToMenu" -> quitToMenu = code
        }
    }

    /** Restores the built-in bindings (the Settings screen's reset button). */
    fun resetDefaults() {
        left = Raylib.KEY_A; right = Raylib.KEY_D; up = Raylib.KEY_W; down = Raylib.KEY_S
        jump = Raylib.KEY_SPACE
        inventory = Raylib.KEY_E; station = Raylib.KEY_C; interact = Raylib.KEY_F
        drop = Raylib.KEY_Q; eat = Raylib.KEY_G; layer = Raylib.KEY_B
        save = Raylib.KEY_F5; load = Raylib.KEY_F9; pause = Raylib.KEY_P
        debug = Raylib.KEY_F3; ghost = Raylib.KEY_F4
        commands = Raylib.KEY_SLASH; chat = Raylib.KEY_T
        resetWorld = Raylib.KEY_R; quitToMenu = Raylib.KEY_M
    }

    private val names: Map<String, Int> = buildMap {
        for (c in 'a'..'z') put(c.toString(), Raylib.KEY_A + (c - 'a'))
        put("0", Raylib.KEY_ZERO); put("1", Raylib.KEY_ONE); put("2", Raylib.KEY_TWO)
        put("3", Raylib.KEY_THREE); put("4", Raylib.KEY_FOUR); put("5", Raylib.KEY_FIVE)
        put("6", Raylib.KEY_SIX); put("7", Raylib.KEY_SEVEN); put("8", Raylib.KEY_EIGHT)
        put("9", Raylib.KEY_NINE)
        put("space", Raylib.KEY_SPACE)
        put("escape", Raylib.KEY_ESCAPE)
        put("enter", Raylib.KEY_ENTER)
        put("tab", Raylib.KEY_TAB)
        put("backspace", Raylib.KEY_BACKSPACE)
        put("slash", Raylib.KEY_SLASH)
        put("shift", Raylib.KEY_LEFT_SHIFT)
        put("ctrl", Raylib.KEY_LEFT_CONTROL)
        put("left", Raylib.KEY_LEFT)
        put("right", Raylib.KEY_RIGHT)
        put("arrowup", Raylib.KEY_UP)
        put("arrowdown", Raylib.KEY_DOWN)
        put("up_arrow", Raylib.KEY_UP)
        put("down_arrow", Raylib.KEY_DOWN)
        for (i in 1..12) put("f$i", Raylib.KEY_F1 + (i - 1))
    }

    fun codeFor(name: String): Int? = names[name.trim().lowercase()]

    /** Current bindings as `config.json` key names, for [terrablock.core.Cfg.save]. */
    fun snapshot(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((action, getter) in actions) out[action] = nameFor(getter())
        return out
    }

    fun nameFor(code: Int): String =
        names.entries.firstOrNull { it.value == code }?.key ?: code.toString()

    /** Applies the optional `keys` block from a config file. */
    fun load(path: Path) {
        if (!Files.isRegularFile(path)) return
        try {
            val root = Json.parseObject(Files.readString(path))
            val keys = root.obj("keys") ?: return
            for ((action, raw) in keys) {
                val name = raw.asString() ?: continue
                val code = codeFor(name) ?: continue
                when (action) {
                    "left" -> left = code
                    "right" -> right = code
                    "up" -> up = code
                    "down" -> down = code
                    "jump" -> jump = code
                    "inventory" -> inventory = code
                    "station" -> station = code
                    "interact" -> interact = code
                    "drop" -> drop = code
                    "eat" -> eat = code
                    "layer" -> layer = code
                    "save" -> save = code
                    "load" -> load = code
                    "pause" -> pause = code
                    "debug" -> debug = code
                    "ghost" -> ghost = code
                    "commands" -> commands = code
                    "chat" -> chat = code
                    "resetWorld" -> resetWorld = code
                    "quitToMenu" -> quitToMenu = code
                }
            }
        } catch (e: Exception) {
            System.err.println("[keys] ${path.fileName}: ${e.message}")
        }
    }

    /** Number keys 1..9 and 0 map to hotbar slots 1..10. */
    fun hotbarSlotForKey(code: Int): Int? = when (code) {
        Raylib.KEY_ONE -> 1
        Raylib.KEY_TWO -> 2
        Raylib.KEY_THREE -> 3
        Raylib.KEY_FOUR -> 4
        Raylib.KEY_FIVE -> 5
        Raylib.KEY_SIX -> 6
        Raylib.KEY_SEVEN -> 7
        Raylib.KEY_EIGHT -> 8
        Raylib.KEY_NINE -> 9
        Raylib.KEY_ZERO -> 10
        else -> null
    }
}
