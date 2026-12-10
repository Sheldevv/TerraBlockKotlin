package terrablock.core.systems

/** Board/network sides, in the order the original code used. */
enum class Side(val dx: Int, val dy: Int) {
    N(0, -1),
    S(0, 1),
    E(1, 0),
    W(-1, 0);

    val opposite: Side
        get() = when (this) {
            N -> S
            S -> N
            E -> W
            W -> E
        }

    /** 90 degrees clockwise on screen (y grows downwards): N -> E -> S -> W. */
    val cw: Side
        get() = when (this) {
            N -> E
            E -> S
            S -> W
            W -> N
        }

    val ccw: Side
        get() = when (this) {
            N -> W
            W -> S
            S -> E
            E -> N
        }

    companion object {
        /** Side a direction vector points at, or null when it is diagonal. */
        fun of(dx: Int, dy: Int): Side? = when {
            dx == 0 && dy == -1 -> N
            dx == 0 && dy == 1 -> S
            dx == -1 && dy == 0 -> W
            dx == 1 && dy == 0 -> E
            else -> null
        }

        /** Case-insensitive parse used by the program language and save files. */
        fun named(text: String?): Side? =
            values().firstOrNull { it.name.equals(text, ignoreCase = true) }
    }
}

/**
 * Everything the net engine needs from a component. World tiles ([LogicCell])
 * and board tiles ([BoardCell]) both implement it, which is what lets one
 * propagation implementation serve both nets.
 */
interface NetNode {
    var type: String
    var x: Int
    var y: Int
    var bitWidth: Int
    var value: Long
    var timer: Int

    /** Ticks of propagation delay, 0..10. Gates and sources honour it. */
    var delay: Int

    /**
     * Preferred output/read side. Gates default to [Side.E] (outputs E+S, the
     * historical layout); sources, lamps and displays default to `null`, which
     * keeps their old omnidirectional behaviour until a wrench rotates them.
     */
    var facing: Side?

    /** Value queued behind [delay], and the tick it is applied on. */
    var pending: Long
    var dueAt: Long

    /** Set for one tick when the net rang (an oscillator) and evaluation stopped. */
    var unstable: Boolean

    /** Engine note such as `masked 4->1`, cleared when the connection is fine. */
    var widthNote: String?

    /** Value injected from outside the net: board pin inputs and test probes. */
    var external: Long
}

/** A pin on the edge of a circuit board. `dir` is off / in / out / inout. */
class Pin(var dir: String = "off", var bits: Int = 1) {
    val drivesIn: Boolean get() = dir == "in" || dir == "inout"
    val drivesOut: Boolean get() = dir == "out" || dir == "inout"
}

/** One component placed inside a circuit board. */
class BoardCell(
    override var type: String,
    override var x: Int = 0,
    override var y: Int = 0,
    override var bitWidth: Int = 1,
    override var value: Long = 0,
    override var timer: Int = 0,
) : NetNode {
    override var delay: Int = 0
    override var facing: Side? = null
    override var pending: Long = 0
    override var dueAt: Long = 0
    override var unstable: Boolean = false
    override var widthNote: String? = null
    override var external: Long = 0

    fun copyOf(): BoardCell = BoardCell(type, x, y, bitWidth, value, timer).also {
        it.delay = delay
        it.facing = facing
        it.pending = pending
        it.dueAt = dueAt
    }
}

/** A flat, single-layer circuit board held by a CircuitBoard* block. */
class Board(var w: Int, var h: Int) {
    val cells = HashMap<Long, BoardCell>()

    /** Pin configuration per side; every side exists, defaulting to off. */
    val pins: Map<Side, Pin> = Side.values().associateWith { Pin() }

    /** Editor simulation controls: a frozen board only republishes its outputs. */
    var frozen: Boolean = false
    var stepOnce: Boolean = false

    /** Visits the engine needed on the last simulated tick (editor inspector). */
    var lastVisits: Int = 0
}

/**
 * State of one logic tile in the world. `sides` carries a board's per-edge
 * output values; `outputs` carries a programmable circuit's outputs.
 */
class LogicCell(
    override var type: String,
    override var x: Int = 0,
    override var y: Int = 0,
    override var bitWidth: Int = 1,
    override var value: Long = 0,
    override var timer: Int = 0,
) : NetNode {
    override var delay: Int = 0
    override var facing: Side? = null
    override var pending: Long = 0
    override var dueAt: Long = 0
    override var unstable: Boolean = false
    override var widthNote: String? = null
    override var external: Long = 0

    var board: Board? = null
    var sides: LongArray = LongArray(4)
    var outputs: LongArray = LongArray(4)
    var code: String? = null
    var error: String? = null

    /** Program state: compiled bytecode-less AST, its source, and memory slots. */
    var compiled: ProgramExpr.Program? = null
    var compiledCode: String? = null
    val memory: LinkedHashMap<String, Long> = LinkedHashMap()

    /** Inputs seen by the last program run, for the editor sidebar. */
    var lastInputs: LongArray = LongArray(4)
    var lastOps: Int = 0

    fun side(side: Side): Long = sides[side.ordinal]

    fun setSide(side: Side, v: Long) {
        sides[side.ordinal] = v
    }

    fun output(side: Side): Long = outputs[side.ordinal]

    fun setOutput(side: Side, v: Long) {
        outputs[side.ordinal] = v
    }
}
