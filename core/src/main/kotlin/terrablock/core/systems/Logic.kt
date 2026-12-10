package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.model.PosKey

/**
 * Redstone-like logic with multi-bit values.
 *
 * Every wire, lever and button carries a fixed bit width, gates combine the two
 * inputs opposite their output pair, boards and programmable circuits act as
 * sub-networks. Propagation itself lives in [NetSim] so a board runs exactly
 * the same code as the world.
 */
object Logic {

    private const val G = Cfg.GRID

    // --------------------------------------------------------- bit helpers --
    fun mask(bits: Int): Long = if (bits >= 64) -1L else (1L shl bits) - 1L

    fun bor(a: Long, b: Long): Long = a or b

    fun band(a: Long, b: Long): Long = a and b

    fun bxor(a: Long, b: Long): Long = a xor b

    fun bnot(a: Long, bits: Int): Long = mask(bits) and a.inv()

    /** Widths a wire, lever or button exists in, widest last. */
    val WIDTHS = intArrayOf(1, 4, 8, 16, 32)

    // ------------------------------------------------------- type metadata --
    private val bitByType: Map<String, Int> = buildMap {
        for (w in WIDTHS) {
            val suffix = if (w == 1) "" else w.toString()
            put("Wire$suffix", w)
            put("Lever$suffix", w)
            put("Button$suffix", w)
        }
        put("ANDGate", 1)
        put("ORGate", 1)
        put("XORGate", 1)
        put("NOTGate", 1)
        put("NANDGate", 1)
        put("NORGate", 1)
        put("Lamp", 1)
        put("AnalogLamp", 4)
    }

    val GATES = linkedSetOf("ANDGate", "ORGate", "XORGate", "NOTGate", "NANDGate", "NORGate")

    private val logicTypes: Set<String> = buildSet {
        for (w in WIDTHS) {
            val suffix = if (w == 1) "" else w.toString()
            add("Wire$suffix")
            add("Lever$suffix")
            add("Button$suffix")
        }
        addAll(GATES)
        add("Lamp")
        add("AnalogLamp")
        add("Display")
        add("CircuitBoard16")
        add("CircuitBoard32")
        add("CircuitBoard64")
        add("ProgrammableCircuit")
    }

    /** Short labels used by the board palette and the HUD inspector. */
    val GATE_LABELS: Map<String, String> = mapOf(
        "ANDGate" to "AND",
        "ORGate" to "OR",
        "XORGate" to "XOR",
        "NOTGate" to "NOT",
        "NANDGate" to "NAND",
        "NORGate" to "NOR",
    )

    fun isLogic(type: String): Boolean = logicTypes.contains(type)

    fun isWire(type: String): Boolean = type == "Wire" || type == "Wire4" ||
        type == "Wire8" || type == "Wire16" || type == "Wire32"

    fun isLever(type: String): Boolean = type == "Lever" || type == "Lever4" ||
        type == "Lever8" || type == "Lever16" || type == "Lever32"

    fun isButton(type: String): Boolean = type == "Button" || type == "Button4" ||
        type == "Button8" || type == "Button16" || type == "Button32"

    // ---------------------------------------------- connected wire sprites --
    /** Connection bits of the four sides, used to pick a wire's connected sprite. */
    const val LINK_N = 1
    const val LINK_E = 2
    const val LINK_S = 4
    const val LINK_W = 8

    fun linkBit(side: Side): Int = when (side) {
        Side.N -> LINK_N
        Side.E -> LINK_E
        Side.S -> LINK_S
        Side.W -> LINK_W
    }

    /**
     * Mask of the sides whose neighbour is part of the same wire run. The
     * renderer turns it into a sprite name, so a wire only draws the arms it
     * actually has instead of a fixed cross.
     */
    fun wireLinks(connected: (Side) -> Boolean): Int {
        var mask = 0
        for (side in Side.values()) if (connected(side)) mask = mask or linkBit(side)
        return mask
    }

    /** Suffix for a link mask, always in N, E, S, W order: `""`, `"NS"`, `"NESW"`. */
    fun wireSuffix(links: Int): String = buildString {
        if (links and LINK_N != 0) append('N')
        if (links and LINK_E != 0) append('E')
        if (links and LINK_S != 0) append('S')
        if (links and LINK_W != 0) append('W')
    }

    /** Connected sprite key for a wire family, e.g. `Wire` + `NESW`. */
    fun wireSprite(base: String, links: Int): String = base + wireSuffix(links)

    /**
     * Whether a wire run attaches to [type]: conductors and any block a mod
     * flagged `wireable` in its definition. This is the one rule the renderer,
     * the engine and the editor share, so a new wireable block needs no code.
     */
    fun connects(type: String): Boolean =
        isWire(type) || S.blockDefs[type]?.wireable == true

    /** Width options a `configure = "bits"` block cycles through. */
    val CONFIG_BITS = WIDTHS

    fun nextBits(bits: Int): Int {
        val index = WIDTHS.indexOf(bits)
        return if (index < 0) WIDTHS[0] else WIDTHS[(index + 1) % WIDTHS.size]
    }

    /** Applies a new width to a placed part, keeping the value it can still hold. */
    fun setBits(cell: LogicCell, bits: Int) {
        val width = bits.coerceIn(1, 32)
        if (cell.bitWidth == width) return
        cell.bitWidth = width
        cell.value = cell.value and mask(width)
        cell.pending = cell.value
        cell.widthNote = null
    }

    /** Suffix of the sprite for the current configuration: facing, or a state name. */
    fun spriteState(cell: LogicCell?): String? = cell?.facing?.name

    fun isGate(type: String): Boolean = GATES.contains(type)

    fun isBoard(type: String): Boolean =
        type == "CircuitBoard16" || type == "CircuitBoard32" || type == "CircuitBoard64"

    fun isProgram(type: String): Boolean = type == "ProgrammableCircuit"

    /** A source drives the net on its own and is toggled by the player. */
    fun isSource(type: String): Boolean = isLever(type) || isButton(type)

    fun boardSize(type: String): Int = when (type) {
        "CircuitBoard32" -> 32
        "CircuitBoard64" -> 64
        else -> 16
    }

    fun widthOf(type: String): Int = bitByType[type] ?: 1

    /** `Wire`, `Wire4`… for [bits]; used when the width of a part changes. */
    fun wireType(bits: Int): String = if (bits <= 1) "Wire" else "Wire$bits"

    fun leverType(bits: Int): String = if (bits <= 1) "Lever" else "Lever$bits"

    fun buttonType(bits: Int): String = if (bits <= 1) "Button" else "Button$bits"

    // ------------------------------------------------------- cell creation --
    /** Default program for a freshly placed programmable circuit. */
    const val DEFAULT_PROGRAM = "-- E and S follow what comes in from W and N\nE = input.W\nS = input.N"

    fun cellDefault(type: String): LogicCell {
        val cell = LogicCell(type)
        cell.bitWidth = bitByType[type] ?: 1
        cell.value = 0
        cell.timer = 0
        cell.delay = 0

        when {
            isGate(type) -> cell.facing = Side.E
            isBoard(type) -> {
                val size = boardSize(type)
                cell.board = Board(size, size).apply {
                    pins[Side.N]!!.apply { dir = "in"; bits = 1 }
                    pins[Side.S]!!.apply { dir = "out"; bits = 1 }
                    pins[Side.E]!!.apply { dir = "in"; bits = 1 }
                    pins[Side.W]!!.apply { dir = "out"; bits = 1 }
                }
                cell.sides = LongArray(4)
            }

            type == "Display" -> {
                cell.bitWidth = 8
                cell.facing = null
            }

            type == "ProgrammableCircuit" -> {
                cell.bitWidth = 8
                cell.code = DEFAULT_PROGRAM
                cell.sides = LongArray(4)
                cell.facing = null
            }
        }
        return cell
    }

    // ------------------------------------------------------------ lifecycle --
    fun onPlace(gx: Int, gy: Int, btype: String) {
        if (!logicTypes.contains(btype)) return
        val k = S.key(gx, gy)
        val existing = S.logic[k]
        if (existing != null && existing.type == btype) {
            existing.x = gx
            existing.y = gy
            return
        }
        val cell = cellDefault(btype)
        cell.x = gx
        cell.y = gy
        // Keep the program and memory if a block id changed under the same program.
        if (existing != null && existing.type == "ProgrammableCircuit" && btype == "ProgrammableCircuit") {
            cell.code = existing.code
            cell.bitWidth = existing.bitWidth
            cell.memory.putAll(existing.memory)
        }
        S.logic[k] = cell
    }

    fun onDestroy(gx: Int, gy: Int) {
        S.logic.remove(S.key(gx, gy))
    }

    fun clear() = S.logic.clear()

    fun get(gx: Int, gy: Int): LogicCell? = S.logic[S.key(gx, gy)]

    /** Drops cells whose block vanished or was replaced by another type. */
    fun prune() {
        if (S.logic.isEmpty()) return
        val iterator = S.logic.entries.iterator()
        while (iterator.hasNext()) {
            val (key, cell) = iterator.next()
            val block = S.blocks[key]
            if (block == null || block.type != cell.type) iterator.remove()
        }
    }

    // --------------------------------------------------------- interactions --
    fun toggleLever(gx: Int, gy: Int): Boolean {
        val cell = get(gx, gy) ?: return false
        if (!isLever(cell.type)) return false
        cell.value = if (cell.value == 0L) mask(cell.bitWidth) else 0L
        cell.pending = cell.value
        S.showMsg("Lever ${if (cell.value != 0L) "on  ${cell.value}" else "off"}", 0.8)
        return true
    }

    fun pressButton(gx: Int, gy: Int): Boolean {
        val cell = get(gx, gy) ?: return false
        if (!isButton(cell.type)) return false
        cell.timer = 20
        cell.value = mask(cell.bitWidth)
        cell.pending = cell.value
        return true
    }

    /**
     * Rotates a component's outputs (wrench + interact). Gates go E -> S -> W -> N,
     * sources cycle through four facings and then back to omnidirectional.
     */
    fun rotate(gx: Int, gy: Int): Boolean {
        val cell = get(gx, gy) ?: return false
        if (isWire(cell.type) || isBoard(cell.type)) return false
        val order = listOf(Side.E, Side.S, Side.W, Side.N)
        val current = cell.facing
        cell.facing = if (isGate(cell.type) || isProgram(cell.type)) {
            if (current == null) order[0] else order[(order.indexOf(current) + 1) % order.size]
        } else {
            when (current) {
                null -> order[0]
                Side.N -> null
                else -> order[(order.indexOf(current) + 1) % order.size]
            }
        }
        S.showMsg(
            "${displayType(cell.type)}: " + (cell.facing?.let { "outputs ${outputLabel(cell)}" } ?: "all sides"),
            1.2,
        )
        return true
    }

    fun outputLabel(cell: LogicCell): String {
        val sides = NetSim.outputSides(cell)
        return if (sides.isEmpty()) "-" else sides.joinToString("+") { it.name }
    }

    fun displayType(type: String): String = when {
        type.endsWith("Gate") -> GATE_LABELS[type] ?: type.removeSuffix("Gate")
        type == "ProgrammableCircuit" -> "Programmable circuit"
        isBoard(type) -> "Board ${boardSize(type)}x${boardSize(type)}"
        else -> type
    }

    /** One-line summary for the HUD tooltip and the editors' inspectors. */
    fun inspect(cell: LogicCell): String {
        val bits = "${cell.bitWidth} bit"
        val value = "value ${cell.value}"
        val note = cell.widthNote?.let { "  $it" } ?: ""
        return when {
            cell.type == "ProgrammableCircuit" -> {
                val mem = if (cell.memory.isEmpty()) "" else "  mem ${cell.memory.size}"
                val err = cell.error?.let { "  error: $it" } ?: ""
                "$bits  $value$mem$err"
            }

            isBoard(cell.type) -> {
                val pins = Side.values()
                    .filter { cell.board?.pins?.get(it)?.dir != "off" }
                    .joinToString("  ") { cell.board?.pins?.get(it)?.let { p -> "${it.name} ${p.dir}${p.bits}" } ?: it.name }
                "pins: $pins"
            }

            isSource(cell.type) -> "$bits  $value  ${if (cell.facing == null) "all sides" else "outputs ${outputLabel(cell)}"}"
            isGate(cell.type) -> "$bits  $value  ${if (cell.facing == null) "" else "in ${netInputLabel(cell)}  out ${outputLabel(cell)}"}"
            else -> "$bits  $value$note"
        }
    }

    private fun netInputLabel(cell: LogicCell): String =
        NetSim.inputSides(cell).joinToString("+") { it.name }

    // ------------------------------------------------- side-aware reads ----
    /** Value [neighbor] presents towards the cell in direction (dx, dy). */
    fun readValueTowards(neighbor: NetNode, dx: Int, dy: Int): Long {
        val side = Side.of(dx, dy) ?: return 0L
        return NetSim.presentTowards(neighbor, side)
    }

    // -------------------------------------------------------------- tick --
    private val worldGrid = object : NetSim.Grid {
        override fun get(x: Int, y: Int): NetNode? = S.logic[PosKey.of(x, y)]

        override fun contains(x: Int, y: Int): Boolean = true

        override fun step(): Int = G

        override fun key(x: Int, y: Int): Long = PosKey.of(x, y)

        override fun xOf(key: Long): Int = PosKey.xOf(key)

        override fun yOf(key: Long): Int = PosKey.yOf(key)

        override fun all(): Collection<NetNode> = S.logic.values
    }

    private val engine = NetSim.Engine(worldGrid)

    fun lastStats(): NetSim.Stats = engine.stats

    /** Logic runs at half the tick rate: 10 Hz, the rate the old code assumed. */
    fun tick() {
        if (Math.floorMod(S.tickCount, 2L) != 0L) return
        if (S.player == null) return

        for (cell in S.logic.values) {
            if (isButton(cell.type) && cell.timer > 0) {
                cell.timer -= 2
                if (cell.timer <= 0) {
                    cell.timer = 0
                    cell.value = 0
                    cell.pending = 0
                }
            }
        }

        prune()
        if (S.logic.isEmpty()) return

        // 1. Push the world signal through wires and gates. Boards and programs
        //    still drive last tick's outputs, which is what makes them one-tick
        //    devices instead of combinational monsters.
        engine.settle(S.tickCount)

        // 2. Boards and programs now read settled inputs and recompute.
        for (cell in S.logic.values) if (isBoard(cell.type)) CircuitBoard.tickBoard(cell)
        for (cell in S.logic.values) if (isProgram(cell.type)) Programmable.tickProgrammable(cell)

        // 3. Push their new outputs into the net.
        engine.settle(S.tickCount)
    }

    init {
        Ticks.register(::tick)
    }
}
