package terrablock.core.modapi

import terrablock.core.use

import terrablock.core.GameDirs
import terrablock.core.systems.Ticks
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.ServiceLoader

/**
 * Loads core mods from `mods/<name>.jar`.
 *
 * All jars go on one classloader so mods can depend on each other; entries are
 * found with [ServiceLoader], which means a mod jar only has to contain its
 * classes and a `META-INF/services/terrablock.core.modapi.CoreMod` file. A jar
 * that fails is reported and skipped instead of taking the game down with it.
 *
 * Two phases keep load order predictable: [prepare] runs `onPreInit` before the
 * data packs, [init] runs `onInit` and the tick hooks after them.
 */
object ModLoader {

    /** One loaded jar, as shown in the Mods screen. */
    class Entry(val mod: CoreMod, val source: String) {
        val id: String get() = mod.id
        val name: String get() = mod.name
        val version: String get() = mod.version
        var error: String? = null
        var enabled: Boolean = true
        var failures: Int = 0
    }

    val loaded = ArrayList<Entry>()

    private var classLoader: URLClassLoader? = null
    private var prepared = false
    private var initialised = false
    private val reported = HashSet<String>()

    fun modsDir(): Path = GameDirs.mods

    /** Scans the mods folder and runs `onPreInit` for every entry. */
    fun prepare() {
        if (prepared) return
        prepared = true
        val dir = modsDir()
        if (!Files.isDirectory(dir)) return
        val jars = try {
            Files.list(dir).use { stream ->
                stream.filter { it.fileName.toString().lowercase().endsWith(".jar") }.toList()
            }
        } catch (e: Exception) {
            println("[mods] cannot scan $dir: ${e.message}")
            return
        }
        if (jars.isEmpty()) return

        val loader = try {
            URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), ModLoader::class.java.classLoader)
        } catch (e: Exception) {
            println("[mods] classloader failed: ${e.message}")
            return
        }
        classLoader = loader

        val found = try {
            ServiceLoader.load(CoreMod::class.java, loader).toList()
        } catch (e: Throwable) {
            println("[mods] ${e.message}")
            emptyList()
        }
        for (mod in found.sortedBy { it.id }) {
            val entry = Entry(mod, sourceOf(mod, jars))
            loaded += entry
            try {
                mod.onPreInit(ModRegistry(mod.id))
                println("[mods] ${mod.id} ${mod.version} (${entry.source})")
            } catch (e: Throwable) {
                entry.error = e.message ?: e::class.java.simpleName
                entry.enabled = false
                println("[mods] ${mod.id} pre-init failed: ${entry.error}")
            }
        }
    }

    /** Runs `onInit` and registers the tick hooks. Safe to call once. */
    fun init() {
        if (initialised) return
        initialised = true
        for (entry in loaded) {
            if (!entry.enabled) continue
            try {
                entry.mod.onInit(ModRegistry(entry.id))
            } catch (e: Throwable) {
                entry.error = e.message ?: e::class.java.simpleName
                entry.enabled = false
                println("[mods] ${entry.id} init failed: ${entry.error}")
            }
        }
        Ticks.register(::tickMods)
    }

    /**
     * One tick for every enabled mod. A mod that throws repeatedly is disabled
     * so a broken mod cannot stall the world.
     */
    fun tickMods() {
        for (entry in loaded) {
            if (!entry.enabled) continue
            try {
                entry.mod.onTick()
            } catch (e: Throwable) {
                entry.failures++
                if (entry.failures == 1 || entry.failures % 100 == 0) {
                    println("[mods] ${entry.id} tick failed (${entry.failures}): ${e.message}")
                }
                if (entry.failures >= 200) {
                    entry.enabled = false
                    entry.error = "disabled after ${entry.failures} tick failures"
                    println("[mods] ${entry.id} disabled: too many tick failures")
                }
            }
        }
    }

    fun active(): List<Entry> = loaded.filter { it.enabled }

    /** Installed by the desktop entry point; the browser has no code source. */
    var sourceLocator: ((Class<*>) -> String?)? = null

    private fun sourceOf(mod: CoreMod, jars: List<Path>): String {
        val from = sourceLocator?.invoke(mod::class.java)
        if (from != null) return from
        val name = mod::class.java.name.replace('.', '/') + ".class"
        for (jar in jars) {
            try {
                java.util.zip.ZipFile(jar.toFile()).use { zip -> if (zip.getEntry(name) != null) return jar.fileName.toString() }
            } catch (_: Exception) {
            }
        }
        return "classpath"
    }

    /** Shuts the classloader down; called on a clean quit. */
    fun shutdown() {
        try {
            classLoader?.close()
        } catch (_: Exception) {
        }
        classLoader = null
        loaded.clear()
        prepared = false
        initialised = false
    }

    internal fun reportOnce(key: String, message: String) {
        if (reported.add(key)) println(message)
    }
}
