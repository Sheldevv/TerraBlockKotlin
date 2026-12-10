package terrablock.core.systems

import terrablock.core.Cfg
import terrablock.core.S

/**
 * A programmable circuit: reads the four neighbouring values, runs the cell's
 * compiled program and drives all four sides.
 *
 * The compile happens once per edit and is cached on the cell, so the per-tick
 * path only evaluates. A failing program zeroes its outputs and keeps the error
 * on the cell for the editor and the HUD to show.
 */
object Programmable {

    private const val G = Cfg.GRID

    /** Widths the editor offers; a program can drive any of them. */
    val WIDTHS = intArrayOf(1, 4, 8, 16, 32)

    fun programFor(cell: LogicCell): ProgramExpr.Program {
        val code = cell.code ?: Logic.DEFAULT_PROGRAM
        val cached = cell.compiled
        if (cached != null && cell.compiledCode == code) return cached
        val program = ProgramExpr.compile(code)
        cell.compiled = program
        cell.compiledCode = code
        return program
    }

    fun tickProgrammable(cell: LogicCell) {
        val input = HashMap<Side, Long>()
        for (side in Side.values()) {
            val neighbour = Logic.get(cell.x + side.dx * G, cell.y + side.dy * G)
            input[side] = if (neighbour != null) {
                Logic.readValueTowards(neighbour, side.opposite.dx, side.opposite.dy)
            } else {
                0L
            }
        }
        cell.lastInputs = LongArray(4) { input[Side.values()[it]] ?: 0L }

        val program = try {
            programFor(cell)
        } catch (e: ProgramExpr.ProgramError) {
            fail(cell, e.detail())
            return
        } catch (e: Exception) {
            fail(cell, e.message ?: "Compile failed")
            return
        }

        val result = try {
            ProgramExpr.run(program, input, cell.memory, cell.bitWidth, S.tickCount)
        } catch (e: ProgramExpr.ProgramError) {
            fail(cell, e.detail())
            return
        } catch (e: Exception) {
            fail(cell, e.message ?: "Program failed")
            return
        }

        val outputs = LongArray(4)
        val mask = Logic.mask(cell.bitWidth)
        for (side in Side.values()) outputs[side.ordinal] = (result[side] ?: 0L) and mask
        cell.outputs = outputs
        cell.error = null
        cell.value = outputs.fold(0L) { acc, v -> acc or v }
        cell.widthNote = program.warnings.firstOrNull()
    }

    private fun fail(cell: LogicCell, message: String) {
        cell.outputs = LongArray(4)
        cell.value = 0
        cell.error = message
    }

    fun resetMemory(cell: LogicCell) {
        cell.memory.clear()
        cell.pending = 0
        cell.dueAt = 0
    }

    /** Compiles without running, for the editor's live diagnostics. */
    fun diagnose(source: String?): Pair<ProgramExpr.Program?, String?> = try {
        ProgramExpr.compile(source) to null
    } catch (e: ProgramExpr.ProgramError) {
        null to e.detail()
    } catch (e: Exception) {
        null to (e.message ?: "Compile failed")
    }

    /** One-line state summary for the inspector and the HUD tooltip. */
    fun summary(cell: LogicCell): String {
        val bits = "${cell.bitWidth} bit"
        cell.error?.let { return "$bits  error: $it" }
        val mem = if (cell.memory.isEmpty()) "" else "  ${cell.memory.entries.joinToString(" ") { (k, v) -> "$k=$v" }}"
        return "$bits  E=${cell.output(Side.E)} S=${cell.output(Side.S)}$mem"
    }
}
