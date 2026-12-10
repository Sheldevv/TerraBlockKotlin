package terrablock.client.modapi

import terrablock.core.use

import terrablock.core.GameDirs
import terrablock.core.S
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.ServiceLoader

/**
 * A client mod: draw and input on top of the shipped HUD.
 *
 * Client mods are loaded from the same `mods/<name>.jar` folder as core mods, but
 * only the client scans for them, so the same jar can ship a core part, a
 * client part, or both. Nothing here affects world rules — the client never
 * owns the world.
 */
interface ClientMod {
    val id: String
    val name: String get() = id
    val version: String get() = "1.0"

    /** Called once after the client is ready, before a world is opened. */
    fun onInit() {}

    /** Drawn after the HUD. Coordinates are screen pixels at the current scale. */
    fun onDrawHud(sw: Float, sh: Float) {}

    /** Return true to claim the key so no game binding sees it. */
    fun onKey(key: Int): Boolean = false
}

/** Discovery and dispatch for [ClientMod]s. */
object ClientMods {

    class Entry(val mod: ClientMod, val source: String) {
        var error: String? = null
        var enabled = true
    }

    val loaded = ArrayList<Entry>()
    private var classLoader: URLClassLoader? = null
    private var started = false

    fun init() {
        if (started) return
        started = true
        val dir = GameDirs.mods
        if (!Files.isDirectory(dir)) return
        val jars = try {
            Files.list(dir).use { stream ->
                stream.filter { it.fileName.toString().lowercase().endsWith(".jar") }.toList()
            }
        } catch (_: Exception) {
            return
        }
        if (jars.isEmpty()) return
        classLoader = try {
            URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), ClientMods::class.java.classLoader)
        } catch (_: Exception) {
            return
        }
        val found = try {
            ServiceLoader.load(ClientMod::class.java, classLoader).toList()
        } catch (e: Throwable) {
            println("[mods] client: ${e.message}")
            emptyList()
        }
        for (mod in found.sortedBy { it.id }) {
            val entry = Entry(mod, "jar")
            loaded += entry
            try {
                mod.onInit()
                println("[mods] client ${mod.id} ${mod.version}")
            } catch (e: Throwable) {
                entry.enabled = false
                entry.error = e.message
                println("[mods] client ${mod.id} failed: ${e.message}")
            }
        }
    }

    fun drawHud(sw: Float, sh: Float) {
        if (loaded.isEmpty() || S.gameState != terrablock.core.GameState.PLAYING) return
        for (entry in loaded) {
            if (!entry.enabled) continue
            try {
                entry.mod.onDrawHud(sw, sh)
            } catch (e: Throwable) {
                disable(entry, e)
            }
        }
    }

    fun handleKey(key: Int): Boolean {
        for (entry in loaded) {
            if (!entry.enabled) continue
            val claimed = try {
                entry.mod.onKey(key)
            } catch (e: Throwable) {
                disable(entry, e)
                false
            }
            if (claimed) return true
        }
        return false
    }

    private fun disable(entry: Entry, e: Throwable) {
        entry.enabled = false
        entry.error = e.message
        println("[mods] client ${entry.mod.id} disabled: ${e.message}")
    }
}
