package terrablock.client

import terrablock.client.input.KeyBinds
import terrablock.client.input.ActionBinds
import terrablock.client.input.Touch
import terrablock.client.render.Theme
import terrablock.core.Cfg
import terrablock.core.GameDirs
import terrablock.core.S
import terrablock.core.util.Json
import terrablock.core.util.asBool
import terrablock.core.util.bool
import terrablock.core.util.dbl
import terrablock.core.util.obj
import terrablock.core.util.str
import java.nio.file.Files

/**
 * The part of `config.json` the Settings screen owns: keybinds plus the display
 * options.
 *
 * Written on every change, so the choices survive a restart — and in the browser
 * they survive a page reload, because the web build persists its files.
 */
object Prefs {

    private val scaleModes = setOf("auto", "small", "normal", "large")

    /** Applies the saved display options and mouse buttons. Call after [Cfg.load]. */
    fun load() {
        val path = GameDirs.configFile
        ActionBinds.load(path)
        if (!Files.isRegularFile(path)) return
        try {
            val ui = Json.parseObject(Files.readString(path)).obj("ui") ?: return
            ui.str("scale")?.let { if (it in scaleModes) Theme.setScaleMode(it) }
            S.debugMode = ui["debug"].asBool(S.debugMode)
            ui.obj("touch")?.let { t ->
                Touch.scale = t.dbl("scale", Touch.scale.toDouble()).toFloat().coerceIn(0.75f, 1.4f)
                Touch.opacity = t.dbl("opacity", Touch.opacity.toDouble()).toFloat().coerceIn(0.25f, 0.95f)
                Touch.showMine = t.bool("showMine", Touch.showMine)
                Touch.showPick = t.bool("showPick", Touch.showPick)
                Touch.showJump = t.bool("showJump", Touch.showJump)
                Touch.showChat = t.bool("showChat", Touch.showChat)
                Touch.setLeftHanded(t.bool("leftHanded", Touch.leftHanded))
            }
        } catch (e: Exception) {
            System.err.println("[config] ui: ${e.message}")
        }
    }

    /** Stores the current keybinds, mouse buttons and display options. */
    fun save() {
        Cfg.save(
            GameDirs.configFile,
            KeyBinds.snapshot(),
            linkedMapOf(
                "scale" to Theme.scaleMode,
                "debug" to S.debugMode,
                "touch" to linkedMapOf(
                    "scale" to Touch.scale.toDouble(),
                    "opacity" to Touch.opacity.toDouble(),
                    "leftHanded" to Touch.leftHanded,
                    "showMine" to Touch.showMine,
                    "showPick" to Touch.showPick,
                    "showJump" to Touch.showJump,
                    "showChat" to Touch.showChat,
                ),
            ),
            ActionBinds.snapshot(),
        )
    }
}
