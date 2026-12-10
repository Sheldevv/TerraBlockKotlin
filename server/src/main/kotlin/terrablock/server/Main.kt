package terrablock.server

import terrablock.core.Cfg
import terrablock.core.GameDirs
import terrablock.core.systems.Content
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.system.exitProcess

/**
 * Headless TerraBlock server.
 *
 * ```
 * java -jar TerraBlock-server.jar [seed] [port]
 * ```
 *
 * The original server drew a LÖVE window; this build runs on a plain terminal
 * so it can live on a VPS or in a container with no display at all. It prints a
 * live status line plus chat, and accepts a few operator commands on stdin.
 */
object Main {

    private val consoleCommands = ConcurrentLinkedQueue<String>()

    @JvmStatic
    fun main(args: Array<String>) {
        GameDirs.ensureLayout()
        GameDirs.loadConfig()

        val seed = args.getOrNull(0)?.let { parseSeed(it) } ?: Cfg.defaultSeed
        val port = args.getOrNull(1)?.let { parsePort(it) } ?: Cfg.defaultPort

        Content.writeDefaultConfig()
        // Core mods pre-init, then packs, then mod init: the same order as the
        // client, so a block behaves identically on both sides.
        terrablock.core.modapi.ModLoader.prepare()
        Content.loadAll()
        terrablock.core.modapi.ModLoader.init()
        terrablock.core.systems.Registry.seedVanilla()

        val host = Host()
        host.eventSink = { println(it) }

        val error = host.start(seed, port)
        if (error != null) {
            System.err.println("Could not start TerraBlock server: $error")
            exitProcess(1)
        }

        printBanner(seed, port)
        startConsoleThread()
        Runtime.getRuntime().addShutdownHook(Thread { host.stop() })

        var last = System.nanoTime()
        var statusTimer = 0.0
        var uptime = 0.0

        try {
            while (host.running) {
                val now = System.nanoTime()
                var dt = (now - last) / 1_000_000_000.0
                last = now
                if (dt > 0.25) dt = 0.25
                uptime += dt

                host.update(dt)
                drainConsole(host)

                statusTimer += dt
                if (statusTimer >= 5.0) {
                    statusTimer = 0.0
                    println(statusLine(host, uptime))
                }

                Thread.sleep(16)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            host.stop()
        }
    }

    private fun parseSeed(raw: String): Int {
        val seed = raw.toIntOrNull()
        if (seed == null || seed < 1) {
            System.err.println("Seed must be an integer between 1 and 2147483647")
            exitProcess(1)
        }
        return seed
    }

    private fun parsePort(raw: String): Int {
        val port = raw.toIntOrNull()
        if (port == null || port !in 1..65535) {
            System.err.println("Port must be an integer between 1 and 65535")
            exitProcess(1)
        }
        return port
    }

    private fun printBanner(seed: Int, port: Int) {
        println("==============================================")
        println(" TERRABLOCK SERVER")
        println("==============================================")
        println(" Listening on port : $port")
        println(" World seed        : $seed")
        println(" Data directory    : ${GameDirs.dataDir}")
        println(" Share this computer's LAN address and port.")
        println(" Commands: status | players | say <msg> | stop")
        println("==============================================")
    }

    private fun statusLine(host: Host, uptime: Double): String {
        val total = uptime.toLong()
        val hh = total / 3600
        val mm = (total % 3600) / 60
        val ss = total % 60
        return "[status] seed=${host.seed} port=${host.port} " +
            "players=${host.playerCount()}/${Cfg.maxClients} mobs=${host.mobCount()} " +
            "uptime=%02d:%02d:%02d".format(hh, mm, ss)
    }

    private fun startConsoleThread() {
        val thread = Thread({
            try {
                val reader = BufferedReader(InputStreamReader(System.`in`))
                while (true) {
                    val line = reader.readLine() ?: break
                    consoleCommands.add(line)
                }
            } catch (_: Exception) {
                // No interactive console (service managers, nohup, containers).
            }
        }, "terrablock-console")
        thread.isDaemon = true
        thread.start()
    }

    private fun drainConsole(host: Host) {
        while (true) {
            val line = consoleCommands.poll() ?: return
            when {
                line.isBlank() -> Unit
                line.equals("stop", true) || line.equals("quit", true) || line.equals("exit", true) ->
                    host.stop()
                line.equals("status", true) ->
                    println(
                        "players=${host.playerCount()} mobs=${host.mobCount()} " +
                            "names=${host.peerNames().joinToString(",").ifEmpty { "-" }}",
                    )
                line.equals("players", true) ->
                    println("connected: ${host.peerNames().joinToString(", ").ifEmpty { "none" }}")
                line.startsWith("say ", true) -> host.say(line.substring(4))
                line.equals("help", true) -> println("status | players | say <msg> | stop")
                else -> println("unknown command: $line (try: help)")
            }
        }
    }
}
