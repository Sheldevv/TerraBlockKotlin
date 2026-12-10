package terrablock.core.systems

import terrablock.core.S
import terrablock.core.model.PosKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Behavioural tests for the shared net engine and the program language.
 *
 * These cover the failures the old implementation had: connections that lost
 * bits silently, chains deeper than three gates, no way to build a clock, and
 * programs that had no state and no conditionals.
 */
class LogicSimTest {

    private class Grid : NetSim.Grid {
        val cells = HashMap<Long, NetNode>()

        override fun get(x: Int, y: Int): NetNode? = cells[PosKey.of(x, y)]

        override fun contains(x: Int, y: Int): Boolean = true

        override fun step(): Int = 1

        override fun key(x: Int, y: Int): Long = PosKey.of(x, y)

        override fun xOf(key: Long): Int = PosKey.xOf(key)

        override fun yOf(key: Long): Int = PosKey.yOf(key)

        override fun all(): Collection<NetNode> = cells.values

        fun put(node: NetNode): NetNode {
            cells[PosKey.of(node.x, node.y)] = node
            return node
        }

        fun lever(x: Int, y: Int, bits: Int = 1, facing: Side? = null): LogicCell {
            val cell = LogicCell(if (bits == 1) "Lever" else "Lever$bits", x, y, bits, Logic.mask(bits), 0)
            cell.facing = facing
            return put(cell) as LogicCell
        }

        fun wire(x: Int, y: Int, bits: Int = 1): LogicCell {
            val cell = LogicCell(if (bits == 1) "Wire" else "Wire$bits", x, y, bits, 0, 0)
            return put(cell) as LogicCell
        }

        fun gate(x: Int, y: Int, type: String, facing: Side = Side.E, bits: Int = 1): LogicCell {
            val cell = LogicCell(type, x, y, bits, 0, 0)
            cell.facing = facing
            return put(cell) as LogicCell
        }
    }

    private fun settle(grid: Grid, tick: Long = 1): NetSim.Stats =
        NetSim.Engine(grid).settle(tick)

    // ------------------------------------------------------------- engine --
    @Test
    fun `a lever drives a wire and a gate two cells away`() {
        val grid = Grid()
        val lever = grid.lever(0, 0)
        val wire = grid.wire(1, 0)
        val gate = grid.gate(2, 0, "ORGate")
        val out = grid.wire(3, 0)

        settle(grid)

        assertEquals(1L, wire.value)
        assertEquals(1L, gate.value)
        assertEquals(1L, out.value)
        assertTrue(lever.value == 1L)
    }

    @Test
    fun `narrow wires carry signal instead of refusing the connection`() {
        val grid = Grid()
        grid.lever(0, 0, bits = 4)
        val wide = grid.wire(1, 0, bits = 4)
        val narrow = grid.wire(2, 0, bits = 1)

        settle(grid)

        assertEquals(15L, wide.value)
        assertEquals(1L, narrow.value, "a 4-bit value into a 1-bit wire keeps its low bit")
        assertEquals("masked 4->1", narrow.widthNote)
    }

    @Test
    fun `a sixty-gate chain settles in one tick`() {
        val grid = Grid()
        grid.lever(0, 0)
        for (x in 1..60) grid.gate(x, 0, "NOTGate")
        settle(grid)
        assertEquals(1L, grid.cells[PosKey.of(60, 0)]!!.value, "60 inversions of 1 is 1")

        val grid2 = Grid()
        grid2.lever(0, 0)
        for (x in 1..61) grid2.gate(x, 0, "NOTGate")
        settle(grid2)
        assertEquals(0L, grid2.cells[PosKey.of(61, 0)]!!.value, "61 inversions of 1 is 0")
    }

    @Test
    fun `gate facing rotates its input and output sides`() {
        val grid = Grid()
        grid.lever(0, 0, facing = Side.S)   // drives S, E and W only
        val gate = grid.gate(0, 1, "ORGate", facing = Side.S)
        // Facing S means inputs N + E, outputs S + W.
        settle(grid)
        assertEquals(1L, gate.value)
        assertTrue(NetSim.outputSides(gate).containsAll(listOf(Side.S, Side.W)))
        assertTrue(NetSim.inputSides(gate).containsAll(listOf(Side.N, Side.E)))
    }

    @Test
    fun `a wrench cycles a gate through its facings and back`() {
        S.logic.clear()
        val gate = Logic.cellDefault("ANDGate").also { it.x = 0; it.y = 0 }
        S.logic[S.key(0, 0)] = gate
        assertEquals(Side.E, gate.facing)
        Logic.rotate(0, 0)
        assertEquals(Side.S, gate.facing)
        Logic.rotate(0, 0)
        assertEquals(Side.W, gate.facing)
        Logic.rotate(0, 0)
        assertEquals(Side.N, gate.facing)
        Logic.rotate(0, 0)
        assertEquals(Side.E, gate.facing)

        // Sources start omnidirectional and return to it after a full turn.
        val lever = Logic.cellDefault("Lever").also { it.x = 32; it.y = 0 }
        S.logic[S.key(32, 0)] = lever
        assertNull(lever.facing)
        Logic.rotate(32, 0)
        assertEquals(Side.E, lever.facing)
        Logic.rotate(32, 0)
        Logic.rotate(32, 0)
        Logic.rotate(32, 0)
        Logic.rotate(32, 0)
        assertNull(lever.facing, "a full turn returns a source to all sides")
        S.logic.clear()
    }

    @Test
    fun `a grid with a pixel step resolves neighbours`() {
        // The world keys cells by pixel position with a step of one tile; a net
        // that assumed unit steps would silently look up the wrong cells.
        val grid = object : NetSim.Grid {
            val cells = HashMap<Long, NetNode>()

            override fun get(x: Int, y: Int): NetNode? = cells[PosKey.of(x, y)]

            override fun contains(x: Int, y: Int): Boolean = true

            override fun key(x: Int, y: Int): Long = PosKey.of(x, y)

            override fun xOf(key: Long): Int = PosKey.xOf(key)

            override fun yOf(key: Long): Int = PosKey.yOf(key)

            override fun all(): Collection<NetNode> = cells.values

            override fun step(): Int = 8
        }
        val lever = LogicCell("Lever", 0, 0, 1, 1, 0)
        val wire = LogicCell("Wire", 8, 0, 1, 0, 0)
        grid.cells[PosKey.of(0, 0)] = lever
        grid.cells[PosKey.of(8, 0)] = wire

        NetSim.Engine(grid).settle(1)
        assertEquals(1L, wire.value)
    }

    @Test
    fun `delay holds a gate output for the configured ticks`() {
        val grid = Grid()
        grid.lever(0, 0)
        grid.wire(1, 0)
        val gate = grid.gate(2, 0, "ORGate")
        gate.delay = 2

        val engine = NetSim.Engine(grid)
        engine.settle(1)
        assertEquals(0L, gate.value, "nothing yet")
        engine.settle(2)
        assertEquals(0L, gate.value, "still in the delay queue")
        engine.settle(3)
        assertEquals(1L, gate.value, "the queued value lands on tick 3")
    }

    @Test
    fun `feedback rings are detected instead of hanging`() {
        val grid = Grid()
        val gate = grid.gate(0, 0, "NOTGate", facing = Side.E)
        grid.wire(1, 0)
        grid.wire(1, -1)
        grid.wire(0, -1)
        grid.wire(-1, -1)
        grid.wire(-1, 0)

        val stats = settle(grid)

        assertTrue(stats.unstable > 0, "the ring stops after the visit budget")
        assertTrue(gate.unstable || stats.visits < NetSim.BUDGET)
    }

    @Test
    fun `sinks read the side they face and never drive`() {
        val grid = Grid()
        grid.lever(0, 0)
        val lamp = LogicCell("Lamp", 1, 0, 1, 0, 0)
        lamp.facing = Side.W
        grid.put(lamp)
        val away = LogicCell("Lamp", 0, 1, 1, 0, 0)
        away.facing = Side.E
        grid.put(away)

        settle(grid)

        assertEquals(1L, lamp.value)
        assertEquals(0L, away.value, "a lamp facing away reads nothing")
    }

    @Test
    fun `board pins are found on the mid edge cells only`() {
        val board = Board(16, 16)
        val west = CircuitBoard.pinCoords(board, Side.W)!!
        assertEquals(0 to 8, west)
        assertEquals(Side.W, CircuitBoard.pinSideAt(board, 0, 8))
        assertTrue(CircuitBoard.isPinCell(board, 8, 0))
        assertNull(CircuitBoard.pinSideAt(board, 0, 0))
    }

    @Test
    fun `a board internal wire bridges its input and output pins`() {
        val ent = LogicCell("CircuitBoard16", 0, 0, 1, 0, 0)
        ent.board = Board(16, 16).also {
            it.pins[Side.W]!!.apply { dir = "in"; bits = 4 }
            it.pins[Side.E]!!.apply { dir = "out"; bits = 4 }
        }
        val board = ent.board!!
        for (x in 0 until 16) {
            CircuitBoard.setCell(board, x, 8, CircuitBoard.makeCell("Wire4", x, 8))
        }
        val lever = CircuitBoard.makeCell("Lever4", 1, 8)
        lever.value = 15
        CircuitBoard.setCell(board, 1, 8, lever)

        // The pin cells sit on the same row as the wire, so the lever reaches both.
        CircuitBoard.tickBoard(ent)
        assertEquals(15L, ent.side(Side.E), "the west pin value reaches the east pin")
    }

    // ------------------------------------------------------------ programs --
    @Test
    fun `programs compile with statements conditionals and memory`() {
        val program = ProgramExpr.compile(
            """
            -- latch
            if input.W != 0 { mem.q = 1 }
            if input.N != 0 { mem.q = 0 }
            E = mem.q * 255
            """.trimIndent(),
        )
        val memory = LinkedHashMap<String, Long>()
        val set = ProgramExpr.run(program, mapOf(Side.W to 1L), memory, 8, 0)
        assertEquals(255L, set[Side.E])
        val held = ProgramExpr.run(program, emptyMap(), memory, 8, 1)
        assertEquals(255L, held[Side.E], "memory survives between ticks")
        val reset = ProgramExpr.run(program, mapOf(Side.N to 1L), memory, 8, 2)
        assertEquals(0L, reset[Side.E])
    }

    @Test
    fun `counter example counts rising edges`() {
        val program = ProgramExpr.compile(ProgramExpr.examples.first { it.title == "Counter" }.code)
        val memory = LinkedHashMap<String, Long>()
        ProgramExpr.run(program, mapOf(Side.W to 1L), memory, 8, 0)
        ProgramExpr.run(program, mapOf(Side.W to 0L), memory, 8, 1)
        ProgramExpr.run(program, mapOf(Side.W to 1L), memory, 8, 2)
        val third = ProgramExpr.run(program, mapOf(Side.W to 1L), memory, 8, 3)
        assertEquals(2L, third[Side.E])
    }

    @Test
    fun `outputs are clamped to the circuit width`() {
        val program = ProgramExpr.compile("E = 0xFF")
        assertEquals(15L, ProgramExpr.run(program, emptyMap(), LinkedHashMap(), 4, 0)[Side.E])
        assertEquals(255L, ProgramExpr.run(program, emptyMap(), LinkedHashMap(), 8, 0)[Side.E])
    }

    @Test
    fun `every bundled example compiles`() {
        for (example in ProgramExpr.examples) {
            val error = ProgramExpr.check(example.code)
            assertNull(error, "${example.title}: $error")
        }
    }

    @Test
    fun `syntax errors name the line`() {
        val error = ProgramExpr.check("E = input.W\nS = (\n")
        assertNotNull(error)
        assertTrue(error.startsWith("line "), "got $error")

        assertNotNull(ProgramExpr.check("Q = 1"))
        assertNotNull(ProgramExpr.check("E = input.Z"))
        assertNotNull(ProgramExpr.check("E = missingVariable + 1"))
        assertNull(ProgramExpr.check("E = input.W\n"), "a plain program is fine")
    }

    @Test
    fun `the first-generation program wrapper still compiles`() {
        val program = ProgramExpr.compile("return { E = input.W & mask(4), S = 0 }")
        val out = ProgramExpr.run(program, mapOf(Side.W to 255L), LinkedHashMap(), 8, 0)
        assertEquals(15L, out[Side.E])
        assertEquals(0L, out[Side.S])
    }

    @Test
    fun `connected wire sprites follow the neighbouring wires`() {
        val grid = Grid()
        grid.wire(0, 0)
        grid.wire(1, 0)
        grid.wire(0, 1)

        fun links(x: Int, y: Int): Int = Logic.wireLinks { side ->
            grid.get(x + side.dx, y + side.dy)?.let { Logic.isWire(it.type) } == true
        }

        assertEquals(Logic.LINK_E or Logic.LINK_S, links(0, 0))
        assertEquals("WireES", Logic.wireSprite("Wire", links(0, 0)))
        assertEquals("WireW", Logic.wireSprite("Wire", links(1, 0)))
        assertEquals("WireN", Logic.wireSprite("Wire", links(0, 1)))
        assertEquals("", Logic.wireSuffix(0), "an isolated wire has no arms")
        assertEquals("NESW", Logic.wireSuffix(15))
    }

    @Test
    fun `every width shares one sprite and a placeholder shape`() {
        for (bits in Logic.WIDTHS) {
            val wire = S.blockDefs[Logic.wireType(bits)] ?: error("no wire for $bits")
            assertEquals("Wire", wire.texture)
            assertEquals("wire", wire.shape)

            val lever = S.blockDefs[Logic.leverType(bits)] ?: error("no lever for $bits")
            assertEquals("Lever", lever.texture)
            assertEquals("lever", lever.shape)

            val button = S.blockDefs[Logic.buttonType(bits)] ?: error("no button for $bits")
            assertEquals("Button", button.texture)
            assertEquals("button", button.shape)
        }
    }

    @Test
    fun `the wrench width cycle walks the width list`() {
        assertEquals(4, Logic.nextBits(1))
        assertEquals(8, Logic.nextBits(4))
        assertEquals(1, Logic.nextBits(32))

        val cell = Logic.cellDefault("Wire")
        Logic.setBits(cell, 8)
        assertEquals(8, cell.bitWidth)
        cell.value = 0xFF
        Logic.setBits(cell, 4)
        assertEquals(15L, cell.value, "narrowing keeps only the bits that still fit")
    }

    @Test
    fun `legacy width ids are hidden aliases of the shared block`() {
        for (bits in listOf(4, 8, 16, 32)) {
            for (type in listOf("Wire$bits", "Lever$bits", "Button$bits")) {
                val def = S.blockDefs[type] ?: error("missing legacy def $type")
                assertTrue(def.hidden, "$type should not fill the inventory")
                assertEquals(Logic.widthOf(type), bits)
            }
        }
        assertTrue(S.blockDefs["Wire"]!!.hidden.not(), "the real wire is the one in the bag")
        assertEquals("bits", S.blockDefs["Lever"]!!.configure)
    }

    @Test
    fun `wires attach to wireable components, not only to wires`() {
        assertTrue(Logic.connects("Wire"))
        assertTrue(Logic.connects("ANDGate"))
        assertTrue(Logic.connects("Lamp"))
        assertTrue(Logic.connects("Lever"))
        assertTrue(Logic.connects("CircuitBoard16"))
        assertTrue(!Logic.connects("Stone"))

        // Every wireable block names a wrench mode, so the same click has a result.
        assertTrue(Configure.isConfigurable("ANDGate"))
        assertTrue(Configure.isConfigurable("Platform"))
        assertTrue(Configure.isConfigurable("CircuitBoard16"))
        assertTrue(!Configure.isConfigurable("Stone"))
    }
}
