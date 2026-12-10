package terrablock.core.jvm

import terrablock.core.DesktopHooks
import terrablock.core.GameDirs
import terrablock.core.modapi.ModLoader
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.jar.JarFile

/**
 * The parts of asset and mod discovery that only a real VM can do: asking the
 * running program where its own jar or classes directory lives.
 *
 * Kept in its own file so the browser build simply never reaches it (TeaVM has
 * no `Class.getProtectionDomain`) and prunes the whole class.
 */
object JvmPlatform {

    /** Installs the VM-only hooks. Call once, before anything reads assets. */
    fun install() {
        GameDirs.assetsSource = ::copyCodeSource
        ModLoader.sourceLocator = ::sourceLabel
        DesktopHooks.openFolder = ::openFolder
    }

    private fun openFolder(path: String): Boolean = try {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val command = when {
            os.contains("win") -> listOf("explorer", path)
            os.contains("mac") -> listOf("open", path)
            else -> listOf("xdg-open", path)
        }
        val process = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        // Do not leak children: the opener exits once the file manager owns the window.
        process.onExit()
        true
    } catch (e: Exception) {
        false
    }

    private fun codeSource(): File? = try {
        val location = JvmPlatform::class.java.protectionDomain?.codeSource?.location
        if (location == null) null else File(location.toURI())
    } catch (e: Exception) {
        null
    }

    /** Copies `assets/` out of the running jar (or classes dir) into [target]. */
    private fun copyCodeSource(target: Path): Int {
        val source = codeSource() ?: return 0
        return when {
            source.isFile -> JarFile(source).use { jar ->
                var count = 0
                for (entry in jar.entries()) {
                    if (entry.isDirectory || !entry.name.startsWith("assets/")) continue
                    val out = target.resolve(entry.name.removePrefix("assets/"))
                    out.parent?.let { Files.createDirectories(it) }
                    jar.getInputStream(entry).use { input ->
                        Files.copy(input, out, StandardCopyOption.REPLACE_EXISTING)
                    }
                    count++
                }
                count
            }

            source.isDirectory -> {
                val root = source.toPath().resolve("assets")
                if (!Files.isDirectory(root)) return 0
                var count = 0
                Files.walk(root).use { walk ->
                    walk.filter { Files.isRegularFile(it) }.forEach { file ->
                        val out = target.resolve(root.relativize(file).toString())
                        out.parent?.let { Files.createDirectories(it) }
                        Files.copy(file, out, StandardCopyOption.REPLACE_EXISTING)
                        count++
                    }
                }
                count
            }

            else -> 0
        }
    }

    /** File name a mod class came from, e.g. `cool-mod.jar`. */
    private fun sourceLabel(type: Class<*>): String? = try {
        val from = type.protectionDomain?.codeSource?.location?.path
        if (from == null) null else Path.of(from).fileName.toString()
    } catch (e: Exception) {
        null
    }
}
