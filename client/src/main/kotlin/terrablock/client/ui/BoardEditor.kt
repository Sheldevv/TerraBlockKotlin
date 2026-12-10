package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.data.Rgb
import terrablock.core.model.PosKey
import terrablock.core.systems.Board
import terrablock.core.systems.BoardCell
import terrablock.core.systems.CircuitBoard
import terrablock.core.systems.Logic
import terrablock.core.systems.LogicCell
import terrablock.core.systems.Side

/**
 * Full-screen circuit board editor.
 *
 * The first version was 4,096 single clicks with a palette and nothing else.
 * This one has tools (stamp, line, rect, eraser, picker), undo/redo, a
 * selection with copy/cut/paste, keyboard placement, rotation, per-cell delay,
 * a frozen simulation with a step button and a live value overlay, which is the
 * feedback loop that makes a clock debuggable.
 */
object BoardEditor {

    private enum class Tool(val label: String) { STAMP("Stamp"), LINE("Line"), RECT("Rect"), ERASE("Erase"), PICK("Pick") }

    private class Part(val id: String, val label: String, val group: String)

    private val palette = listOf(
        Part("Wire", "Wire 1", "Wires"),
        Part("Wire4", "Wire 4", "Wires"),
        Part("Wire8", "Wire 8", "Wires"),
        Part("Wire16", "Wire 16", "Wires"),
        Part("Wire32", "Wire 32", "Wires"),
        Part("ANDGate", "AND", "Gates"),
        Part("ORGate", "OR", "Gates"),
        Part("XORGate", "XOR", "Gates"),
        Part("NOTGate", "NOT", "Gates"),
        Part("NANDGate", "NAND", "Gates"),
        Part("NORGate", "NOR", "Gates"),
        Part("Lever", "Lever", "Sources"),
        Part("Button", "Button", "Sources"),
        Part("Lamp", "Lamp", "Readouts"),
        Part("AnalogLamp", "Bar lamp", "Readouts"),
        Part("Display", "Display", "Readouts"),
    )

    private var open = false
    private var ent: LogicCell? = null
    private var board: Board? = null

    private var tool = Tool.STAMP
    private var part = "Wire"
    private var facing: Side? = null
    private var paletteScroll = 0

    private var cursorX = 0
    private var cursorY = 0
    private var hoverX: Int? = null
    private var hoverY: Int? = null

    private var anchorX: Int? = null
    private var anchorY: Int? = null
    private var dragging = false
    private var erasingWithDrag = false

    private var selX0: Int? = null
    private var selY0: Int? = null
    private var selX1: Int? = null
    private var selY1: Int? = null
    private var selecting = false

    private var clipboard: MutableMap<Long, BoardCell> = HashMap()
    private var clipW = 0
    private var clipH = 0

    private val undo = ArrayDeque<Map<Long, BoardCell>>()
    private val redo = ArrayDeque<Map<Long, BoardCell>>()

    private var paused = false
    private var showValues = true
    private var status: String? = null
    private var statusUntil = 0L

    // Geometry from the last frame, used to map mouse events to cells.
    private var cellSize = 16f
    private var originX = 0f
    private var originY = 0f

    private fun say(text: String) {
        status = text
        statusUntil = System.currentTimeMillis() + 3200
    }

    fun isOpen() = open

    fun openFor(cell: LogicCell?) {
        if (cell == null) return
        if (!Logic.isBoard(cell.type)) return
        val size = Logic.boardSize(cell.type)
        val existing = cell.board
        val target = if (existing == null) Board(size, size) else existing
        target.w = size
        target.h = size
        if (target.pins.values.all { it.dir == "off" }) {
            target.pins[Side.N]!!.apply { dir = "in"; bits = 1 }
            target.pins[Side.S]!!.apply { dir = "out"; bits = 1 }
        }
        cell.board = target
        open = true
        ent = cell
        board = target
        undo.clear()
        redo.clear()
        clipboard = HashMap()
        paused = target.frozen
        cursorX = size / 2
        cursorY = size / 2
        status = null
        selectionClear()
    }

    fun close() {
        board?.frozen = false
        open = false
        ent = null
        board = null
        dragging = false
        erasingWithDrag = false
        selecting = false
    }

    // ------------------------------------------------------------- history --
    private fun snapshot(): Map<Long, BoardCell> {
        val copy = HashMap<Long, BoardCell>()
        for ((key, cell) in board?.cells ?: emptyMap<Long, BoardCell>()) copy[key] = cell.copyOf()
        return copy
    }

    private fun pushUndo() {
        undo.addLast(snapshot())
        if (undo.size > 80) undo.removeFirst()
        redo.clear()
    }

    private fun restore(state: Map<Long, BoardCell>) {
        val target = board ?: return
        target.cells.clear()
        for ((key, cell) in state) target.cells[key] = cell.copyOf()
    }

    private fun undoEdit() {
        val previous = undo.removeLastOrNull() ?: return say("Nothing to undo")
        redo.addLast(snapshot())
        restore(previous)
        say("Undo")
    }

    private fun redoEdit() {
        val next = redo.removeLastOrNull() ?: return say("Nothing to redo")
        undo.addLast(snapshot())
        restore(next)
        say("Redo")
    }

    // -------------------------------------------------------------- editing --
    private fun togglePause() {
        paused = !paused
        board?.frozen = paused
        say(if (paused) "Simulation frozen - . steps one tick" else "Simulation running")
    }

    private fun step() {
        val target = board ?: return
        target.frozen = true
        paused = true
        CircuitBoard.stepBoard(target)
        say("One tick")
    }

    private fun defaultFacing(type: String): Side? = if (Logic.isGate(type)) Side.E else null

    private fun rotate(): Boolean {
        val target = board ?: return false
        val x = hoverX ?: cursorX
        val y = hoverY ?: cursorY
        val existing = target.cells[PosKey.of(x, y)]
        if (existing != null && !Logic.isWire(existing.type)) {
            val order = listOf(Side.E, Side.S, Side.W, Side.N)
            val current = existing.facing
            existing.facing = if (current == null) order[0] else order[(order.indexOf(current) + 1) % order.size]
            say("${Logic.displayType(existing.type)} outputs ${NetSimLabel.of(existing)}")
            return true
        }
        val order = listOf(Side.E, Side.S, Side.W, Side.N)
        facing = when (facing) {
            null -> order[0]
            Side.N -> null
            else -> order[(order.indexOf(facing) + 1) % order.size]
        }
        say(if (facing == null) "Placement: default facing" else "Placement facing: ${facing!!.name}")
        return true
    }

    private object NetSimLabel {
        fun of(cell: BoardCell): String {
            val sides = terrablock.core.systems.NetSim.outputSides(cell)
            return if (sides.isEmpty()) "-" else sides.joinToString("+") { it.name }
        }
    }

    private fun changeDelay(delta: Int) {
        val target = board ?: return
        val x = hoverX ?: cursorX
        val y = hoverY ?: cursorY
        val cell = target.cells[PosKey.of(x, y)] ?: return
        cell.delay = (cell.delay + delta).coerceIn(0, CircuitBoard.MAX_DELAY)
        say("${Logic.displayType(cell.type)} delay ${cell.delay} tick(s)")
    }

    private fun placeCell(x: Int, y: Int) {
        val target = board ?: return
        if (!inBounds(x, y)) return
        // A pin cell may hold a wire (that is how the pin connects) but never a
        // part, which would replace the pin's own value.
        if (CircuitBoard.isPinCell(target, x, y) && !Logic.isWire(part)) {
            say("Pin cells only accept wires - parts would overwrite the pin")
            return
        }
        val key = PosKey.of(x, y)
        val existing = target.cells[key]
        val wanted = facing ?: defaultFacing(part)
        if (existing != null && existing.type == part && existing.facing == wanted) return
        target.cells[key] = CircuitBoard.makeCell(part, x, y, facing)
    }

    private fun eraseCell(x: Int, y: Int) {
        val target = board ?: return
        if (!inBounds(x, y)) return
        if (CircuitBoard.isPinCell(target, x, y)) {
            say("Pin cells cannot be erased")
            return
        }
        target.cells.remove(PosKey.of(x, y))
    }

    private fun inBounds(x: Int, y: Int): Boolean {
        val target = board ?: return false
        return x >= 0 && y >= 0 && x < target.w && y < target.h
    }

    private fun lineTo(x0: Int, y0: Int, x1: Int, y1: Int, erase: Boolean = false) {
        val steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))
        for (i in 0..steps) {
            val t = if (steps == 0) 0f else i.toFloat() / steps
            val x = Math.round(x0 + (x1 - x0) * t)
            val y = Math.round(y0 + (y1 - y0) * t)
            if (erase) eraseCell(x, y) else placeCell(x, y)
        }
    }

    private fun rectOutline(x0: Int, y0: Int, x1: Int, y1: Int, erase: Boolean = false) {
        val left = Math.min(x0, x1)
        val right = Math.max(x0, x1)
        val top = Math.min(y0, y1)
        val bottom = Math.max(y0, y1)
        for (x in left..right) {
            if (erase) {
                eraseCell(x, top); eraseCell(x, bottom)
            } else {
                placeCell(x, top); placeCell(x, bottom)
            }
        }
        for (y in top..bottom) {
            if (erase) {
                eraseCell(left, y); eraseCell(right, y)
            } else {
                placeCell(left, y); placeCell(right, y)
            }
        }
    }

    // ------------------------------------------------------------ selection --
    private fun selectionClear() {
        selX0 = null
        selY0 = null
        selX1 = null
        selY1 = null
        selecting = false
    }

    private fun selBounds(): IntArray? {
        val x0 = selX0 ?: return null
        val y0 = selY0 ?: return null
        val x1 = selX1 ?: return null
        val y1 = selY1 ?: return null
        return intArrayOf(
            Math.min(x0, x1), Math.min(y0, y1),
            Math.max(x0, x1), Math.max(y0, y1),
        )
    }

    private fun copySelection(cut: Boolean) {
        val bounds = selBounds()
        if (bounds == null) return say("Ctrl+drag to select first")
        val x0 = bounds[0]
        val y0 = bounds[1]
        val x1 = bounds[2]
        val y1 = bounds[3]
        val target = board ?: return
        val copied = HashMap<Long, BoardCell>()
        for (y in y0..y1) {
            for (x in x0..x1) {
                val cell = target.cells[PosKey.of(x, y)] ?: continue
                copied[PosKey.of(x - x0, y - y0)] = cell.copyOf()
            }
        }
        if (copied.isEmpty()) return say("Selection is empty")
        if (cut) pushUndo()
        clipboard = copied
        clipW = x1 - x0 + 1
        clipH = y1 - y0 + 1
        if (cut) {
            for (y in y0..y1) for (x in x0..x1) target.cells.remove(PosKey.of(x, y))
            say("Cut ${copied.size} cells")
        } else {
            say("Copied ${copied.size} cells")
        }
    }

    private fun pasteAtCursor() {
        if (clipboard.isEmpty()) return say("Clipboard is empty")
        val target = board ?: return
        pushUndo()
        for ((key, cell) in clipboard) {
            val x = cursorX + PosKey.xOf(key)
            val y = cursorY + PosKey.yOf(key)
            if (!inBounds(x, y) || CircuitBoard.isPinCell(target, x, y)) continue
            val copy = cell.copyOf()
            copy.x = x
            copy.y = y
            target.cells[PosKey.of(x, y)] = copy
        }
        say("Pasted ${clipboard.size} cells at $cursorX,$cursorY")
    }

    private fun deleteSelection() {
        val bounds = selBounds()
        val target = board ?: return
        if (bounds == null) {
            eraseCell(cursorX, cursorY)
            return
        }
        pushUndo()
        for (y in bounds[1]..bounds[3]) {
            for (x in bounds[0]..bounds[2]) {
                if (!CircuitBoard.isPinCell(target, x, y)) target.cells.remove(PosKey.of(x, y))
            }
        }
        say("Cleared selection")
    }

    // ----------------------------------------------------------------- draw --
    fun draw(sw: Float, sh: Float) {
        if (!open) return
        val target = board ?: return
        Draw.rect(0f, 0f, sw, sh, Draw.c(Theme.bg))
        Layout.speckle(0f, 0f, sw, sh, Rgb(1f, 1f, 1f), 0.025f, 32f)

        val pad = Theme.LG
        Menus.screenTitle(
            "Circuit board ${target.w} x ${target.h}",
            Box(pad, Theme.MD, sw - pad * 2, Theme.px(34f)),
            "Esc close   Ctrl+Z undo   F3 values",
        )

        var y = Theme.MD + Theme.px(34f) + Theme.SM
        drawToolbar(pad, y, sw - pad * 2)

        val top = y + Theme.px(34f) + Theme.SM
        val bodyH = sh - top - Theme.LG
        val palW = Theme.px(176f)
        val railW = Theme.px(266f)
        val gridX = pad + palW + Theme.LG
        val gridW = sw - gridX - railW - pad - Theme.LG

        drawPalette(Box(pad, top, palW, bodyH))
        drawGrid(Box(gridX, top, gridW, bodyH), target)
        drawRail(Box(gridX + gridW + Theme.LG, top, railW, bodyH), target)

        if (status != null && System.currentTimeMillis() < statusUntil) {
            Draw.text(status!!, pad, sh - Theme.LG - Fonts.size(TextRole.CAPTION), TextRole.CAPTION, Draw.c(Theme.gold))
        }
    }

    private fun drawToolbar(x: Float, y: Float, w: Float) {
        val h = Theme.px(30f)
        var cx = x
        for (value in Tool.values()) {
            val label = value.label
            val bw = Fonts.width(label, TextRole.CAPTION) + Theme.LG * 2
            val kind = if (tool == value) Widgets.Kind.PRIMARY else Widgets.Kind.SECONDARY
            if (Widgets.button(cx, y, bw, h, label, kind)) {
                tool = value
                anchorX = null
                anchorY = null
                say("${value.label} tool")
            }
            cx += bw + Theme.XS
        }
        cx += Theme.MD
        val pauseW = Fonts.width("Pause", TextRole.CAPTION) + Theme.LG * 2
        if (Widgets.button(cx, y, pauseW, h, if (paused) "Run" else "Pause", if (paused) Widgets.Kind.PRIMARY else Widgets.Kind.SECONDARY)) togglePause()
        cx += pauseW + Theme.XS
        val stepW = Fonts.width("Step", TextRole.CAPTION) + Theme.LG * 2
        if (Widgets.button(cx, y, stepW, h, "Step", Widgets.Kind.SECONDARY)) step()
        cx += stepW + Theme.XS

        val undoW = Theme.px(58f)
        if (Widgets.button(cx, y, undoW, h, "Undo", Widgets.Kind.GHOST)) undoEdit()
        cx += undoW + Theme.XS
        if (Widgets.button(cx, y, undoW, h, "Redo", Widgets.Kind.GHOST)) redoEdit()
        cx += undoW + Theme.MD

        Draw.text(
            "facing ${facing?.name ?: "auto"}   R rotates   wheel scrolls parts",
            cx, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), h),
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.textRight(
            if (paused) "frozen" else "engine ${board?.lastVisits ?: 0} visits",
            x, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), h), w,
            TextRole.CAPTION, Draw.c(if (paused) Theme.gold else Theme.textDim),
        )
    }

    private fun drawPalette(box: Box) {
        val content = Layout.panel(box, "Parts")
        val rowH = Theme.px(26f)
        val list = ArrayList<Any>()
        var lastGroup = ""
        for (item in palette) {
            if (item.group != lastGroup) {
                lastGroup = item.group
                list += item.group
            }
            list += item
        }
        val visible = Math.max(1, ((content.h - Theme.SM) / (rowH + 2f)).toInt())
        paletteScroll = paletteScroll.coerceIn(0, Math.max(0, list.size - visible))

        var index = paletteScroll
        var y = content.y
        while (index < list.size && y + rowH <= content.bottom) {
            when (val entry = list[index]) {
                is String -> {
                    Draw.text(entry.uppercase(), content.x, y + Theme.SM, TextRole.CAPTION, Draw.c(Theme.textDim))
                    y += rowH * 0.72f
                }

                is Part -> {
                    val active = part == entry.id
                    val hovered = Widgets.over(content.x, y, content.w, rowH)
                    if (active) {
                        Draw.round(content.x, y, content.w, rowH, Theme.radiusSm, Draw.c(Theme.accent, 0.16f))
                        Draw.round(content.x, y + Theme.px(3f), Theme.px(2.5f), rowH - Theme.px(6f), 2f, Draw.c(Theme.accent))
                    } else if (hovered) {
                        Draw.round(content.x, y, content.w, rowH, Theme.radiusSm, Draw.c(Theme.surfaceHi, 0.65f))
                    }
                    Draw.text(
                        entry.label, content.x + Theme.MD, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), rowH),
                        TextRole.CAPTION,
                        Draw.c(if (active) Theme.accent else if (hovered) Theme.text else Theme.textMuted),
                    )
                    if (Widgets.clicked(content.x, y, content.w, rowH)) {
                        part = entry.id
                        tool = Tool.STAMP
                        say("${entry.label} selected")
                    }
                    y += rowH + 2f
                }
            }
            index++
        }
    }

    private fun drawGrid(box: Box, target: Board) {
        Draw.round(box.x, box.y, box.w, box.h, Theme.radius, Draw.c(Theme.surfaceLo))
        Draw.roundOutline(box.x, box.y, box.w, box.h, Theme.radius, Draw.c(Theme.border, 0.9f))

        cellSize = Math.max(5f, Math.floor(Math.min((box.w - Theme.MD * 2) / target.w, (box.h - Theme.MD * 2) / target.h).toDouble()).toFloat())
        val totalW = cellSize * target.w
        val totalH = cellSize * target.h
        originX = box.x + (box.w - totalW) / 2f
        originY = box.y + (box.h - totalH) / 2f

        val gridColor = Draw.c(Theme.border, 0.22f)
        for (gx in 0..target.w) {
            val x = originX + gx * cellSize
            Draw.line(x, originY, x, originY + totalH, gridColor)
        }
        for (gy in 0..target.h) {
            val yy = originY + gy * cellSize
            Draw.line(originX, yy, originX + totalW, yy, gridColor)
        }

        // Selection tint sits under the cells.
        val bounds = selBounds()
        if (bounds != null) {
            Draw.rect(
                originX + bounds[0] * cellSize, originY + bounds[1] * cellSize,
                (bounds[2] - bounds[0] + 1) * cellSize, (bounds[3] - bounds[1] + 1) * cellSize,
                Draw.c(Theme.gold, 0.12f),
            )
            Draw.rectOutline(
                originX + bounds[0] * cellSize, originY + bounds[1] * cellSize,
                (bounds[2] - bounds[0] + 1) * cellSize, (bounds[3] - bounds[1] + 1) * cellSize,
                Draw.c(Theme.gold, 0.6f),
            )
        }

        drawPins(target)

        for (cell in target.cells.values) {
            if (cell.x < 0 || cell.y < 0 || cell.x >= target.w || cell.y >= target.h) continue
            drawCell(cell, originX + cell.x * cellSize, originY + cell.y * cellSize, cellSize)
        }

        // Ghost preview for the pending line / rect anchor.
        val ax = anchorX
        val ay = anchorY
        if (ax != null && ay != null && tool != Tool.STAMP && tool != Tool.ERASE) {
            Draw.rect(originX + ax * cellSize, originY + ay * cellSize, cellSize, cellSize, Draw.c(Theme.gold, 0.35f))
        }

        // Mouse hover.
        val (mx, my) = Widgets.mouse()
        if (mx >= originX && mx < originX + totalW && my >= originY && my < originY + totalH) {
            val bx = Math.floor(((mx - originX) / cellSize).toDouble()).toInt()
            val by = Math.floor(((my - originY) / cellSize).toDouble()).toInt()
            hoverX = bx
            hoverY = by
            Draw.rect(originX + bx * cellSize, originY + by * cellSize, cellSize, cellSize, Draw.c(Theme.gold, 0.16f))
            Draw.rectOutline(
                originX + bx * cellSize, originY + by * cellSize, cellSize, cellSize,
                Draw.c(Theme.gold, 0.55f),
            )
        } else {
            hoverX = null
            hoverY = null
        }

        // Keyboard cursor.
        if (inBounds(cursorX, cursorY)) {
            Draw.rectOutline(
                originX + cursorX * cellSize - 1f, originY + cursorY * cellSize - 1f,
                cellSize + 2f, cellSize + 2f, Draw.c(Theme.accent),
            )
        }
    }

    private fun drawPins(board: Board) {
        for (side in Side.values()) {
            val pin = board.pins[side] ?: continue
            val coords = CircuitBoard.pinCoords(board, side) ?: continue
            val (bx, by) = coords
            val x = originX + bx * cellSize
            val y = originY + by * cellSize
            val color = when (pin.dir) {
                "in" -> Theme.info
                "out" -> Theme.danger
                "inout" -> Theme.gold
                else -> Theme.textDim
            }
            Draw.rect(x, y, cellSize, cellSize, Draw.c(color, 0.22f))
            Draw.rectOutline(x, y, cellSize, cellSize, Draw.c(color, if (pin.dir == "off") 0.35f else 0.9f))
            if (cellSize >= 14f) {
                Draw.textCentered(
                    side.name, x, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), cellSize),
                    cellSize, TextRole.CAPTION, Draw.c(color),
                )
            }
            val occupant = board.cells[PosKey.of(bx, by)]
            if (occupant != null && !Logic.isWire(occupant.type)) {
                Draw.line(x, y, x + cellSize, y + cellSize, Draw.c(Theme.danger))
                Draw.line(x + cellSize, y, x, y + cellSize, Draw.c(Theme.danger))
            }
        }
    }

    private fun drawCell(cell: BoardCell, x: Float, y: Float, size: Float) {
        val color = when {
            Logic.isWire(cell.type) -> Rgb(0.62f, 0.22f, 0.20f)
            cell.type == "Lever" -> Rgb(0.90f, 0.76f, 0.32f)
            cell.type == "Button" -> Rgb(0.90f, 0.52f, 0.32f)
            Logic.GATES.contains(cell.type) -> Rgb(0.40f, 0.68f, 0.92f)
            cell.type == "Lamp" || cell.type == "AnalogLamp" -> Rgb(1f, 0.94f, 0.42f)
            cell.type == "Display" -> Rgb(0.55f, 0.85f, 0.95f)
            else -> Rgb(0.68f, 0.68f, 0.72f)
        }
        val intensity = if (cell.value > 0L) 1f else 0.34f

        if (Logic.isWire(cell.type)) {
            val thick = Math.max(2f, size * 0.22f)
            val cx = x + size / 2f
            val cy = y + size / 2f
            val alpha = 0.34f + intensity * 0.56f
            val col = Draw.c(color, alpha)
            // Same connected rule as the world sprites: only draw the arms that reach a wire.
            val links = Logic.wireLinks { side ->
                board?.cells?.get(PosKey.of(cell.x + side.dx, cell.y + side.dy))
                    ?.let { Logic.connects(it.type) } == true
            }
            Draw.rect(cx - thick / 2f, cy - thick / 2f, thick, thick, col)
            if (links and Logic.LINK_N != 0) Draw.rect(cx - thick / 2f, y, thick, size / 2f, col)
            if (links and Logic.LINK_S != 0) Draw.rect(cx - thick / 2f, cy, thick, size / 2f, col)
            if (links and Logic.LINK_W != 0) Draw.rect(x, cy - thick / 2f, size / 2f, thick, col)
            if (links and Logic.LINK_E != 0) Draw.rect(cx, cy - thick / 2f, size / 2f, thick, col)
            if (size >= 22f && cell.bitWidth > 1) {
                Draw.textCentered(
                    cell.bitWidth.toString(), x, y + 1f, size,
                    TextRole.CAPTION, Draw.c(Theme.bg, 0.9f),
                )
            }
        } else {
            Draw.round(x + 1f, y + 1f, size - 2f, size - 2f, 2f, Draw.c(color, 0.22f + intensity * 0.28f))
            Draw.roundOutline(x + 1f, y + 1f, size - 2f, size - 2f, 2f, Draw.c(color, 0.55f + intensity * 0.45f))
            if (size >= 15f) {
                when {
                    Logic.GATES.contains(cell.type) -> Draw.textCentered(
                        Logic.GATE_LABELS[cell.type] ?: "?", x, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), size),
                        size, TextRole.CAPTION, Draw.c(Theme.text),
                    )

                    cell.type == "Lever" || cell.type == "Button" -> Draw.circle(
                        x + size / 2f, y + size / 2f, size * 0.22f,
                        Draw.c(color, if (cell.value > 0L) 1f else 0.5f),
                    )

                    cell.type == "Lamp" || cell.type == "AnalogLamp" -> Draw.circle(
                        x + size / 2f, y + size / 2f, size * 0.26f,
                        Draw.c(Rgb(1f, 0.92f, 0.35f), if (cell.value > 0L) 1f else 0.34f),
                    )

                    cell.type == "Display" -> Draw.textCentered(
                        cell.value.toString().take(4), x, y + Fonts.baseline(Fonts.size(TextRole.CAPTION), size),
                        size, TextRole.CAPTION, Draw.c(if (cell.value > 0L) Theme.accent else Theme.textDim),
                    )
                }
            }
        }

        // Live value overlay: the whole point of editing with the net running.
        if (showValues && size >= 17f && cell.value > 0L && !Logic.isWire(cell.type) && cell.type != "Display") {
            Draw.textRight(
                cell.value.toString().take(5), x, y + size - Fonts.size(TextRole.CAPTION) - 1f, size - 2f,
                TextRole.CAPTION, Draw.c(Theme.gold),
            )
        }

        // Rotation tick mark on the output side.
        val face = cell.facing
        if (face != null && !Logic.isWire(cell.type) && size >= 14f) {
            val cx = x + size / 2f
            val cy = y + size / 2f
            Draw.lineThick(cx, cy, cx + face.dx * size * 0.42f, cy + face.dy * size * 0.42f, 1.5f, Draw.c(Theme.gold, 0.85f))
        }

        if (cell.delay > 0 && size >= 14f) {
            Draw.text(
                "+${cell.delay}", x + 1f, y + size - Fonts.size(TextRole.CAPTION) - 1f,
                TextRole.CAPTION, Draw.c(Theme.info),
            )
        }
        if (cell.unstable) {
            Draw.circle(x + size - 3f, y + 3f, 2f, Draw.c(Theme.danger))
        }
    }

    private fun drawRail(box: Box, target: Board) {
        val pinsH = Theme.px(268f)
        val pinsBox = Box(box.x, box.y, box.w, pinsH)
        val pins = Layout.panel(pinsBox, "Pins", "click to cycle")

        var y = pins.y
        for ((index, side) in Side.values().withIndex()) {
            val pin = target.pins[side] ?: continue
            val rowY = y + index * Theme.px(44f)
            if (rowY + Theme.px(40f) > pins.bottom) break
            val color = when (pin.dir) {
                "in" -> Theme.info
                "out" -> Theme.danger
                "inout" -> Theme.gold
                else -> Theme.textDim
            }
            Draw.text(side.name, pins.x, rowY + Theme.SM, TextRole.LABEL, Draw.c(Theme.text))
            val dBx = pins.x + Theme.px(24f)
            val dBy = rowY + Fonts.size(TextRole.LABEL) + Theme.SM
            Draw.round(dBx, dBy, Theme.px(70f), Theme.px(24f), Theme.radiusSm, Draw.c(color, 0.22f))
            Draw.roundOutline(dBx, dBy, Theme.px(70f), Theme.px(24f), Theme.radiusSm, Draw.c(color, 0.7f))
            Draw.textCentered(
                pin.dir.uppercase(), dBx, dBy + Fonts.baseline(Fonts.size(TextRole.CAPTION), Theme.px(24f)),
                Theme.px(70f), TextRole.CAPTION, Draw.c(color),
            )
            if (Widgets.clicked(dBx, dBy, Theme.px(70f), Theme.px(24f))) {
                pin.dir = when (pin.dir) {
                    "off" -> "in"
                    "in" -> "out"
                    "out" -> "inout"
                    else -> "off"
                }
            }
            val bBx = dBx + Theme.px(78f)
            Draw.round(bBx, dBy, Theme.px(40f), Theme.px(24f), Theme.radiusSm, Draw.c(Theme.surfaceLo))
            Draw.roundOutline(bBx, dBy, Theme.px(40f), Theme.px(24f), Theme.radiusSm, Draw.c(Theme.border, 0.9f))
            Draw.textCentered(
                "${pin.bits}b", bBx, dBy + Fonts.baseline(Fonts.size(TextRole.CAPTION), Theme.px(24f)),
                Theme.px(40f), TextRole.CAPTION, Draw.c(Theme.textMuted),
            )
            if (Widgets.clicked(bBx, dBy, Theme.px(40f), Theme.px(24f))) {
                pin.bits = when (pin.bits) {
                    1 -> 4
                    4 -> 8
                    8 -> 16
                    16 -> 32
                    else -> 1
                }
            }
            val live = target.cells[PosKey.of(
                CircuitBoard.pinCoords(target, side)?.first ?: 0,
                CircuitBoard.pinCoords(target, side)?.second ?: 0,
            )]?.value ?: 0L
            Draw.textRight("= $live", pins.x, dBy + Theme.SM, pins.w, TextRole.CAPTION, Draw.c(if (live > 0) Theme.accent else Theme.textDim))
        }

        val cellBox = Box(box.x, box.y + pinsH + Theme.SM, box.w, box.h - pinsH - Theme.SM)
        val cell = Layout.panel(cellBox, "Cell", if (paused) "frozen" else "running")
        val cx = hoverX ?: cursorX
        val cy = hoverY ?: cursorY
        val hovered = target.cells[PosKey.of(cx, cy)]

        Draw.text("$cx, $cy", cell.x, cell.y, TextRole.CAPTION, Draw.c(Theme.textDim))
        var rowY = cell.y + Fonts.size(TextRole.CAPTION) + Theme.SM
        if (hovered == null) {
            Draw.text("empty", cell.x, rowY, TextRole.BODY, Draw.c(Theme.textMuted))
        } else {
            Draw.text(Logic.displayType(hovered.type), cell.x, rowY, TextRole.BODY, Draw.c(Theme.text))
            rowY += Fonts.size(TextRole.BODY) + Theme.XS
            Draw.text(
                "${hovered.bitWidth} bit   value ${hovered.value}   delay ${hovered.delay}",
                cell.x, rowY, TextRole.CAPTION, Draw.c(Theme.textMuted),
            )
            rowY += Fonts.size(TextRole.CAPTION) + Theme.XS
            val outputs = NetSimLabel.of(hovered)
            Draw.text(
                "out $outputs" + (hovered.widthNote?.let { "   $it" } ?: ""),
                cell.x, rowY, TextRole.CAPTION, Draw.c(Theme.textDim),
            )
            rowY += Fonts.size(TextRole.CAPTION) + Theme.XS
            if (hovered.unstable) {
                Draw.text("oscillating", cell.x, rowY, TextRole.CAPTION, Draw.c(Theme.danger))
            }
        }

        val bw = (cell.w - Theme.SM) / 2f
        var by = cell.bottom - Theme.px(34f) * 3 - Theme.SM
        if (Widgets.button(cell.x, by, bw, Theme.px(28f), "Rotate", Widgets.Kind.SECONDARY, hint = "R")) rotate()
        if (Widgets.button(cell.x + bw + Theme.SM, by, bw, Theme.px(28f), "Delete", Widgets.Kind.GHOST, hint = "Del")) deleteSelection()
        by += Theme.px(32f)
        if (Widgets.button(cell.x, by, bw, Theme.px(28f), "Delay -", Widgets.Kind.GHOST)) changeDelay(-1)
        if (Widgets.button(cell.x + bw + Theme.SM, by, bw, Theme.px(28f), "Delay +", Widgets.Kind.GHOST)) changeDelay(1)

        Draw.text(
            "Ctrl+Z undo   Ctrl+C/V copy",
            cell.x, cell.bottom - Theme.px(46f), TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.text(
            "Space place   Del erase",
            cell.x, cell.bottom - Theme.px(30f), TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    // --------------------------------------------------------------- input --
    fun mousePressed(x: Float, y: Float, button: Int) {
        if (!open) return
        Widgets.mousePressed(x.toInt(), y.toInt(), button - 1)
        val target = board ?: return

        // Only the grid area handled here; widgets consume their own clicks.
        val gx = gridCell(x, y) ?: return
        val (cx, cy) = gx
        cursorX = cx
        cursorY = cy
        val ctrl = Raylib.IsKeyDown(Raylib.KEY_LEFT_CONTROL) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_CONTROL)

        if (button == 3) {
            val picked = target.cells[PosKey.of(cx, cy)]
            if (picked != null) {
                part = picked.type
                facing = picked.facing
                tool = Tool.STAMP
                say("Picked ${Logic.displayType(picked.type)}")
            }
            return
        }

        if (button == 2) {
            pushUndo()
            eraseCell(cx, cy)
            dragging = true
            erasingWithDrag = true
            return
        }

        if (ctrl) {
            selX0 = cx
            selY0 = cy
            selX1 = cx
            selY1 = cy
            selecting = true
            dragging = true
            return
        }

        when (tool) {
            Tool.STAMP -> {
                pushUndo()
                placeCell(cx, cy)
                dragging = true
                erasingWithDrag = false
            }

            Tool.ERASE -> {
                pushUndo()
                eraseCell(cx, cy)
                dragging = true
                erasingWithDrag = true
            }

            Tool.PICK -> {
                val picked = target.cells[PosKey.of(cx, cy)]
                if (picked == null) say("Nothing to pick here")
                else {
                    part = picked.type
                    facing = picked.facing
                    tool = Tool.STAMP
                    say("Picked ${Logic.displayType(picked.type)}")
                }
            }

            Tool.LINE, Tool.RECT -> {
                val ax = anchorX
                val ay = anchorY
                if (ax == null || ay == null) {
                    anchorX = cx
                    anchorY = cy
                    say(if (tool == Tool.LINE) "Line from $cx,$cy - click the far end" else "Rect from $cx,$cy - click the far corner")
                } else {
                    pushUndo()
                    if (tool == Tool.LINE) lineTo(ax, ay, cx, cy) else rectOutline(ax, ay, cx, cy)
                    anchorX = null
                    anchorY = null
                }
            }
        }
    }

    private fun gridCell(x: Float, y: Float): Pair<Int, Int>? {
        val target = board ?: return null
        if (cellSize <= 0f) return null
        val bx = Math.floor(((x - originX) / cellSize).toDouble()).toInt()
        val by = Math.floor(((y - originY) / cellSize).toDouble()).toInt()
        if (!inBounds(bx, by)) return null
        return bx to by
    }

    fun mouseMoved(x: Float, y: Float, leftDown: Boolean, rightDown: Boolean) {
        if (!open) return
        Widgets.mouseMoved(x.toInt(), y.toInt())
        if (!leftDown && !rightDown) {
            dragging = false
            selecting = false
            erasingWithDrag = false
            return
        }
        val target = board ?: return
        val (cx, cy) = gridCell(x, y) ?: return
        cursorX = cx
        cursorY = cy
        if (selecting) {
            selX1 = cx
            selY1 = cy
            return
        }
        if (!dragging) return
        if (erasingWithDrag || rightDown) {
            eraseCell(cx, cy)
        } else if (tool == Tool.STAMP) {
            placeCell(cx, cy)
        }
    }

    fun wheel(delta: Int) {
        if (!open) return
        paletteScroll = (paletteScroll - delta).coerceAtLeast(0)
    }

    fun handleKey(key: Int) {
        if (!open) return
        val target = board ?: return
        val ctrl = Raylib.IsKeyDown(Raylib.KEY_LEFT_CONTROL) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_CONTROL)
        val step = if (Raylib.IsKeyDown(Raylib.KEY_LEFT_SHIFT) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_SHIFT)) 8 else 1

        if (ctrl) {
            when (key) {
                Raylib.KEY_Z -> undoEdit()
                Raylib.KEY_Y -> redoEdit()
                Raylib.KEY_C -> copySelection(false)
                Raylib.KEY_X -> copySelection(true)
                Raylib.KEY_V -> pasteAtCursor()
                Raylib.KEY_A -> {
                    selX0 = 0
                    selY0 = 0
                    selX1 = target.w - 1
                    selY1 = target.h - 1
                }
            }
            return
        }

        when (key) {
            Raylib.KEY_E, Raylib.KEY_ESCAPE -> close()
            Raylib.KEY_LEFT -> cursorX = (cursorX - step).coerceAtLeast(0)
            Raylib.KEY_RIGHT -> cursorX = (cursorX + step).coerceAtMost(target.w - 1)
            Raylib.KEY_UP -> cursorY = (cursorY - step).coerceAtLeast(0)
            Raylib.KEY_DOWN -> cursorY = (cursorY + step).coerceAtMost(target.h - 1)
            Raylib.KEY_SPACE, Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER -> {
                pushUndo()
                placeCell(cursorX, cursorY)
            }

            Raylib.KEY_R -> rotate()
            Raylib.KEY_DELETE, Raylib.KEY_BACKSPACE -> deleteSelection()
            Raylib.KEY_P -> togglePause()
            Raylib.KEY_PERIOD -> step()
            Raylib.KEY_F3 -> {
                showValues = !showValues
                say(if (showValues) "Value overlay on" else "Value overlay off")
            }

            Raylib.KEY_ONE -> tool = Tool.STAMP
            Raylib.KEY_TWO -> tool = Tool.LINE
            Raylib.KEY_THREE -> tool = Tool.RECT
            Raylib.KEY_FOUR -> tool = Tool.ERASE
            Raylib.KEY_FIVE -> tool = Tool.PICK
            Raylib.KEY_LEFT_BRACKET -> changeDelay(-1)
            Raylib.KEY_RIGHT_BRACKET -> changeDelay(1)
            Raylib.KEY_TAB -> {
                val index = palette.indexOfFirst { it.id == part }
                part = palette[(index + 1).mod(palette.size)].id
            }
        }
    }
}
