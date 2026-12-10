package terrablock.client.ui

import com.raylib.Raylib
import terrablock.client.render.Draw
import terrablock.client.render.Fonts
import terrablock.client.render.TextRole
import terrablock.client.render.Theme
import terrablock.core.data.Rgb
import terrablock.core.systems.Logic
import terrablock.core.systems.LogicCell
import terrablock.core.systems.ProgramExpr
import terrablock.core.systems.Programmable
import terrablock.core.systems.Side

/**
 * Text editor for a programmable circuit.
 *
 * The first version was a single buffer that only accepted characters at the
 * end. This one behaves like an editor: caret movement, selection, clipboard,
 * undo/redo, auto-indent, syntax colouring, live compilation with the error
 * line underlined, and a rail with the grammar, worked examples, live inputs,
 * output width and the circuit's memory slots.
 */
object ProgramEditor {

    private var open = false
    private var cell: LogicCell? = null

    private val text = StringBuilder()
    private var caret = 0
    private var anchor = 0
    private var scroll = 0
    private var railTab = 0
    private var dragging = false

    private var error: String? = null
    private var errorLine = 0
    private var warnings: List<String> = emptyList()

    private class Snapshot(val text: String, val caret: Int, val anchor: Int)

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var clipboard = ""

    private var well = Box(0f, 0f, 1f, 1f)
    private var gutter = 0f
    private var lineHeight = 20f

    private val keywords = setOf("let", "if", "else", "mem", "input", "true", "false", "tick", "width", "bits")
    private val rails = listOf("Reference", "Examples", "State")

    fun isOpen() = open

    fun openFor(target: LogicCell, tab: Int = 0) {
        open = true
        cell = target
        railTab = tab.coerceIn(0, rails.lastIndex)
        val code = target.code ?: Logic.DEFAULT_PROGRAM
        text.setLength(0)
        text.append(code)
        caret = text.length
        anchor = caret
        scroll = 0
        undoStack.clear()
        redoStack.clear()
        validate()
    }

    fun close() {
        cell?.code = text.toString()
        open = false
        cell = null
        dragging = false
    }

    // ------------------------------------------------------------- editing --
    private fun sync() {
        cell?.code = text.toString()
        validate()
    }

    private fun validate() {
        try {
            val program = ProgramExpr.compile(text.toString())
            error = null
            errorLine = 0
            warnings = program.warnings
        } catch (e: ProgramExpr.ProgramError) {
            error = e.detail()
            errorLine = e.line
            warnings = emptyList()
        } catch (e: Exception) {
            error = e.message ?: "Compile failed"
            errorLine = 0
            warnings = emptyList()
        }
    }

    private fun snapshot(): Snapshot = Snapshot(text.toString(), caret, anchor)

    private fun pushUndo() {
        undoStack.addLast(snapshot())
        if (undoStack.size > 120) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun restore(state: Snapshot) {
        text.setLength(0)
        text.append(state.text)
        caret = state.caret.coerceIn(0, text.length)
        anchor = state.anchor.coerceIn(0, text.length)
        sync()
    }

    private fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(snapshot())
        restore(previous)
    }

    private fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(snapshot())
        restore(next)
    }

    private fun selStart() = Math.min(caret, anchor)

    private fun selEnd() = Math.max(caret, anchor)

    private fun hasSelection() = caret != anchor

    private fun deleteSelection() {
        if (!hasSelection()) return
        text.delete(selStart(), selEnd())
        caret = selStart()
        anchor = caret
    }

    /** Replaces the whole buffer with [code], keeping undo history. */
    private fun loadExample(code: String) {
        pushUndo()
        text.setLength(0)
        text.append(code)
        caret = text.length
        anchor = caret
        scroll = 0
        sync()
    }

    private fun insert(value: String) {
        if (value.isEmpty()) return
        pushUndo()
        deleteSelection()
        text.insert(caret, value)
        caret += value.length
        anchor = caret
        sync()
    }

    private fun backspace() {
        if (hasSelection()) {
            pushUndo()
            deleteSelection()
            sync()
            return
        }
        if (caret == 0) return
        pushUndo()
        text.deleteCharAt(caret - 1)
        caret--
        anchor = caret
        sync()
    }

    private fun deleteForward() {
        if (hasSelection()) {
            pushUndo()
            deleteSelection()
            sync()
            return
        }
        if (caret >= text.length) return
        pushUndo()
        text.deleteCharAt(caret)
        anchor = caret
        sync()
    }

    private fun moveTo(target: Int, extend: Boolean) {
        caret = target.coerceIn(0, text.length)
        if (!extend) anchor = caret
    }

    private fun lineOf(index: Int): Int {
        var line = 0
        for (i in 0 until Math.min(index, text.length)) if (text[i] == '\n') line++
        return line
    }

    private fun lineStart(line: Int): Int {
        if (line <= 0) return 0
        var seen = 0
        for (i in text.indices) {
            if (text[i] == '\n') {
                seen++
                if (seen == line) return i + 1
            }
        }
        return text.length
    }

    private fun lineEnd(line: Int): Int {
        var index = lineStart(line)
        while (index < text.length && text[index] != '\n') index++
        return index
    }

    private fun columnOf(index: Int): Int = index - lineStart(lineOf(index))

    private fun moveVertical(direction: Int, extend: Boolean) {
        val line = lineOf(caret)
        val column = columnOf(caret)
        val targetLine = line + direction
        if (targetLine < 0) {
            moveTo(0, extend)
            return
        }
        if (targetLine > lineOf(text.length)) {
            moveTo(text.length, extend)
            return
        }
        val start = lineStart(targetLine)
        val end = lineEnd(targetLine)
        moveTo(Math.min(start + column, end), extend)
    }

    private fun wordBoundary(from: Int, direction: Int): Int {
        var index = from
        if (direction < 0) {
            while (index > 0 && text[index - 1].isWhitespace()) index--
            while (index > 0 && !text[index - 1].isWhitespace()) index--
        } else {
            while (index < text.length && !text[index].isWhitespace()) index++
            while (index < text.length && text[index].isWhitespace()) index++
        }
        return index
    }

    private fun indentOf(line: Int): String {
        val start = lineStart(line)
        val end = lineEnd(line)
        var index = start
        while (index < end && text[index] == ' ') index++
        return " ".repeat(index - start)
    }

    fun textInput(value: String) {
        if (!open) return
        val filtered = value.filter { it == '\n' || it == '\t' || (it.code in 32..126) }
        if (filtered.isEmpty()) return
        insert(filtered.replace("\t", "  "))
    }

    // --------------------------------------------------------------- input --
    fun mousePressed(x: Float, y: Float, button: Int) {
        if (!open || button != 1) return
        // The editor owns the whole screen, so it also owns the widget click that
        // Game would otherwise arm. Without this the rail tabs (Reference /
        // Examples / State) and the State controls never fire.
        Widgets.mousePressed(x.toInt(), y.toInt(), 0)
        if (!well.inside(x, y)) return
        val line = scroll + Math.floor(((y - well.y - Theme.SM) / lineHeight).toDouble()).toInt()
        val clamped = line.coerceIn(0, lineOf(text.length))
        val target = positionFor(clamped, x)
        val shift = Raylib.IsKeyDown(Raylib.KEY_LEFT_SHIFT) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_SHIFT)
        moveTo(target, shift)
        dragging = true
    }

    fun mouseMoved(x: Float, y: Float, leftDown: Boolean) {
        if (!open) return
        if (!leftDown) {
            dragging = false
            return
        }
        if (!dragging) return
        val line = scroll + Math.floor(((y - well.y - Theme.SM) / lineHeight).toDouble()).toInt()
        val clamped = line.coerceIn(0, lineOf(text.length))
        caret = positionFor(clamped, x)
    }

    private fun positionFor(line: Int, x: Float): Int {
        val start = lineStart(line)
        val end = lineEnd(line)
        var index = start
        while (index < end) {
            val w = Fonts.width(text.substring(start, index + 1), TextRole.BODY)
            if (well.x + gutter + w > x) break
            index++
        }
        return index
    }

    fun keyPressed(key: Int): Boolean {
        if (!open) return false
        val ctrl = Raylib.IsKeyDown(Raylib.KEY_LEFT_CONTROL) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_CONTROL)
        val shift = Raylib.IsKeyDown(Raylib.KEY_LEFT_SHIFT) || Raylib.IsKeyDown(Raylib.KEY_RIGHT_SHIFT)

        if (ctrl) {
            when (key) {
                Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER, Raylib.KEY_S -> {
                    close()
                    return true
                }

                Raylib.KEY_Z -> {
                    undo()
                    return true
                }

                Raylib.KEY_Y -> {
                    redo()
                    return true
                }

                Raylib.KEY_A -> {
                    anchor = 0
                    caret = text.length
                    return true
                }

                Raylib.KEY_C -> {
                    if (hasSelection()) clipboard = text.substring(selStart(), selEnd())
                    return true
                }

                Raylib.KEY_X -> {
                    if (hasSelection()) {
                        clipboard = text.substring(selStart(), selEnd())
                        pushUndo()
                        deleteSelection()
                        sync()
                    }
                    return true
                }

                Raylib.KEY_V -> {
                    insert(clipboard)
                    return true
                }

                Raylib.KEY_LEFT -> {
                    moveTo(wordBoundary(caret, -1), shift)
                    return true
                }

                Raylib.KEY_RIGHT -> {
                    moveTo(wordBoundary(caret, 1), shift)
                    return true
                }
            }
        }

        when (key) {
            Raylib.KEY_ESCAPE -> close()
            Raylib.KEY_BACKSPACE -> backspace()
            Raylib.KEY_DELETE -> deleteForward()
            Raylib.KEY_ENTER, Raylib.KEY_KP_ENTER -> {
                val indent = indentOf(lineOf(caret))
                val extra = if (caret > 0 && text[caret - 1] == '{') "  " else ""
                insert("\n$indent$extra")
            }

            Raylib.KEY_TAB -> insert("  ")
            Raylib.KEY_LEFT -> moveTo(if (hasSelection() && !shift) selStart() else caret - 1, shift)
            Raylib.KEY_RIGHT -> moveTo(if (hasSelection() && !shift) selEnd() else caret + 1, shift)
            Raylib.KEY_UP -> moveVertical(-1, shift)
            Raylib.KEY_DOWN -> moveVertical(1, shift)
            Raylib.KEY_HOME -> moveTo(lineStart(lineOf(caret)), shift)
            Raylib.KEY_END -> moveTo(lineEnd(lineOf(caret)), shift)
            Raylib.KEY_PAGE_UP -> moveVertical(-8, shift)
            Raylib.KEY_PAGE_DOWN -> moveVertical(8, shift)
            else -> {
                if (key == Raylib.KEY_F1) return false
                return false
            }
        }
        return true
    }

    // ---------------------------------------------------------------- draw --
    fun draw(sw: Float, sh: Float) {
        val target = cell ?: return
        Draw.rect(0f, 0f, sw, sh, Draw.c(Theme.bg))
        Layout.speckle(0f, 0f, sw, sh, Rgb(1f, 1f, 1f), 0.025f, 34f)

        val pad = Theme.XL
        Menus.screenTitle(
            "Programmable circuit",
            Box(pad, Theme.MD, sw - pad * 2, Theme.px(34f)),
            "Ctrl+Enter save & close   Esc close",
        )

        val top = Theme.MD + Theme.px(34f) + Theme.LG
        val bodyH = sh - top - Theme.LG
        val railW = Math.min(Theme.px(330f), sw * 0.34f)
        val editorW = sw - pad * 2 - railW - Theme.LG

        val code = Box(pad, top, editorW, bodyH)
        well = code
        Draw.round(well.x, well.y, well.w, well.h, Theme.radius, Draw.c(Theme.surfaceLo))
        Draw.roundOutline(
            well.x, well.y, well.w, well.h, Theme.radius,
            Draw.c(if (error != null) Theme.danger else Theme.border, 0.9f),
        )

        lineHeight = Fonts.size(TextRole.BODY) + Theme.XS
        gutter = Theme.px(44f)
        val visible = Math.max(1, Math.floor(((well.h - Theme.SM * 2) / lineHeight).toDouble()).toInt())
        val caretLine = lineOf(caret)
        if (caretLine < scroll) scroll = caretLine
        if (caretLine >= scroll + visible) scroll = caretLine - visible + 1
        val maxScroll = Math.max(0, lineOf(text.length) - visible + 1)
        scroll = scroll.coerceIn(0, maxScroll)

        drawCode(visible)
        drawStatus(sw, pad)

        val rail = Layout.panel(Box(code.right + Theme.LG, top, railW, bodyH), "Program")
        drawRail(rail, target, sw)
    }

    private fun drawCode(visible: Int) {
        Draw.pushScissor(well.x + 1f, well.y + 1f, well.w - 2f, well.h - 2f)
        val selectionStart = selStart()
        val selectionEnd = selEnd()
        var line = scroll
        while (line < scroll + visible) {
            val start = lineStart(line)
            val end = lineEnd(line)
            val y = well.y + Theme.SM + (line - scroll) * lineHeight
            if (start >= text.length && line > lineOf(text.length)) break

            if (line == lineOf(caret)) {
                Draw.rect(well.x + gutter - Theme.XS, y - 1f, well.w - gutter, lineHeight, Draw.c(Theme.surface, 0.55f))
            }
            if (errorLine > 0 && line == errorLine - 1) {
                Draw.rect(well.x + gutter - Theme.XS, y - 1f, well.w - gutter, lineHeight, Draw.c(Theme.danger, 0.16f))
            }

            Draw.text(
                "%02d".format(line + 1), well.x + Theme.SM, y,
                TextRole.CAPTION, Draw.c(if (errorLine == line + 1) Theme.danger else Theme.textDim),
            )

            if (selectionStart != selectionEnd && selectionStart <= end && selectionEnd >= start) {
                val from = Math.max(selectionStart, start)
                val to = Math.min(selectionEnd, end)
                val x1 = well.x + gutter + Fonts.width(text.substring(start, from), TextRole.BODY)
                val w = Fonts.width(text.substring(from, to), TextRole.BODY)
                if (w > 0f) Draw.rect(x1, y - 1f, w, lineHeight, Draw.c(Theme.accent, 0.22f))
            }

            drawCodeLine(text.substring(start, end), well.x + gutter, y)
            line++
        }

        if ((System.currentTimeMillis() / 530) % 2 == 0L) {
            val start = lineStart(lineOf(caret))
            val cx = well.x + gutter + Fonts.width(text.substring(start, caret), TextRole.BODY)
            val cy = well.y + Theme.SM + (lineOf(caret) - scroll) * lineHeight
            Draw.rect(cx, cy - 1f, 2f, Fonts.size(TextRole.BODY).toFloat(), Draw.c(Theme.accent))
        }
        Draw.popScissor()
    }

    /** Syntax colouring: keywords, numbers, sides, `mem.x`, `input.x`, comments. */
    private fun drawCodeLine(line: String, x: Float, y: Float) {
        val commentAt = when {
            line.indexOf("--") >= 0 -> line.indexOf("--")
            line.indexOf("//") >= 0 -> line.indexOf("//")
            else -> -1
        }
        val code = if (commentAt >= 0) line.substring(0, commentAt) else line
        var cursor = x
        var index = 0
        while (index < code.length) {
            val ch = code[index]
            if (ch.isWhitespace()) {
                val start = index
                while (index < code.length && code[index].isWhitespace()) index++
                cursor += Fonts.width(code.substring(start, index), TextRole.BODY)
                continue
            }
            val start = index
            if (ch.isLetterOrDigit() || ch == '_' || ch == '.') {
                while (index < code.length && (code[index].isLetterOrDigit() || code[index] == '_' || code[index] == '.')) index++
                val word = code.substring(start, index)
                val lower = word.lowercase()
                val color = when {
                    lower.startsWith("mem.") -> Theme.gold
                    lower.startsWith("input.") -> Theme.info
                    word == "E" || word == "S" || word == "W" || word == "N" -> Theme.accent
                    lower in keywords -> Theme.accent
                    word.firstOrNull()?.isDigit() == true -> Theme.info
                    else -> Theme.text
                }
                Draw.text(word, cursor, y, TextRole.BODY, Draw.c(color))
                cursor += Fonts.width(word, TextRole.BODY)
            } else {
                while (index < code.length &&
                    !code[index].isWhitespace() &&
                    !code[index].isLetterOrDigit() &&
                    code[index] != '_' && code[index] != '.'
                ) {
                    index++
                }
                val ops = code.substring(start, index)
                Draw.text(ops, cursor, y, TextRole.BODY, Draw.c(Theme.textMuted))
                cursor += Fonts.width(ops, TextRole.BODY)
            }
        }
        if (commentAt >= 0) {
            Draw.text(line.substring(commentAt), cursor, y, TextRole.BODY, Draw.c(Theme.textDim))
        }
    }

    private fun drawStatus(sw: Float, pad: Float) {
        val y = well.bottom - Fonts.size(TextRole.CAPTION) - Theme.SM
        Draw.rect(well.x + 1f, y - Theme.SM, well.w - 2f, 1f, Draw.c(Theme.border, 0.7f))
        val line = lineOf(caret) + 1
        val column = columnOf(caret) + 1
        Draw.text(
            "line $line, column $column   ${text.length} chars",
            well.x + Theme.MD, y, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        val status = when {
            error != null -> error!!
            warnings.isNotEmpty() -> warnings.first()
            else -> "compiles"
        }
        val color = when {
            error != null -> Theme.danger
            warnings.isNotEmpty() -> Theme.gold
            else -> Theme.accent
        }
        Draw.textRight(
            Fonts.ellipsize(status, well.w * 0.62f, TextRole.CAPTION),
            well.x, y, well.w - Theme.MD, TextRole.CAPTION, Draw.c(color),
        )
    }

    private fun drawRail(rail: Box, target: LogicCell, sw: Float) {
        val chosen = Widgets.tabs(rail.x, rail.y, rail.w, Theme.px(30f), rails, railTab)
        if (chosen != null) railTab = chosen
        val content = Box(rail.x, rail.y + Theme.px(38f), rail.w, rail.h - Theme.px(38f))

        when (railTab) {
            0 -> drawReference(content)
            1 -> drawExamples(content)
            else -> drawState(content, target)
        }
    }

    private fun drawReference(box: Box) {
        val footer = Theme.px(46f)
        var y = box.y
        for ((title, body) in ProgramExpr.grammar) {
            val needed = if (title.isEmpty()) Fonts.size(TextRole.CAPTION) + Theme.SM else
                Fonts.size(TextRole.CAPTION) * 2 + Theme.XS + Theme.SM
            if (y + needed > box.bottom - footer) break
            if (title.isNotEmpty()) {
                Draw.text(title, box.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
                y += Fonts.size(TextRole.CAPTION) + Theme.XS
            }
            Draw.text(
                Fonts.ellipsize(body, box.w, TextRole.CAPTION), box.x, y,
                TextRole.CAPTION, Draw.c(Theme.textMuted),
            )
            y += Fonts.size(TextRole.CAPTION) + Theme.SM
        }
        Draw.rect(box.x, box.bottom - footer + Theme.SM, box.w, 1f, Draw.c(Theme.border, 0.7f))
        Draw.text(
            "10 Hz - memory and code save",
            box.x, box.bottom - Theme.px(30f), TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.text(
            "with the world.",
            box.x, box.bottom - Theme.px(14f), TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    private fun drawExamples(box: Box) {
        val rowH = Theme.px(34f)
        var y = box.y
        for (example in ProgramExpr.examples) {
            if (y + rowH > box.bottom) break
            if (Widgets.button(box.x, y, box.w, rowH, example.title, Widgets.Kind.SECONDARY)) {
                loadExample(example.code)
            }
            y += rowH + Theme.XS
        }
        Draw.text(
            "Loading replaces the buffer.",
            box.x, box.bottom - Theme.px(34f), TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        Draw.text(
            "Ctrl+Z brings it back.",
            box.x, box.bottom - Theme.px(34f) + Fonts.size(TextRole.CAPTION) + Theme.XS,
            TextRole.CAPTION, Draw.c(Theme.textDim),
        )
    }

    private fun drawState(box: Box, target: LogicCell) {
        var y = box.y
        Draw.text("OUTPUT WIDTH", box.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        val widths = Programmable.WIDTHS.map { it.toString() }
        val index = Programmable.WIDTHS.indexOf(target.bitWidth).coerceAtLeast(0)
        val chosen = Widgets.segmented(Box(box.x, y, box.w, Theme.px(28f)), widths, index)
        if (chosen != index) {
            target.bitWidth = Programmable.WIDTHS[chosen]
            target.outputs = LongArray(4)
        }
        y += Theme.px(28f) + Theme.LG

        Draw.text("INPUTS", box.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        for (side in Side.values()) {
            val value = target.lastInputs[side.ordinal]
            Draw.text(side.name, box.x, y, TextRole.LABEL, Draw.c(Theme.textMuted))
            Draw.textRight("$value", box.x, y, box.w, TextRole.LABEL, Draw.c(if (value > 0) Theme.accent else Theme.textDim))
            y += Fonts.size(TextRole.LABEL) + Theme.XS
        }
        y += Theme.SM

        Draw.text("OUTPUTS", box.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        Draw.text(
            Side.values().joinToString("  ") { "${it.name}=${target.output(it)}" },
            box.x, y, TextRole.CAPTION, Draw.c(Theme.textMuted),
        )
        y += Fonts.size(TextRole.CAPTION) + Theme.LG

        Draw.text("MEMORY", box.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
        Draw.textRight(
            "${target.memory.size}/${ProgramExpr.MAX_MEM}",
            box.x, y, box.w, TextRole.CAPTION, Draw.c(Theme.textDim),
        )
        y += Fonts.size(TextRole.CAPTION) + Theme.XS
        if (target.memory.isEmpty()) {
            Draw.text("no slots used yet", box.x, y, TextRole.CAPTION, Draw.c(Theme.textDim))
            y += Fonts.size(TextRole.CAPTION) + Theme.XS
        } else {
            for ((name, value) in target.memory) {
                if (y + Fonts.size(TextRole.CAPTION) > box.bottom - Theme.px(44f)) break
                Draw.text(name, box.x, y, TextRole.CAPTION, Draw.c(Theme.textMuted))
                Draw.textRight("$value", box.x, y, box.w, TextRole.CAPTION, Draw.c(Theme.gold))
                y += Fonts.size(TextRole.CAPTION) + Theme.XS
            }
        }

        if (Widgets.button(box.x, box.bottom - Theme.px(34f), box.w, Theme.px(30f), "Reset memory", Widgets.Kind.GHOST)) {
            Programmable.resetMemory(target)
            sync()
        }
    }
}
