package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.model.PosKey

/**
 * A circuit board: one block whose interior is its own logic net, simulated
 * with the same [NetSim] engine as the world.
 *
 * Pins live on the four mid-edge cells. An input pin injects its value into the
 * cell at that coordinate (as [NetNode.external]); an output pin publishes the
 * value of that cell. Pin cells therefore cannot hold a component — the editor
 * refuses to place one and [isPinCell] is the single rule both sides share.
 */
object CircuitBoard {

    private fun bkey(x: Int, y: Int): Long = PosKey.of(x, y)

    fun getCell(board: Board?, bx: Int, by: Int): BoardCell? =
        board?.cells?.get(bkey(bx, by))

    fun setCell(board: Board?, bx: Int, by: Int, cell: BoardCell) {
        if (board == null) return
        cell.x = bx
        cell.y = by
        board.cells[bkey(bx, by)] = cell
    }

    fun removeCell(board: Board?, bx: Int, by: Int) {
        board?.cells?.remove(bkey(bx, by))
    }

    /** Grid position of a side's pin, or null when [side] is unknown. */
    fun pinCoords(board: Board, side: Side): Pair<Int, Int>? = when (side) {
        Side.N -> Math.floorDiv(board.w, 2) to 0
        Side.S -> Math.floorDiv(board.w, 2) to board.h - 1
        Side.E -> board.w - 1 to Math.floorDiv(board.h, 2)
        Side.W -> 0 to Math.floorDiv(board.h, 2)
    }

    /** The pin a cell coordinate belongs to, if any. */
    fun pinSideAt(board: Board, bx: Int, by: Int): Side? =
        Side.values().firstOrNull { pinCoords(board, it) == (bx to by) }

    fun isPinCell(board: Board, bx: Int, by: Int): Boolean = pinSideAt(board, bx, by) != null

    /** A fresh component with the defaults a placement tool should use. */
    fun makeCell(type: String, bx: Int, by: Int, facing: Side? = null): BoardCell {
        val bits = when (type) {
            "Display" -> 8
            "AnalogLamp" -> 4
            else -> Logic.widthOf(type)
        }
        val cell = BoardCell(type, bx, by, bits, 0L, 0)
        cell.facing = facing ?: if (Logic.isGate(type)) Side.E else null
        return cell
    }

    // ------------------------------------------------------------- engine --
    private var liveBoard: Board? = null

    private val boardGrid = object : NetSim.Grid {
        override fun get(x: Int, y: Int): NetNode? = liveBoard?.cells?.get(bkey(x, y))

        override fun contains(x: Int, y: Int): Boolean {
            val board = liveBoard ?: return false
            return x >= 0 && y >= 0 && x < board.w && y < board.h
        }

        override fun key(x: Int, y: Int): Long = bkey(x, y)

        override fun step(): Int = 1

        override fun xOf(key: Long): Int = PosKey.xOf(key)

        override fun yOf(key: Long): Int = PosKey.yOf(key)

        override fun all(): Collection<NetNode> = liveBoard?.cells?.values ?: emptyList()
    }

    private val engine = NetSim.Engine(boardGrid)

    // -------------------------------------------------------------- tick --
    /** Advances one board for a single logic tick and republishes its pins. */
    fun tickBoard(ent: LogicCell) {
        val board = ent.board ?: return
        liveBoard = board

        // Feed input pins from the world into the cell they land on.
        for (side in Side.values()) {
            val pin = board.pins[side] ?: continue
            val coords = pinCoords(board, side) ?: continue
            val (px, py) = coords
            val cell = getCell(board, px, py)
            if (cell == null) continue
            if (pin.drivesIn) {
                val neighbour = Logic.get(
                    ent.x + side.dx * Cfg.GRID,
                    ent.y + side.dy * Cfg.GRID,
                )
                val raw = if (neighbour != null) {
                    Logic.readValueTowards(neighbour, side.opposite.dx, side.opposite.dy)
                } else {
                    0L
                }
                cell.external = Logic.band(raw, Logic.mask(pin.bits))
            } else {
                cell.external = 0
            }
        }

        if (!board.frozen || board.stepOnce) {
            board.stepOnce = false
            val stats = engine.settle(S.tickCount)
            board.lastVisits = stats.visits
        }

        // Publish output pins back into the block.
        for (side in Side.values()) {
            val pin = board.pins[side] ?: continue
            if (!pin.drivesOut) {
                ent.setSide(side, 0)
                continue
            }
            val coords = pinCoords(board, side)
            val cell = if (coords != null) getCell(board, coords.first, coords.second) else null
            val value = (cell?.value ?: 0L) and Logic.mask(pin.bits)
            ent.setSide(side, value)
        }
        liveBoard = null
    }

    /** Runs the editor's step button: one tick while frozen. */
    fun stepBoard(board: Board) {
        board.stepOnce = true
    }

    // ------------------------------------------------------------ saving --
    /** Serialises a board into plain nested maps for saving. */
    fun serialize(boardEnt: LogicCell): Map<String, Any?>? {
        val board = boardEnt.board ?: return null
        val cells = board.cells.map { (k, c) ->
            LinkedHashMap<String, Any?>().apply {
                put("k", PosKey.format(k))
                put("t", c.type)
                put("bw", c.bitWidth)
                put("v", c.value)
                put("tm", c.timer)
                if (c.delay != 0) put("d", c.delay)
                c.facing?.let { put("f", it.name) }
            }
        }
        val pins = Side.values().associate { side ->
            side.name to mapOf(
                "dir" to (board.pins[side]?.dir ?: "off"),
                "bits" to (board.pins[side]?.bits ?: 1),
            )
        }
        return mapOf("w" to board.w, "h" to board.h, "pins" to pins, "cells" to cells)
    }

    /** Rebuilds a board from the map produced by [serialize]. */
    fun deserialize(boardEnt: LogicCell, data: Map<String, Any?>) {
        val w = (data["w"] as? Number)?.toInt() ?: 16
        val h = (data["h"] as? Number)?.toInt() ?: 16
        val board = Board(w, h)
        (data["pins"] as? Map<*, *>)?.forEach { (key, raw) ->
            val side = Side.named(key as? String) ?: return@forEach
            val m = raw as? Map<*, *> ?: return@forEach
            val pin = board.pins[side] ?: return@forEach
            pin.dir = m["dir"] as? String ?: "off"
            pin.bits = (m["bits"] as? Number)?.toInt() ?: 1
        }
        for (raw in (data["cells"] as? List<*>) ?: emptyList<Any?>()) {
            val m = raw as? Map<*, *> ?: continue
            val k = PosKey.parse(m["k"] as? String ?: continue) ?: continue
            val cell = BoardCell(
                type = m["t"] as? String ?: continue,
                x = PosKey.xOf(k),
                y = PosKey.yOf(k),
                bitWidth = (m["bw"] as? Number)?.toInt() ?: 1,
                value = (m["v"] as? Number)?.toLong() ?: 0L,
                timer = (m["tm"] as? Number)?.toInt() ?: 0,
            )
            cell.delay = ((m["d"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_DELAY)
            cell.facing = Side.named(m["f"] as? String)
            board.cells[k] = cell
        }
        boardEnt.board = board
        boardEnt.sides = LongArray(4)
    }

    const val MAX_DELAY = 10
}
