package terrablock.server

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.model.Damageable
import terrablock.core.network.Protocol
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel

/** A connected player. Implements [Damageable] so mob AI can target it. */
class Peer(val channel: SocketChannel, var key: SelectionKey?) : Damageable {
    var id = 0
    var name = "Player"
    var joined = false
    var facing = 1

    override var x = 0.0
    override var y = 0.0
    override var w = 32.0
    override var h = 32.0
    override var vx = 0.0
    override var vy = 0.0
    override var health = 100
    override var hurt = 0.0
    override var onGround = false

    val incoming = StringBuilder()
    val outgoing = ByteArrayOutputStream()
}

class ChatEntry(val name: String, val text: String)

/**
 * Multiplayer host.
 *
 * Single-threaded, non-blocking NIO selector — the direct equivalent of the
 * Lua server's `socket.select` loop, without needing a thread per client.
 */
class Host {

    private var selector: Selector? = null
    private var listener: ServerSocketChannel? = null
    private val peers = LinkedHashMap<SocketChannel, Peer>()
    private val players = LinkedHashMap<Int, Peer>()

    private val edits = LinkedHashMap<Pair<Int, Int>, EditedBlock>()
    private val chat = ArrayList<ChatEntry>()
    private var nextId = 1
    private var mobAccumulator = 0.0
    private var snapshotAccumulator = 0.0

    var seed: Int = Cfg.defaultSeed
        private set
    var port: Int = Cfg.defaultPort
        private set
    var running = false
        private set

    private class EditedBlock(
        val x: Int,
        val y: Int,
        val background: Boolean,
        val blockType: String?,
    )

    /** Callback for the console: chat, joins, leaves and errors. */
    var eventSink: ((String) -> Unit)? = null

    private fun log(message: String) {
        eventSink?.invoke(message) ?: println(message)
    }

    // ------------------------------------------------------------- lifecycle --
    /** Returns null on success, or an error message. */
    fun start(seedValue: Int, portValue: Int): String? {
        if (running) return "Server is already running"
        seed = seedValue
        port = portValue

        ServerWorld.start(seed)
        return try {
            val sel = Selector.open()
            val server = ServerSocketChannel.open()
            server.socket().bind(InetSocketAddress("0.0.0.0", port))
            server.configureBlocking(false)
            server.register(sel, SelectionKey.OP_ACCEPT)
            selector = sel
            listener = server
            running = true
            log("TerraBlock server listening on port $port (seed $seed)")
            null
        } catch (e: Exception) {
            running = false
            try {
                selector?.close()
            } catch (_: Exception) {
            }
            listener = null
            selector = null
            e.message ?: "Could not bind port $port"
        }
    }

    fun stop() {
        if (!running) return
        running = false
        for (peer in peers.values.toList()) closePeer(peer)
        peers.clear()
        players.clear()
        try {
            listener?.close()
        } catch (_: Exception) {
        }
        try {
            selector?.close()
        } catch (_: Exception) {
        }
        listener = null
        selector = null
        log("Server stopped")
    }

    // ---------------------------------------------------------------- update --
    fun update(dt: Double) {
        if (!running) return
        val sel = selector ?: return

        sel.selectNow()
        val iterator = sel.selectedKeys().iterator()
        while (iterator.hasNext()) {
            val key = iterator.next()
            iterator.remove()
            if (!key.isValid) continue
            when {
                key.isAcceptable -> accept()
                key.isReadable -> {
                    val peer = key.attachment() as? Peer
                    if (peer != null) readPeer(peer)
                }
            }
        }

        // Flush any queued output.
        for (peer in peers.values.toList()) flushPeer(peer)

        mobAccumulator += Math.min(dt, 0.25)
        while (mobAccumulator >= MOB_TICK) {
            ServerWorld.update(MOB_TICK, players.values.toList())
            mobAccumulator -= MOB_TICK
            snapshotAccumulator += MOB_TICK
            if (snapshotAccumulator >= SNAPSHOT_INTERVAL) {
                broadcastMobSnapshot()
                snapshotAccumulator = 0.0
            }
        }
    }

    private fun accept() {
        val server = listener ?: return
        while (true) {
            val channel = try {
                server.accept()
            } catch (_: IOException) {
                return
            } ?: return
            try {
                channel.configureBlocking(false)
                channel.setOption(java.net.StandardSocketOptions.TCP_NODELAY, true)
            } catch (e: IOException) {
                closeChannel(channel)
                continue
            }
            if (peers.size >= Cfg.maxClients) {
                try {
                    channel.write(ByteBuffer.wrap(Protocol.line("ERROR", "Server is full").toByteArray()))
                } catch (_: IOException) {
                }
                closeChannel(channel)
                continue
            }
            val key = channel.register(selector, SelectionKey.OP_READ)
            val peer = Peer(channel, key)
            key.attach(peer)
            peers[channel] = peer
        }
    }

    // ----------------------------------------------------------------- I/O --
    private fun readPeer(peer: Peer) {
        val buffer = ByteBuffer.allocate(8192)
        val read = try {
            peer.channel.read(buffer)
        } catch (e: IOException) {
            removePeer(peer)
            return
        }
        if (read < 0) {
            removePeer(peer)
            return
        }
        if (read == 0) return
        buffer.flip()
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        peer.incoming.append(String(bytes, Charsets.UTF_8))

        while (true) {
            val newline = peer.incoming.indexOf("\n")
            if (newline < 0) break
            val line = peer.incoming.substring(0, newline)
            peer.incoming.delete(0, newline + 1)
            handleLine(peer, line)
            if (!peers.containsKey(peer.channel)) return
        }
        if (peer.incoming.length > MAX_LINE_LENGTH) removePeer(peer)
    }

    private fun flushPeer(peer: Peer): Boolean {
        if (peer.outgoing.size() == 0) return true
        val data = peer.outgoing.toByteArray()
        val buffer = ByteBuffer.wrap(data)
        return try {
            peer.channel.write(buffer)
            peer.outgoing.reset()
            if (buffer.hasRemaining()) {
                // Partial write: keep the tail for the next selector pass.
                peer.outgoing.write(data, buffer.position(), buffer.remaining())
            }
            true
        } catch (e: IOException) {
            removePeer(peer)
            false
        }
    }

    private fun enqueue(peer: Peer, line: String) {
        if (line.isEmpty()) return
        peer.outgoing.write(line.toByteArray(Charsets.UTF_8))
        // Small messages go out immediately; large edits batches queue up.
        if (peer.outgoing.size() >= 16384) flushPeer(peer)
    }

    private fun broadcast(line: String, except: Peer? = null) {
        for (peer in peers.values.toList()) {
            if (peer.joined && peer !== except) enqueue(peer, line)
        }
    }

    private fun removePeer(peer: Peer) {
        if (peer.joined) {
            players.remove(peer.id)
            broadcast(Protocol.line("LEFT", peer.id))
            log("${peer.name} disconnected")
        }
        peers.remove(peer.channel)
        peer.key?.cancel()
        closeChannel(peer.channel)
    }

    private fun closePeer(peer: Peer) {
        peers.remove(peer.channel)
        closeChannel(peer.channel)
    }

    private fun closeChannel(channel: SocketChannel) {
        try {
            channel.close()
        } catch (_: IOException) {
        }
    }

    // ------------------------------------------------------------- protocol --
    private fun handleLine(peer: Peer, line: String) {
        if (line.length > MAX_LINE_LENGTH) {
            removePeer(peer)
            return
        }
        val fields = Protocol.fields(line)
        if (!peer.joined) {
            if (fields.firstOrNull() != "JOIN") {
                removePeer(peer)
                return
            }
            join(peer, fields)
            return
        }

        when (fields.firstOrNull()) {
            "POS" -> {
                val x = Protocol.number(fields.getOrNull(1), -MAX_COORDINATE.toDouble(), MAX_COORDINATE.toDouble())
                val y = Protocol.number(fields.getOrNull(2), -MAX_COORDINATE.toDouble(), MAX_COORDINATE.toDouble())
                val facing = Protocol.int(fields.getOrNull(3), -1, 1)
                if (x != null && y != null && (facing == -1 || facing == 1)) {
                    peer.x = x
                    peer.y = y
                    peer.facing = facing
                    broadcast(Protocol.line("POS", peer.id, x, y, facing), peer)
                }
            }

            "EDIT" -> acceptEdit(peer, fields)

            "ATTACK" -> {
                val mobId = Protocol.int(fields.getOrNull(1), 1, 1_000_000_000)
                val damage = Protocol.int(fields.getOrNull(2), 1, 100)
                if (mobId != null && damage != null) ServerWorld.attack(peer, mobId, damage)
            }

            "BLAST" -> {
                val x = Protocol.int(fields.getOrNull(1), -MAX_COORDINATE, MAX_COORDINATE)
                val y = Protocol.int(fields.getOrNull(2), -MAX_COORDINATE, MAX_COORDINATE)
                if (x != null && y != null) {
                    val dx = x + 16 - (peer.x + peer.w / 2)
                    val dy = y + 16 - (peer.y + peer.h / 2)
                    if (dx * dx + dy * dy <= 512 * 512) ServerWorld.damageEnemiesAt(x, y)
                }
            }

            "CHAT" -> broadcastChat(peer, fields.getOrNull(1))
        }
    }

    private fun join(peer: Peer, fields: List<String>) {
        peer.id = nextId++
        peer.name = Protocol.name(fields.getOrNull(1))
        peer.x = 0.0
        peer.y = 0.0
        peer.facing = 1
        peer.w = 32.0
        peer.h = 32.0
        peer.health = 100
        peer.hurt = 0.0
        peer.joined = true
        players[peer.id] = peer

        enqueue(
            peer,
            Protocol.line("WELCOME", peer.id, seed, "survival", if (S.hostilesEnabled) 1 else 0),
        )
        for (edit in edits.values) {
            enqueue(
                peer,
                Protocol.line("EDIT", edit.x, edit.y, if (edit.background) 1 else 0, edit.blockType ?: "-"),
            )
        }
        for (player in players.values) {
            if (player !== peer) {
                enqueue(peer, Protocol.line("PLAYER", player.id, player.name, player.x, player.y, player.facing))
            }
        }
        for (message in chat) {
            enqueue(peer, Protocol.line("CHAT_HISTORY", message.name, message.text))
        }
        enqueue(peer, Protocol.line("READY"))
        enqueueMobSnapshot(peer)
        broadcast(Protocol.line("PLAYER", peer.id, peer.name, peer.x, peer.y, peer.facing), peer)
        log("${peer.name} joined")
    }

    private fun acceptEdit(peer: Peer, fields: List<String>) {
        val x = Protocol.int(fields.getOrNull(1), -MAX_COORDINATE, MAX_COORDINATE) ?: return
        val y = Protocol.int(fields.getOrNull(2), -MAX_COORDINATE, MAX_COORDINATE) ?: return
        val bgFlag = fields.getOrNull(3)
        if (bgFlag != "0" && bgFlag != "1") return
        if (Math.floorMod(x, Cfg.GRID) != 0 || Math.floorMod(y, Cfg.GRID) != 0) return

        val rawType = fields.getOrNull(4)
        val blockType = if (rawType != null && rawType != "-") rawType else null
        if (blockType != null) {
            if (!blockType.matches(Regex("^[A-Za-z0-9_]+$")) || blockType.length > 32) return
        }

        // Reach check: no editing blocks 256 px away from the player's centre.
        val dx = (x + 16) - (peer.x + 16)
        val dy = (y + 16) - (peer.y + 16)
        if (dx * dx + dy * dy > 256 * 256) return

        val background = bgFlag == "1"
        val key = x to y
        if (!edits.containsKey(key) || edits[key]!!.background != background) {
            if (edits.size >= MAX_EDITS) return
        }
        edits[key] = EditedBlock(x, y, background, blockType)
        ServerWorld.applyEdit(x, y, background, blockType)

        broadcast(Protocol.line("EDIT", x, y, if (background) 1 else 0, blockType ?: "-"))
    }

    private fun broadcastChat(peer: Peer, raw: String?) {
        val message = (raw ?: "")
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .trim()
            .take(160)
        if (message.isEmpty()) return
        recordChat(peer.name, message)
        broadcast(Protocol.line("CHAT", peer.name, message))
    }

    private fun recordChat(name: String, message: String) {
        chat += ChatEntry(name, message)
        if (chat.size > 500) chat.removeAt(0)
        log("$name: $message")
    }

    // -------------------------------------------------------------- mobs --
    private fun enqueueMobSnapshot(peer: Peer) {
        enqueue(peer, Protocol.line("PSTATE", peer.id, peer.health, peer.hurt))
        enqueue(peer, Protocol.line("MOBS_BEGIN"))
        for (enemy in ServerWorld.enemies()) {
            enqueue(
                peer,
                Protocol.line(
                    "MOB", enemy.id, enemy.kind, enemy.x, enemy.y, enemy.w, enemy.h,
                    enemy.health, enemy.max, enemy.hurt,
                ),
            )
        }
        enqueue(peer, Protocol.line("MOBS_END"))
    }

    private fun broadcastMobSnapshot() {
        for (peer in players.values.toList()) enqueueMobSnapshot(peer)
    }

    // ------------------------------------------------------------- queries --
    fun playerCount() = players.size

    fun mobCount() = ServerWorld.mobCount()

    fun chatMessages(): List<ChatEntry> = chat

    fun peerNames(): List<String> = players.values.map { it.name }

    /** Console: broadcast a server message to every player. */
    fun say(text: String) {
        val message = text.trim().take(160)
        if (message.isEmpty()) return
        recordChat("Server", message)
        broadcast(Protocol.line("CHAT", "Server", message))
    }

    private companion object {
        const val MAX_LINE_LENGTH = 4096
        const val MAX_EDITS = 50000
        const val MAX_COORDINATE = 10_000_000
        const val MOB_TICK = 0.05
        const val SNAPSHOT_INTERVAL = 0.1
    }
}
