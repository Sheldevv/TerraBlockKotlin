package terrablock.core

import terrablock.core.use

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.jar.JarFile

/**
 * Portable directory layout.
 *
 * * Running from source (or with `-Dterrablock.dataDir=...`): `assets/` is read
 *   straight from the project so contributors can edit textures and see them.
 * * Running the packaged jar: bundled assets are extracted once into the user
 *   data directory, which is also where saves, config, mods and data packs live.
 *
 * Locations: `~/.terrablock` (Linux), `%APPDATA%/TerraBlock` (Windows),
 * `~/Library/Application Support/TerraBlock` (macOS).
 */
object GameDirs {

    /** Data directory, created on first use. */
    val dataDir: Path by lazy { resolveDataDir() }

    val saves: Path get() = dataDir.resolve("saves")

    val mods: Path get() = dataDir.resolve("mods")

    val dataPacks: Path get() = dataDir.resolve("data")

    val configFile: Path get() = dataDir.resolve("config.json")

    /** Root folder holding `blocks/`, `items/`, … . */
    val assets: Path by lazy { resolveAssets() }

    private fun resolveDataDir(): Path {
        val override = System.getProperty("terrablock.dataDir")
        val path = if (override != null) {
            Paths.get(override)
        } else {
            val os = System.getProperty("os.name").lowercase()
            val home = Paths.get(System.getProperty("user.home"))
            when {
                os.contains("win") -> Paths.get(
                    System.getenv("APPDATA") ?: home.toString(),
                    "TerraBlock",
                )
                os.contains("mac") -> home.resolve("Library/Application Support/TerraBlock")
                else -> home.resolve(".terrablock")
            }
        }
        createDirectories(path)
        return path
    }

    /** Ensures the writable subdirectories exist. */
    fun ensureLayout() {
        createDirectories(dataDir)
        createDirectories(saves)
        createDirectories(mods)
        createDirectories(dataPacks)
    }

    private fun createDirectories(path: Path) {
        try {
            Files.createDirectories(path)
        } catch (e: Exception) {
            System.err.println("[paths] cannot create $path: ${e.message}")
        }
    }

    private fun resolveAssets(): Path {
        // 1. Project checkout (working directory or one level up).
        for (candidate in listOf(Paths.get("assets"), Paths.get("..", "assets"))) {
            if (Files.isDirectory(candidate.resolve("blocks"))) {
                return candidate.toAbsolutePath().normalize()
            }
        }
        // 2. Next to the executable. `make release` stages a copy in
        //    build/native/assets so the binary works without touching the data dir.
        executableDir()?.let { dir ->
            val candidate = dir.resolve("assets")
            if (Files.isDirectory(candidate.resolve("blocks"))) return candidate
        }
        // 3. Extracted copy in the data directory, unpacked from the classpath.
        val target = dataDir.resolve("assets")
        if (Files.isDirectory(target.resolve("blocks"))) return target
        extractBundledAssets(target)
        return target
    }

    /** Directory holding the running executable, if the platform exposes it. */
    private fun executableDir(): Path? = try {
        ProcessHandle.current().info().command().orElse(null)
            ?.let { Paths.get(it).toAbsolutePath().normalize().parent }
    } catch (e: Exception) {
        null
    }

    /**
     * Copies the bundled sprites to [target] so Raylib can load them from disk.
     *
     * Preference order matters for native images: a GraalVM executable has no jar
     * and no code source, so it can only be unpacked through the classpath index
     * (`assets/index.txt`, generated at build time). Jars and Gradle output still
     * use the direct walk, which also keeps working for older builds.
     */
    private fun extractBundledAssets(target: Path) {
        createDirectories(target)
        val fromIndex = copyFromClasspathIndex(target)
        if (fromIndex > 0) {
            println("[assets] extracted $fromIndex files to $target")
            return
        }
        val fromSource = copyFromCodeSource(target)
        if (fromSource > 0) {
            println("[assets] extracted $fromSource files to $target")
            return
        }
        System.err.println("[assets] no bundled assets found; textures will use fallbacks")
    }

    /** Reads every path listed in `assets/index.txt` and copies it out. -1 = no index. */
    private fun copyFromClasspathIndex(target: Path): Int {
        val loader = GameDirs::class.java.classLoader
        val index = try {
            loader.getResourceAsStream("assets/index.txt")
        } catch (e: Exception) {
            null
        } ?: return -1

        val names = ArrayList<String>()
        val reader = java.io.BufferedReader(java.io.InputStreamReader(index, "UTF-8"))
        while (true) {
            val line = reader.readLine() ?: break
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) names += trimmed
        }
        reader.close()
        var count = 0
        for (name in names) {
            val input = loader.getResourceAsStream("assets/$name") ?: continue
            val out = target.resolve(name)
            try {
                out.parent?.let { Files.createDirectories(it) }
                input.use { Files.copy(it, out, StandardCopyOption.REPLACE_EXISTING) }
                count++
            } catch (e: Exception) {
                System.err.println("[assets] $name: ${e.message}")
            }
        }
        return count
    }

    /**
     * Copies from the jar, or from `build/resources/main/assets` during development.
     *
     * Only a VM can inspect its own code source, so the desktop entry point
     * installs [assetsSource]; the browser leaves it null and is pruned away
     * (TeaVM has no `Class.getProtectionDomain`).
     */
    var assetsSource: ((Path) -> Int)? = null

    private fun copyFromCodeSource(target: Path): Int {
        val source = assetsSource ?: return 0
        return try {
            source(target)
        } catch (e: Exception) {
            System.err.println("[assets] extraction failed: ${e.message}")
            0
        }
    }

    /** Loads `config.json`, preferring the working directory for development. */
    fun loadConfig(): Boolean {
        val local = Paths.get("config.json")
        if (Files.isRegularFile(local)) {
            if (Cfg.load(local)) return true
        }
        return Cfg.load(configFile)
    }
}
