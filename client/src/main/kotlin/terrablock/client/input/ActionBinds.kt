package terrablock.client.input

import com.raylib.Raylib
import terrablock.core.util.Json
import terrablock.core.util.asString
import terrablock.core.util.obj
import java.nio.file.Files
import java.nio.file.Path

/**
 * What breaks, places and picks blocks: a mouse button or a keyboard key.
 *
 * A binding is a name. `left`, `right` and `middle` are the mouse buttons; any
 * other name is a key [KeyBinds] knows (`g`, `f`, `space`, `f5`, ...). The
 * Settings screen edits these and [terrablock.client.Prefs] stores them in
 * `config.json` under `mouse`.
 */
object ActionBinds {

    var place = "left"
    var breakBlock = "right"
    var pick = "middle"

    /** Actions in the order the Settings screen lists them. */
    val actions: Map<String, () -> String> = linkedMapOf(
        "place" to { place },
        "break" to { breakBlock },
        "pick" to { pick },
    )

    val mouseNames = listOf("left", "right", "middle")

    fun isMouse(bind: String): Boolean = bind in mouseNames

    fun mouseCode(bind: String): Int = when (bind) {
        "right" -> 1
        "middle" -> 2
        else -> 0
    }

    fun keyCode(bind: String): Int = if (isMouse(bind)) -1 else KeyBinds.codeFor(bind) ?: -1

    fun label(bind: String): String = bind.uppercase()

    /** True while the binding is held down, mouse or key. */
    fun held(bind: String): Boolean =
        if (isMouse(bind)) {
            Raylib.IsMouseButtonDown(mouseCode(bind))
        } else {
            val code = keyCode(bind)
            code >= 0 && Raylib.IsKeyDown(code)
        }

    /** True on the frame the binding goes down, mouse or key. */
    fun pressed(bind: String): Boolean =
        if (isMouse(bind)) {
            Raylib.IsMouseButtonPressed(mouseCode(bind))
        } else {
            val code = keyCode(bind)
            code >= 0 && Raylib.IsKeyPressed(code)
        }

    /** True only for key bindings, used by the keyboard path. */
    fun keyHit(bind: String): Boolean {
        val code = keyCode(bind)
        return code >= 0 && Raylib.IsKeyPressed(code)
    }

    fun placeHeld(): Boolean = held(place)

    fun breakHeld(): Boolean = held(breakBlock)

    /** [terrablock.core.systems.Mining.blockAction] numbering for a mouse button. */
    fun actionForMouse(button: Int): Int = when (button) {
        mouseCode(place) -> 1
        mouseCode(breakBlock) -> 2
        mouseCode(pick) -> 3
        else -> 0
    }

    /**
     * Assigns one action. A mouse button is unique: the action that owned it
     * takes this action's old binding. Keys may repeat.
     */
    fun assign(action: String, bind: String) {
        val previous = when (action) {
            "place" -> place
            "break" -> breakBlock
            "pick" -> pick
            else -> return
        }
        if (previous == bind) return
        if (isMouse(bind)) {
            if (action != "place" && place == bind) place = previous
            if (action != "break" && breakBlock == bind) breakBlock = previous
            if (action != "pick" && pick == bind) pick = previous
        }
        when (action) {
            "place" -> place = bind
            "break" -> breakBlock = bind
            "pick" -> pick = bind
        }
    }

    fun resetDefaults() {
        place = "left"
        breakBlock = "right"
        pick = "middle"
    }

    fun snapshot(): Map<String, String> = linkedMapOf(
        "place" to place,
        "break" to breakBlock,
        "pick" to pick,
    )

    /** Applies the optional `mouse` block from a config file. */
    fun load(path: Path) {
        if (!Files.isRegularFile(path)) return
        try {
            val mouse = Json.parseObject(Files.readString(path)).obj("mouse") ?: return
            for ((action, raw) in mouse) {
                val name = raw.asString()?.trim()?.lowercase() ?: continue
                if (!isMouse(name) && KeyBinds.codeFor(name) == null) continue
                when (action) {
                    "place" -> place = name
                    "break" -> breakBlock = name
                    "pick" -> pick = name
                }
            }
        } catch (e: Exception) {
            System.err.println("[mouse] ${path.fileName}: ${e.message}")
        }
    }
}
