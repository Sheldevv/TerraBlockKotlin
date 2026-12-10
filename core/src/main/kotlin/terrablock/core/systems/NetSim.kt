package terrablock.core.systems

import terrablock.core.Cfg

/**
 * One propagation engine for every logic net in the game.
 *
 * The world net and a circuit board's internal net used to carry two copies of
 * the same gate maths and a fixed `repeat(3)` settle loop — deep circuits
 * settled late or not at all. This engine replaces both with a worklist that
 * runs until nothing changes (or a budget/ring limit stops it), and it is the
 * single place that knows how a value crosses a connection:
 *
 * * **Widths are forgiving.** A signal always flows; it is masked to the
 *   narrowest of the two widths and the receiving cell records
 *   `masked 4->1`, so the inspector can explain a dead-looking circuit.
 *   `logic.strictWidths` in `config.json` restores the old refuse-to-connect
 *   rule.
 * * **Delay is a property.** Each cell queues its output value for `delay`
 *   ticks, which is how clocks are built on purpose instead of by accident.
 * * **Rings do not hang.** A cell that changes too often in one tick is marked
 *   [NetNode.unstable] and stops driving the net for that tick.
 */
object NetSim {

    /** Changes a single cell may make in one tick before it counts as a ring. */
    const val MAX_VISITS = 24

    /** Cell visits a net may spend in one tick before it is cut short. */
    const val BUDGET = 160_000

    /** Largest connected wire run one flood will follow. */
    const val MAX_COMPONENT = 4096

    private val SIDES = Side.values()

    /** Coordinates plus the cells of one net: world tiles or one board. */
    interface Grid {
        fun get(x: Int, y: Int): NetNode?
        fun contains(x: Int, y: Int): Boolean
        fun key(x: Int, y: Int): Long
        fun xOf(key: Long): Int
        fun yOf(key: Long): Int
        fun all(): Collection<NetNode>

        /** Distance between adjacent cells: 1 inside a board, [Cfg.GRID] in the world. */
        fun step(): Int
    }

    class Stats {
        var visits: Int = 0
        var unstable: Int = 0
        var masked: Int = 0
        var budgetHit: Boolean = false

        fun reset() {
            visits = 0
            unstable = 0
            masked = 0
            budgetHit = false
        }
    }

    fun mask(bits: Int): Long = Logic.mask(bits)

    fun isGate(type: String): Boolean = Logic.GATES.contains(type)

    fun isSink(type: String): Boolean =
        type == "Lamp" || type == "AnalogLamp" || type == "Display"

    /** Sides [node] drives into its neighbours. */
    fun outputSides(node: NetNode): List<Side> {
        val facing = node.facing
        return when {
            isGate(node.type) -> {
                val f = facing ?: Side.E
                listOf(f, f.cw)
            }

            Logic.isLever(node.type) || Logic.isButton(node.type) ->
                if (facing == null) SIDES.toList() else listOf(facing, facing.cw, facing.ccw)

            node.type == "ProgrammableCircuit" -> SIDES.toList()

            else -> emptyList()
        }
    }

    /** Sides [node] reads. A gate's inputs sit opposite its outputs. */
    fun inputSides(node: NetNode): List<Side> = when {
        isGate(node.type) -> {
            val back = (node.facing ?: Side.E).opposite
            if (node.type == "NOTGate") listOf(back) else listOf(back, back.cw)
        }

        isSink(node.type) -> node.facing?.let { listOf(it) } ?: SIDES.toList()

        else -> emptyList()
    }

    /** What [node] drives towards a neighbour in direction [dir]. */
    fun presentTowards(node: NetNode, dir: Side): Long {
        val mask = mask(node.bitWidth)
        return when {
            Logic.isWire(node.type) -> node.value and mask

            Logic.isBoard(node.type) -> {
                val cell = node as? LogicCell ?: return 0L
                val pin = cell.board?.pins?.get(dir) ?: return 0L
                if (pin.drivesOut) cell.side(dir) and mask(pin.bits) else 0L
            }

            node.type == "ProgrammableCircuit" ->
                (node as? LogicCell)?.output(dir)?.and(mask) ?: 0L

            else -> if (outputSides(node).contains(dir)) node.value and mask else 0L
        }
    }

    /**
     * The worklist evaluator. One instance per net; [grid] may be swapped so a
     * single engine can serve every board in the world without allocating.
     */
    class Engine(var grid: Grid) {

        private class Cached(val value: Long, val serial: Int)

        private val queue = ArrayDeque<Long>()
        private val queued = HashSet<Long>()
        private val visits = HashMap<Long, Int>()
        private val componentOwner = HashMap<Long, Long>()
        private val componentCache = HashMap<Long, Cached>()
        private val inProgress = HashSet<Long>()
        private var serial = 0
        private var tick = 0L
        private var budget = BUDGET
        val stats = Stats()

        private fun enqueue(x: Int, y: Int) {
            if (!grid.contains(x, y)) return
            val key = grid.key(x, y)
            if (queued.add(key)) queue.addLast(key)
        }

        /** Pushes new values through the net until it settles. */
        fun settle(tick: Long): Stats {
            this.tick = tick
            queue.clear()
            queued.clear()
            visits.clear()
            componentOwner.clear()
            componentCache.clear()
            inProgress.clear()
            serial = 0
            stats.reset()
            budget = BUDGET

            for (node in grid.all()) node.unstable = false
            for (node in grid.all()) enqueue(node.x, node.y)

            while (queue.isNotEmpty()) {
                if (budget <= 0) {
                    stats.budgetHit = true
                    break
                }
                val key = queue.removeFirst()
                queued.remove(key)
                val x = grid.xOf(key)
                val y = grid.yOf(key)
                val node = grid.get(x, y) ?: continue
                if (node.unstable) continue

                budget--
                stats.visits++
                val count = (visits[key] ?: 0) + 1
                visits[key] = count
                if (count > MAX_VISITS) {
                    node.unstable = true
                    stats.unstable++
                    continue
                }

                if (commit(node)) {
                    if (node.widthNote != null) stats.masked++
                    val step = grid.step()
                    for (side in SIDES) enqueue(x + side.dx * step, y + side.dy * step)
                }
            }
            queue.clear()
            queued.clear()
            return stats
        }

        private fun commit(node: NetNode): Boolean {
            val target = evaluate(node) and mask(node.bitWidth)
            if (node.delay <= 0) {
                if (node.value == target) return false
                node.value = target
                node.pending = target
                // Drivers changed: every cached wire component is now suspect.
                if (!Logic.isWire(node.type)) serial++
                return true
            }
            if (target != node.pending) {
                node.pending = target
                node.dueAt = tick + node.delay
            }
            if (tick >= node.dueAt && node.value != node.pending) {
                node.value = node.pending
                if (!Logic.isWire(node.type)) serial++
                return true
            }
            return false
        }

        private fun evaluate(node: NetNode): Long = when {
            Logic.isWire(node.type) -> componentValue(node)
            isGate(node.type) -> gateValue(node)
            isSink(node.type) -> sinkValue(node)
            else -> node.value
        }

        /**
         * A wire is a pure conductor, so a connected run of same-width wires is
         * one net. Its value is the OR of the *drivers* touching it — never the
         * value of another wire in the same run, which is what stops a closed
         * loop from quietly becoming a memory cell.
         *
         * The result is cached per driver generation ([serial]) and shared by
         * every cell in the run, so a long bus costs one flood, not one per tile.
         */
        private fun componentValue(node: NetNode): Long {
            val key = grid.key(node.x, node.y)
            val owner = componentOwner[key]
            if (owner != null) {
                val cached = componentCache[owner]
                if (cached != null && cached.serial == serial) return cached.value
            }
            if (!inProgress.add(key)) return node.value
            try {
                val bits = node.bitWidth
                val members = ArrayList<NetNode>()
                val seen = HashSet<Long>()
                val stack = ArrayDeque<Long>()
                stack.addLast(key)
                var value = 0L
                var note: String? = null

                while (stack.isNotEmpty() && members.size < MAX_COMPONENT) {
                    val cellKey = stack.removeLast()
                    if (!seen.add(cellKey)) continue
                    val x = grid.xOf(cellKey)
                    val y = grid.yOf(cellKey)
                    val cell = grid.get(x, y) ?: continue
                    if (!Logic.isWire(cell.type) || cell.bitWidth != bits) continue
                    members += cell
                    value = value or (cell.external and mask(bits))

                    val step = grid.step()
                    for (side in SIDES) {
                        val neighbour = grid.get(x + side.dx * step, y + side.dy * step) ?: continue
                        if (Logic.isWire(neighbour.type)) {
                            if (neighbour.bitWidth == bits) {
                                stack.addLast(grid.key(neighbour.x, neighbour.y))
                            } else if (neighbour.bitWidth > bits) {
                                // Wider nets feed this one; narrower ones are fed by it.
                                val other = componentValue(neighbour)
                                if (other == 0L) continue
                                if ((other and mask(bits).inv()) != 0L) note = "masked ${neighbour.bitWidth}->$bits"
                                value = value or (other and mask(bits))
                            }
                            continue
                        }
                        if (isSink(neighbour.type)) continue
                        val raw = presentTowards(neighbour, side.opposite)
                        if (raw == 0L) continue
                        val wide = neighbour.bitWidth
                        if (wide > bits && (raw and mask(bits).inv()) != 0L) {
                            note = "masked $wide->$bits"
                            if (Cfg.strictWidths) continue
                        }
                        value = value or (raw and mask(Math.min(bits, wide)))
                    }
                }

                val canonical = members.firstOrNull()?.let { grid.key(it.x, it.y) } ?: key
                for (member in members) {
                    componentOwner[grid.key(member.x, member.y)] = canonical
                    member.widthNote = note
                    enqueue(member.x, member.y)
                }
                componentOwner[key] = canonical
                componentCache[canonical] = Cached(value, serial)
                return value
            } finally {
                inProgress.remove(key)
            }
        }

        /** A neighbour's value as [reader] sees it, noting any lost bits. */
        private fun readInto(reader: NetNode, neighbour: NetNode, toward: Side, bits: Int): Long {
            val raw = if (Logic.isWire(neighbour.type)) {
                componentValue(neighbour)
            } else {
                presentTowards(neighbour, toward)
            }
            if (raw == 0L) return 0L
            val wide = neighbour.bitWidth
            if (wide > bits && (raw and mask(bits).inv()) != 0L) {
                reader.widthNote = "masked $wide->$bits"
                if (Cfg.strictWidths) return 0L
            }
            return raw and mask(Math.min(wide, bits))
        }

        private fun gateValue(node: NetNode): Long {
            val bits = node.bitWidth
            val full = mask(bits)
            val sides = inputSides(node)
            val a = readInput(node, sides.getOrNull(0), bits)
            val b = readInput(node, sides.getOrNull(1), bits)
            return when (node.type) {
                "ANDGate" -> a and b
                "ORGate" -> a or b
                "XORGate" -> a xor b
                "NOTGate" -> bnot(a, bits) and full
                "NANDGate" -> bnot(a and b, bits) and full
                "NORGate" -> bnot(a or b, bits) and full
                else -> 0L
            }
        }

        private fun readInput(node: NetNode, side: Side?, bits: Int): Long {
            if (side == null) return 0L
            val step = grid.step()
            val neighbour = grid.get(node.x + side.dx * step, node.y + side.dy * step) ?: return 0L
            return readInto(node, neighbour, side.opposite, bits)
        }

        /** Lamps and displays read; they never drive. */
        private fun sinkValue(node: NetNode): Long {
            val bits = node.bitWidth
            var value = 0L
            val step = grid.step()
            for (side in inputSides(node)) {
                val neighbour = grid.get(node.x + side.dx * step, node.y + side.dy * step) ?: continue
                value = value or readInto(node, neighbour, side.opposite, bits)
            }
            return value
        }

        private fun bnot(a: Long, bits: Int): Long = Logic.bnot(a, bits)
    }
}
