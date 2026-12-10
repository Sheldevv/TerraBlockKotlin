package terrablock.core.network

import terrablock.core.Cfg
import terrablock.core.GameState
import terrablock.core.S
import terrablock.core.entities.BlockEntity
import terrablock.core.entities.BlockEntities
import terrablock.core.systems.Logic
import terrablock.core.world.Chunks
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class RemotePlayer(val id: Int) {
    var name: String = "Player"
    var x = 0.0
    var y = 0.0
    var w = 32.0
    var h = 32.0
    var facing = 1
    var hurt = 0.0
}

class ChatMessage(val name: String, val text: String)

class ChatToast(val name: String, val text: String, var timer: Double)

/**
 * Multiplayer client.
 *
 * Reads and writes run on their own threads so the game loop never blocks; all
 * state that the UI touches is only mutated from [update], on the game thread.
 */
object NetClient {

    var active = false
        private set
    var connected = false
        private set
    var applyingRemote = false
    var id: Int = 0

    val players = LinkedHashMap<Int, RemotePlayer>()
    val chatMessages = ArrayList<ChatMessage>()
    val chatToasts = ArrayList<ChatToast>()
    var chatRevision = 0
        private set
    var status = ""

    var chatOpen = false
    var chatText = ""
    var chatSkipNextText = false
    var chatScroll = 0

    private var socket: Socket? = null
    private var output: OutputStream? = null
    private var readerThread: Thread? = null
    private var writerThread: Thread? = null
    private val inbox = ConcurrentLinkedQueue<String>()
    private val outbox = LinkedBlockingQueue<String>()
    private var positionTimer = 0.0
    private var pendingMobs: LinkedHashMap<Int, terrablock.core.model.Enemy>? = null
    private var readerError: String? = null

    private const val MAX_LINE = 4096

    // ------------------------------------------------------------ lifecycle --
    fun connect(addressIn: String, portIn: Int, playerName: String): Pair<Boolean, String?> {
        if (active) return false to "Already connecting to a server"
        val address = addressIn.trim()
        if (address.isEmpty() || address.length > 253) return false to "Enter a valid server address"
        if (portIn !in 1..65535) return false to "Port must be between 1 and 65535"

        return try {
            val sock = Socket()
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(address, portIn), 3000)
            sock.soTimeout = 0
            socket = sock
            output = sock.getOutputStream()

            active = true
            connected = false
            status = "Connecting..."
            players.clear()
            chatMessages.clear()
            chatToasts.clear()
            chatScroll = 0
            chatRevision += 1
            readerError = null

            queue(Protocol.line("JOIN", Protocol.name(playerName)))

            readerThread = Thread({ readLoop(sock) }, "terrablock-net-reader").apply {
                isDaemon = true
                start()
            }
            writerThread = Thread({ writeLoop(sock) }, "terrablock-net-writer").apply {
                isDaemon = true
                start()
            }
            true to null
        } catch (e: Exception) {
            closeQuietly()
            false to (e.message ?: "Could not connect to server")
        }
    }

    private fun readLoop(sock: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            while (true) {
                val line = reader.readLine() ?: break
                if (line.length > MAX_LINE) {
                    readerError = "Invalid server message"
                    break
                }
                inbox.add(line)
            }
            if (readerError == null) readerError = "Connection closed"
        } catch (e: Exception) {
            if (readerError == null) readerError = e.message ?: "Connection closed"
        }
    }

    private fun writeLoop(sock: Socket) {
        try {
            val out = sock.getOutputStream()
            while (true) {
                val line = outbox.poll(500, TimeUnit.MILLISECONDS) ?: continue
                out.write(line.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        } catch (_: InterruptedException) {
            // Normal shutdown.
        } catch (e: Exception) {
            if (readerError == null) readerError = e.message ?: "Connection closed"
        }
    }

    fun disconnect() {
        closeQuietly()
        status = ""
    }

    private fun closeQuietly() {
        active = false
        connected = false
        players.clear()
        chatOpen = false
        chatText = ""
        pendingMobs = null
        outbox.clear()
        inbox.clear()
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        output = null
        readerThread = null
        writerThread = null
    }

    private fun fail(message: String) {
        val wasActive = active
        val wasPlaying = S.gameState == GameState.PLAYING
        closeQuietly()
        status = message
        if (wasActive && wasPlaying) {
            S.gameState = GameState.MENU
            S.paused = false
            S.showMsg("Multiplayer disconnected: $message", 4.0)
        }
    }

    private fun queue(line: String) {
        outbox.add(line)
    }

    // --------------------------------------------------------------- update --
    fun update(dt: Double) {
        for (i in chatToasts.indices.reversed()) {
            val toast = chatToasts[i]
            toast.timer -= dt
            if (toast.timer <= 0) chatToasts.removeAt(i)
        }

        readerError?.let { error ->
            readerError = null
            if (active) {
                fail(error)
                return
            }
        }
        if (!active) return

        var processed = 0
        while (processed < 512) {
            val line = inbox.poll() ?: break
            processed++
            handleLine(line)
            if (!active) return
        }

        if (connected) {
            positionTimer -= dt
            if (positionTimer <= 0) {
                S.player?.let {
                    queue(Protocol.line("POS", it.x, it.y, it.facing))
                }
                positionTimer = 0.05
            }
        }
    }

    // ----------------------------------------------------------- line input --
    private fun handleLine(line: String) {
        val f = Protocol.fields(line)
        when (f.firstOrNull()) {
            "WELCOME" -> {
                val newId = Protocol.int(f.getOrNull(1), 1, 1_000_000)
                val seed = Protocol.int(f.getOrNull(2), 1, Int.MAX_VALUE)
                if (newId == null || seed == null) {
                    fail("Invalid server welcome")
                    return
                }
                id = newId
                S.worldSettings.seed = seed
                S.worldSettings.mode = if (f.getOrNull(3) == "creative") "creative" else "survival"
                S.worldSettings.hostiles = f.getOrNull(4) == "1"
                S.creativeMode = S.worldSettings.mode == "creative"
                S.hostilesEnabled = S.worldSettings.hostiles
                pendingMobs = null
                Chunks.resetWorld(seed)
            }

            "EDIT" -> applyEdit(f)

            "PLAYER" -> readPlayer(f, isPosition = false)
            "POS" -> readPlayer(f, isPosition = true)

            "LEFT" -> {
                val pid = Protocol.int(f.getOrNull(1), 1, 1_000_000) ?: return
                players.remove(pid)
            }

            "PSTATE" -> {
                val pid = Protocol.int(f.getOrNull(1), 1, 1_000_000) ?: return
                val health = Protocol.int(f.getOrNull(2), 0, 100) ?: return
                val hurt = Protocol.number(f.getOrNull(3), 0.0, 10.0) ?: return
                val player = S.player ?: return
                if (pid == id) {
                    player.health = health
                    player.hurt = hurt
                }
            }

            "MOBS_BEGIN" -> pendingMobs = LinkedHashMap()

            "MOB" -> if (pendingMobs != null) readMob(f)

            "MOBS_END" -> finishMobSnapshot()

            "CHAT" -> receiveChat(
                Protocol.name(f.getOrNull(1)),
                (f.getOrNull(2) ?: "").take(160),
                notify = true,
            )

            "CHAT_HISTORY" -> receiveChat(
                Protocol.name(f.getOrNull(1)),
                (f.getOrNull(2) ?: "").take(160),
                notify = false,
            )

            "READY" -> {
                connected = true
                status = ""
                positionTimer = 0.0
                S.gameState = GameState.PLAYING
                S.showMsg("Joined multiplayer world", 2.0)
            }

            "ERROR" -> {
                val message = f.getOrNull(1).orEmpty()
                fail(if (message.isNotEmpty()) message else "Server rejected the connection")
            }
        }
    }

    private fun applyEdit(f: List<String>) {
        val x = Protocol.int(f.getOrNull(1), -10_000_000, 10_000_000) ?: return
        val y = Protocol.int(f.getOrNull(2), -10_000_000, 10_000_000) ?: return
        val bgFlag = f.getOrNull(3)
        if (bgFlag != "0" && bgFlag != "1") return
        val background = bgFlag == "1"
        val blockType = f.getOrNull(4)?.takeIf { it != "-" }
        if (Math.floorMod(x, Cfg.GRID) != 0 || Math.floorMod(y, Cfg.GRID) != 0) return
        if (blockType != null && !S.blockDefs.containsKey(blockType)) return

        val k = S.key(x, y)
        val chunk = S.loadedChunks[S.chunkIdx(x)]
        applyingRemote = true
        val previousGenerating = S.generatingChunk
        S.generatingChunk = true
        try {
            if (chunk != null) {
                val old = if (background) chunk.bgBlocks[k] else chunk.blocks[k]
                Chunks.removeAt(x, y, background)
                if (old != null && !background) {
                    BlockEntities.destroy(x, y)
                    S.openDoors.remove(k)
                    if (Logic.isLogic(old.type)) Logic.onDestroy(x, y)
                }
                if (blockType != null) Chunks.place(x, y, blockType, background)
            }
        } finally {
            S.generatingChunk = previousGenerating
            applyingRemote = false
        }
        Chunks.remember(x, y, background, blockType)
    }

    private fun readPlayer(f: List<String>, isPosition: Boolean) {
        val pid = Protocol.int(f.getOrNull(1), 1, 1_000_000) ?: return
        val name = if (isPosition) null else Protocol.name(f.getOrNull(2))
        val base = if (isPosition) 2 else 3
        val x = Protocol.number(f.getOrNull(base), -1e7, 1e7) ?: return
        val y = Protocol.number(f.getOrNull(base + 1), -1e7, 1e7) ?: return
        val facing = Protocol.int(f.getOrNull(base + 2), -1, 1) ?: return
        if (facing != -1 && facing != 1) return
        if (pid == id) return

        val player = players.getOrPut(pid) { RemotePlayer(pid) }
        if (name != null) player.name = name
        player.x = x
        player.y = y
        player.facing = facing
    }

    private fun readMob(f: List<String>) {
        val mobId = Protocol.int(f.getOrNull(1), 1, 1_000_000_000) ?: return
        val kind = f.getOrNull(2) ?: return
        if (kind !in setOf("slime", "bat", "zombie", "blood")) return
        val x = Protocol.number(f.getOrNull(3), -1e7, 1e7) ?: return
        val y = Protocol.number(f.getOrNull(4), -1e7, 1e7) ?: return
        val w = Protocol.number(f.getOrNull(5), 1.0, 128.0) ?: return
        val h = Protocol.number(f.getOrNull(6), 1.0, 128.0) ?: return
        val health = Protocol.int(f.getOrNull(7), 0, 10_000) ?: return
        val maxHealth = Protocol.int(f.getOrNull(8), 1, 10_000) ?: return
        val hurt = Protocol.number(f.getOrNull(9), 0.0, 10.0) ?: return

        pendingMobs?.put(
            mobId,
            terrablock.core.model.Enemy(mobId, kind, x, y).also {
                it.w = w
                it.h = h
                it.health = health
                it.max = maxHealth
                it.hurt = hurt
            },
        )
    }

    private fun finishMobSnapshot() {
        val snapshot = pendingMobs?.values?.sortedBy { it.id } ?: emptyList()
        S.enemies.clear()
        S.enemies.addAll(snapshot)
        pendingMobs = null
    }

    private fun receiveChat(name: String, text: String, notify: Boolean) {
        chatMessages += ChatMessage(name, text)
        chatRevision += 1
        if (notify) {
            chatToasts += ChatToast(name, text, 6.0)
            if (chatToasts.size > 3) chatToasts.removeAt(0)
        }
    }

    // ------------------------------------------------------------- outgoing --
    fun blockEdit(x: Int, y: Int, background: Boolean, blockType: String?) {
        if (!connected || applyingRemote) return
        queue(Protocol.line("EDIT", x, y, if (background) 1 else 0, blockType ?: "-"))
    }

    fun attack() {
        if (!connected) return
        val player = S.player ?: return
        val damage = S.equippedTool()?.dmg ?: 3
        var nearest: terrablock.core.model.Enemy? = null
        var nearestDistance = Double.MAX_VALUE
        for (enemy in S.enemies) {
            val dx = enemy.centerX - player.centerX
            val dy = enemy.centerY - player.centerY
            val d = dx * dx + dy * dy
            if (d < 52 * 52 && d < nearestDistance) {
                nearest = enemy
                nearestDistance = d
            }
        }
        nearest?.let { queue(Protocol.line("ATTACK", it.id, damage)) }
    }

    fun blast(x: Int, y: Int) {
        if (connected) queue(Protocol.line("BLAST", x, y))
    }

    // ---------------------------------------------------------------- chat --
    fun openChat(): Boolean {
        if (!connected) return false
        chatOpen = true
        chatText = ""
        chatSkipNextText = true
        chatScroll = 0
        return true
    }

    fun chatScrollBy(delta: Int, visibleRows: Int, totalLines: Int) {
        if (!chatOpen) return
        val maxScroll = Math.max(0, totalLines - visibleRows)
        chatScroll = Math.max(0, Math.min(maxScroll, chatScroll + delta))
    }

    fun chatTextInput(text: String) {
        if (chatSkipNextText) {
            chatSkipNextText = false
            return
        }
        val clean = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
        val room = 160 - chatText.length
        if (room > 0) chatText += clean.take(room)
    }

    fun chatKeyPressed(key: Int, keyEnter: Int, keyBackspace: Int, keyEscape: Int): Boolean {
        if (!chatOpen) return false
        when (key) {
            keyBackspace -> chatText = chatText.dropLast(1)
            keyEnter -> {
                val message = chatText.map { if (it.isISOControl()) ' ' else it }
                    .joinToString("").trim()
                if (message.isNotEmpty()) queue(Protocol.line("CHAT", message))
                chatOpen = false
                chatText = ""
            }
            keyEscape -> {
                chatOpen = false
                chatText = ""
            }
        }
        return true
    }
}
