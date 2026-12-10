package terrablock.core.systems

/**
 * The little language behind programmable circuits.
 *
 * The portable port replaced the original Lua sandbox with an expression
 * evaluator; this is the full version: statements, conditionals, block-scoped
 * output assignments and persistent memory, still sandboxed and still one file.
 *
 * ```text
 * -- SR latch
 * if input.W != 0 { mem.q = 1 }
 * if input.N != 0 { mem.q = 0 }
 * E = mem.q * 255
 * ```
 *
 * Programs are compiled once per edit into a tiny AST ([compile]) and only
 * evaluated per tick, with an operation budget so a pathological program
 * cannot stall a tick. Outputs are clamped to the circuit's configured width.
 */
object ProgramExpr {

    const val MAX_SOURCE = 4096
    const val MAX_DEPTH = 48
    const val MAX_MEM = 16
    const val MAX_STEPS = 512
    const val MAX_OPS = 20_000

    class ProgramError(message: String, val line: Int = 0) : Exception(message) {
        /** `line 3: message`, or just the message when no line is known. */
        fun detail(): String = if (line > 0) "line $line: ${message ?: "syntax error"}" else message ?: "syntax error"
    }

    // ------------------------------------------------------------------ AST --
    sealed class Expr
    class Num(val value: Long) : Expr()
    class Var(val name: String) : Expr()
    class Input(val side: Side) : Expr()
    class MemRef(val name: String) : Expr()
    class Unary(val op: String, val operand: Expr) : Expr()
    class Binary(val op: String, val left: Expr, val right: Expr) : Expr()
    class Call(val name: String, val args: List<Expr>) : Expr()
    class Cond(val test: Expr, val yes: Expr, val no: Expr) : Expr()

    sealed class Stmt
    class Let(val name: String, val value: Expr) : Stmt()
    class Assign(val target: Target, val value: Expr) : Stmt()
    class If(val test: Expr, val then: List<Stmt>, val otherwise: List<Stmt>) : Stmt()

    sealed class Target
    class SideTarget(val side: Side) : Target()
    class MemTarget(val name: String) : Target()

    /** A compiled program: immutable, cached on the cell until the code changes. */
    class Program(
        val body: List<Stmt>,
        val memoryNames: Set<String>,
        val outputs: Set<Side>,
        val warnings: List<String>,
        val source: String,
    ) {
        val statements: Int get() = count(body)

        private fun count(list: List<Stmt>): Int = list.sumOf { stmt ->
            when (stmt) {
                is If -> 1 + count(stmt.then) + count(stmt.otherwise)
                else -> 1
            }
        }
    }

    // ----------------------------------------------------------- tokenizer --
    private enum class Kind { NUMBER, IDENT, OP, NEWLINE, EOF }

    private class Token(val kind: Kind, val text: String, val line: Int)

    private fun tokenize(source: String): List<Token> {
        val tokens = ArrayList<Token>()
        var index = 0
        var line = 1
        var parens = 0
        while (index < source.length) {
            val ch = source[index]
            when {
                ch == '\n' -> {
                    if (parens == 0) tokens += Token(Kind.NEWLINE, "\n", line)
                    line++
                    index++
                }

                ch.isWhitespace() -> index++

                ch == '-' && index + 1 < source.length && source[index + 1] == '-' -> {
                    while (index < source.length && source[index] != '\n') index++
                }

                ch == '/' && index + 1 < source.length && source[index + 1] == '/' -> {
                    while (index < source.length && source[index] != '\n') index++
                }

                ch == '#' -> while (index < source.length && source[index] != '\n') index++

                ch.isDigit() -> {
                    val start = index
                    if (ch == '0' && index + 1 < source.length && (source[index + 1] == 'x' || source[index + 1] == 'X')) {
                        index += 2
                        while (index < source.length && (source[index].isLetterOrDigit())) index++
                    } else {
                        while (index < source.length && (source[index].isDigit() || source[index] == '.')) index++
                    }
                    tokens += Token(Kind.NUMBER, source.substring(start, index), line)
                }

                ch.isLetter() || ch == '_' -> {
                    val start = index
                    while (index < source.length &&
                        (source[index].isLetterOrDigit() || source[index] == '_' || source[index] == '.')
                    ) {
                        index++
                    }
                    tokens += Token(Kind.IDENT, source.substring(start, index), line)
                }

                else -> {
                    val two = if (index + 1 < source.length) source.substring(index, index + 2) else ""
                    if (two in setOf("==", "!=", "<=", ">=", "&&", "||", "<<", ">>")) {
                        tokens += Token(Kind.OP, two, line)
                        index += 2
                    } else if (ch in "+-*/%&|^~!<>=?:(){};,".toSet()) {
                        if (ch == '(' || ch == '[') parens++
                        if (ch == ')' || ch == ']') parens = Math.max(0, parens - 1)
                        tokens += Token(Kind.OP, ch.toString(), line)
                        index++
                    } else {
                        throw ProgramError("Unexpected character '$ch'", line)
                    }
                }
            }
        }
        tokens += Token(Kind.EOF, "", line)
        return tokens
    }

    // -------------------------------------------------------------- parser --
    private class Parser(private val tokens: List<Token>, private val source: String) {

        private var pos = 0
        private val outputs = LinkedHashMap<Side, Int>()
        private val memoryNames = LinkedHashSet<String>()
        private val letNames = LinkedHashSet<String>()

        private fun peek(): Token = tokens[pos]

        private fun advance(): Token = tokens[pos++]

        private fun matchOp(text: String): Boolean {
            val token = peek()
            if (token.kind == Kind.OP && token.text == text) {
                pos++
                return true
            }
            return false
        }

        private fun expectOp(text: String) {
            if (!matchOp(text)) {
                val token = peek()
                val found = if (token.kind == Kind.EOF) "end of program" else "'${token.text}'"
                throw ProgramError("Expected '$text' but found $found", token.line)
            }
        }

        private fun skipNewlines() {
            while (peek().kind == Kind.NEWLINE) pos++
        }

        private fun skipSeparators() {
            while (true) {
                val token = peek()
                if (token.kind == Kind.NEWLINE || (token.kind == Kind.OP && token.text == ";")) pos++ else break
            }
        }

        private fun ident(what: String): Token {
            val token = peek()
            if (token.kind != Kind.IDENT) {
                val found = if (token.kind == Kind.EOF) "end of program" else "'${token.text}'"
                throw ProgramError("Expected $what but found $found", token.line)
            }
            pos++
            return token
        }

        fun parse(): Program {
            val body = ArrayList<Stmt>()
            while (true) {
                skipSeparators()
                if (peek().kind == Kind.EOF) break
                body += statement()
            }
            if (outputs.isEmpty()) {
                throw ProgramError("No output assigned: write E = ..., S = ..., W = ... or N = ...", 1)
            }
            val warnings = ArrayList<String>()
            for ((side, count) in outputs) {
                if (count > 1) warnings += "${side.name} is assigned $count times; the last write wins"
            }
            return Program(body, memoryNames.toSet(), outputs.keys.toSet(), warnings, source)
        }

        private fun statement(): Stmt {
            val token = peek()
            if (token.kind == Kind.IDENT) {
                when (token.text.lowercase()) {
                    "let" -> {
                        advance()
                        return letStatement(token.line)
                    }

                    "if" -> {
                        advance()
                        return ifStatement(token.line)
                    }
                }
            }
            return assignStatement()
        }

        private fun letStatement(line: Int): Stmt {
            val name = ident("a variable name").text
            if (name.contains('.')) throw ProgramError("Variable names cannot contain '.'", line)
            if (Side.named(name) != null) {
                throw ProgramError("'$name' is an output; let needs a fresh name such as now", line)
            }
            letNames += name
            expectOp("=")
            val value = expression()
            endStatement()
            return Let(name, value)
        }

        private fun assignStatement(): Stmt {
            val target = ident("an output (E, S, W, N) or mem.<name>")
            val lower = target.text.lowercase()
            if (lower.startsWith("mem.")) {
                val key = target.text.substring(4)
                if (key.isEmpty()) throw ProgramError("mem. needs a name, such as mem.count", target.line)
                if (key.length > 24) throw ProgramError("Memory names are limited to 24 characters", target.line)
                if (memoryNames.size >= MAX_MEM && key !in memoryNames) {
                    throw ProgramError("Memory is full ($MAX_MEM slots)", target.line)
                }
                expectOp("=")
                val value = expression()
                memoryNames += key
                endStatement()
                return Assign(MemTarget(key), value)
            }
            // `OUT` was the only output name in the first version of the language.
            val side = Side.named(target.text)
                ?: (if (target.text.equals("out", ignoreCase = true)) Side.E else null)
                ?: throw ProgramError(
                    "'${target.text}' is not an output. Assign to E, S, W, N or mem.<name>",
                    target.line,
                )
            expectOp("=")
            val value = expression()
            outputs[side] = (outputs[side] ?: 0) + 1
            endStatement()
            return Assign(SideTarget(side), value)
        }

        private fun ifStatement(line: Int): Stmt {
            val test = expression()
            skipNewlines()
            expectOp("{")
            val then = block()
            skipNewlines()
            var otherwise: List<Stmt> = emptyList()
            val token = peek()
            if (token.kind == Kind.IDENT && token.text.equals("else", ignoreCase = true)) {
                advance()
                skipNewlines()
                val next = peek()
                otherwise = if (next.kind == Kind.IDENT && next.text.equals("if", ignoreCase = true)) {
                    advance()
                    listOf(ifStatement(next.line))
                } else {
                    expectOp("{")
                    block()
                }
            }
            return If(test, then, otherwise)
        }

        private fun block(): List<Stmt> {
            val body = ArrayList<Stmt>()
            while (true) {
                skipSeparators()
                val token = peek()
                if (token.kind == Kind.EOF) throw ProgramError("Missing '}'", token.line)
                if (token.kind == Kind.OP && token.text == "}") {
                    advance()
                    return body
                }
                body += statement()
            }
        }

        private fun endStatement() {
            while (matchOp(";")) Unit
            val token = peek()
            when {
                token.kind == Kind.NEWLINE -> skipSeparators()
                token.kind == Kind.EOF -> Unit
                token.kind == Kind.OP && token.text == "}" -> Unit
                else -> throw ProgramError("Unexpected '${token.text}' after the statement", token.line)
            }
        }

        // ------------------------------------------------------ expressions --
        private fun expression(): Expr = ternary()

        private fun ternary(): Expr {
            val test = or()
            if (matchOp("?")) {
                val yes = expression()
                expectOp(":")
                val no = expression()
                return Cond(test, yes, no)
            }
            return test
        }

        private fun or(): Expr {
            var left = and()
            while (matchOp("||")) left = Binary("||", left, and())
            return left
        }

        private fun and(): Expr {
            var left = equality()
            while (matchOp("&&")) left = Binary("&&", left, equality())
            return left
        }

        private fun equality(): Expr {
            var left = comparison()
            while (true) {
                left = when {
                    matchOp("==") -> Binary("==", left, comparison())
                    matchOp("!=") -> Binary("!=", left, comparison())
                    else -> return left
                }
            }
        }

        private fun comparison(): Expr {
            var left = bitOr()
            while (true) {
                left = when {
                    matchOp("<=") -> Binary("<=", left, bitOr())
                    matchOp(">=") -> Binary(">=", left, bitOr())
                    matchOp("<") -> Binary("<", left, bitOr())
                    matchOp(">") -> Binary(">", left, bitOr())
                    else -> return left
                }
            }
        }

        private fun bitOr(): Expr {
            var left = bitXor()
            while (matchOp("|")) left = Binary("|", left, bitXor())
            return left
        }

        private fun bitXor(): Expr {
            var left = bitAnd()
            while (matchOp("^")) left = Binary("^", left, bitAnd())
            return left
        }

        private fun bitAnd(): Expr {
            var left = shift()
            while (matchOp("&")) left = Binary("&", left, shift())
            return left
        }

        private fun shift(): Expr {
            var left = additive()
            while (true) {
                left = when {
                    matchOp("<<") -> Binary("<<", left, additive())
                    matchOp(">>") -> Binary(">>", left, additive())
                    else -> return left
                }
            }
        }

        private fun additive(): Expr {
            var left = multiplicative()
            while (true) {
                left = when {
                    matchOp("+") -> Binary("+", left, multiplicative())
                    matchOp("-") -> Binary("-", left, multiplicative())
                    else -> return left
                }
            }
        }

        private fun multiplicative(): Expr {
            var left = unary()
            while (true) {
                left = when {
                    matchOp("*") -> Binary("*", left, unary())
                    matchOp("/") -> Binary("/", left, unary())
                    matchOp("%") -> Binary("%", left, unary())
                    else -> return left
                }
            }
        }

        private fun unary(): Expr {
            return when {
                matchOp("-") -> Unary("-", unary())
                matchOp("+") -> unary()
                matchOp("~") -> Unary("~", unary())
                matchOp("!") -> Unary("!", unary())
                else -> primary()
            }
        }

        private fun primary(): Expr {
            val token = peek()
            if (matchOp("(")) {
                val inner = expression()
                expectOp(")")
                return inner
            }
            if (token.kind == Kind.NUMBER) {
                advance()
                return Num(parseNumber(token))
            }
            if (token.kind != Kind.IDENT) {
                val found = if (token.kind == Kind.EOF) "end of program" else "'${token.text}'"
                throw ProgramError("Expected a value but found $found", token.line)
            }
            advance()
            val name = token.text
            val lower = name.lowercase()
            if (lower == "true") return Num(1)
            if (lower == "false") return Num(0)
            if (lower.startsWith("input.")) {
                val side = Side.named(name.substring(6))
                    ?: throw ProgramError("Unknown input side '${name.substring(6)}' (N, E, S, W)", token.line)
                return Input(side)
            }
            if (lower.startsWith("mem.")) {
                val key = name.substring(4)
                if (key.isEmpty()) throw ProgramError("mem. needs a name", token.line)
                memoryNames += key
                return MemRef(key)
            }
            if (lower in FUNCTIONS) {
                if (!matchOp("(")) throw ProgramError("'$name' needs arguments, e.g. $name(x)", token.line)
                val args = ArrayList<Expr>()
                skipNewlines()
                if (!matchOp(")")) {
                    while (true) {
                        args += expression()
                        skipNewlines()
                        if (matchOp(",")) continue
                        expectOp(")")
                        break
                    }
                }
                checkArity(name, args.size, token.line)
                return Call(name.lowercase(), args)
            }
            if (lower == "input") throw ProgramError("Write input.N, input.E, input.S or input.W", token.line)
            if (lower == "tick" || lower == "width" || lower == "bits") return Var(lower)
            if (name !in letNames) {
                throw ProgramError("Unknown variable '$name'; declare it with let first", token.line)
            }
            return Var(name)
        }

        private fun parseNumber(token: Token): Long {
            val text = token.text
            return try {
                if (text.startsWith("0x", ignoreCase = true)) text.substring(2).toLong(16)
                else text.toDouble().toLong()
            } catch (e: NumberFormatException) {
                throw ProgramError("Bad number '$text'", token.line)
            }
        }

        private fun checkArity(name: String, count: Int, line: Int) {
            val range = ARITY[name.lowercase()] ?: return
            if (count !in range) {
                val expected = if (range.first == range.last) "${range.first}" else "${range.first}..${range.last}"
                throw ProgramError("$name takes $expected argument(s), not $count", line)
            }
        }
    }

    // ------------------------------------------------------------ constants --
    /** name -> allowed argument count range (inclusive). */
    private val ARITY: Map<String, IntRange> = mapOf(
        "band" to 2..2, "bor" to 2..2, "bxor" to 2..2,
        "nand" to 2..2, "nor" to 2..2, "xnor" to 2..2,
        "bnot" to 1..2, "mask" to 1..1,
        "shl" to 2..2, "shr" to 2..2, "ushr" to 2..2,
        "min" to 2..2, "max" to 2..2, "abs" to 1..1,
        "floor" to 1..1, "ceil" to 1..1,
        "clamp" to 3..3, "sign" to 1..1,
    )

    private val FUNCTIONS: Set<String> = ARITY.keys

    /** Operators, functions and syntax for the editor's help tab. */
    val grammar: List<Pair<String, String>> = listOf(
        "OUTPUTS" to "E = …  S = …  W = …  N = …",
        "INPUTS" to "input.N  input.E  input.S  input.W",
        "MEMORY" to "mem.<name>  16 slots, saved",
        "STATEMENTS" to "let x = …   if … { } else { }",
        "MATHS" to "+ - * / %   & | ^ ~   << >>",
        "COMPARE" to "== != < <= > >=   && || !   ? :",
        "FUNCS" to "band bor bxor bnot nand nor xnor",
        "" to "mask shl shr min max abs clamp sign",
        "BUILTINS" to "true  false  tick  width",
        "COMMENTS" to "-- or // to end of line",
    )

    class Example(val title: String, val blurb: String, val code: String)

    /** Ready-made programs: the language is learned by reading working code. */
    val examples: List<Example> = listOf(
        Example(
            "Bridge",
            "Pass both inputs through to the opposite side.",
            "-- Bridge\nE = input.W\nS = input.N",
        ),
        Example(
            "Inverter",
            "Bitwise not of the west input, 8 bits wide.",
            "-- Inverter (8 bit)\nE = bnot(input.W, 8)\nS = input.N",
        ),
        Example(
            "Latch",
            "Set with W, reset with N, remembers between ticks.",
            "-- SR latch\nif input.W != 0 { mem.q = 1 }\nif input.N != 0 { mem.q = 0 }\nE = mem.q * 255",
        ),
        Example(
            "Blink",
            "A 1 Hz square wave from the tick counter.",
            "-- 1 Hz blink at 10 logic ticks a second\nE = tick % 20 < 10 ? 255 : 0",
        ),
        Example(
            "Counter",
            "Counts rising edges on W and shows the low byte on E.",
            "-- Rising edge counter\nlet now = input.W > 0\nif now != mem.last {\n  mem.last = now\n  if now { mem.n = mem.n + 1 }\n}\nE = mem.n & 0xFF",
        ),
        Example(
            "Threshold",
            "Compares the west value and drives a lamp above 128.",
            "-- Threshold\nE = input.W > 128 ? 255 : 0\nS = input.N > 128 ? 255 : 0",
        ),
        Example(
            "PWM",
            "Duty cycle follows the analogue input on W.",
            "-- Soft PWM: on while the tick phase is under the input\nE = tick % 40 < (input.W & 0x1F) * 40 / 32 ? 255 : 0",
        ),
    )

    // ---------------------------------------------------------- compilation --
    /** Compiles source into a reusable program. Throws [ProgramError]. */
    fun compile(source: String?): Program {
        if (source == null || source.isBlank()) throw ProgramError("Program is empty", 0)
        if (source.length > MAX_SOURCE) throw ProgramError("Program must be under $MAX_SOURCE characters", 0)
        val text = legacy(source.replace("\r\n", "\n").replace('\r', '\n'))
        val tokens = tokenize(text)
        return Parser(tokens, text).parse()
    }

    /**
     * Turns the first version's `return { E = ..., S = ... }` wrapper into a
     * plain statement list, so programs saved before statements existed still
     * compile.
     */
    private fun legacy(source: String): String {
        val trimmed = source.trimStart()
        if (!trimmed.startsWith("return", ignoreCase = true)) return source
        val body = trimmed.substring(6).trim()
        if (!body.startsWith("{")) return source
        val inner = body.removePrefix("{").substringBeforeLast("}")
        val out = StringBuilder()
        var depth = 0
        for (ch in inner) {
            when (ch) {
                '(', '[', '{' -> { depth++; out.append(ch) }
                ')', ']', '}' -> { depth--; out.append(ch) }
                ',' -> if (depth == 0) out.append('\n') else out.append(ch)
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    /** Compiles and returns the error detail, or null when the source is valid. */
    fun check(source: String?): String? = try {
        compile(source)
        null
    } catch (e: ProgramError) {
        e.detail()
    }

    // ---------------------------------------------------------- evaluation --
    private class Runner(
        private val input: Map<Side, Long>,
        private val memory: MutableMap<String, Long>,
        private val width: Int,
        private val tick: Long,
    ) {
        private val vars = HashMap<String, Long>()
        private val outputs = LinkedHashMap<Side, Long>()
        private var ops = 0
        private var steps = 0
        var usedOps = 0
            private set

        fun run(program: Program): Map<Side, Long> {
            execute(program.body, 0)
            usedOps = ops
            return outputs
        }

        private fun execute(body: List<Stmt>, depth: Int) {
            if (depth > MAX_DEPTH) throw ProgramError("Blocks nested too deeply", 0)
            for (stmt in body) {
                steps++
                if (steps > MAX_STEPS) throw ProgramError("Program ran too many statements", 0)
                when (stmt) {
                    is Let -> vars[stmt.name] = value(stmt.value)
                    is Assign -> when (val target = stmt.target) {
                        is SideTarget -> outputs[target.side] = value(stmt.value) and Logic.mask(width)
                        is MemTarget -> {
                            if (memory.size >= MAX_MEM && !memory.containsKey(target.name)) {
                                throw ProgramError("Memory is full ($MAX_MEM slots)", 0)
                            }
                            memory[target.name] = value(stmt.value) and 0xFFFF_FFFFL
                        }
                    }

                    is If -> {
                        if (value(stmt.test) != 0L) execute(stmt.then, depth + 1)
                        else execute(stmt.otherwise, depth + 1)
                    }
                }
            }
        }

        private fun value(expr: Expr): Long {
            ops++
            if (ops > MAX_OPS) throw ProgramError("Program used too many operations", 0)
            return when (expr) {
                is Num -> expr.value
                is Var -> when (expr.name.lowercase()) {
                    "tick" -> tick and 0xFFFFL
                    "width", "bits" -> width.toLong()
                    else -> vars[expr.name] ?: 0L
                }

                is Input -> input[expr.side] ?: 0L
                is MemRef -> memory[expr.name] ?: 0L
                is Unary -> when (expr.op) {
                    "-" -> -value(expr.operand)
                    "~" -> value(expr.operand).inv()
                    "!" -> if (value(expr.operand) == 0L) 1L else 0L
                    else -> value(expr.operand)
                }

                is Binary -> binary(expr.op, value(expr.left), value(expr.right))
                is Cond -> if (value(expr.test) != 0L) value(expr.yes) else value(expr.no)
                is Call -> call(expr.name, expr.args.map { value(it) })
            }
        }

        private fun binary(op: String, a: Long, b: Long): Long = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (b == 0L) 0L else a / b
            "%" -> if (b == 0L) 0L else Math.floorMod(a, b)
            "&" -> a and b
            "|" -> a or b
            "^" -> a xor b
            "<<" -> if (b < 0 || b > 62) 0L else a shl b.toInt()
            ">>" -> if (b < 0 || b > 62) 0L else a shr b.toInt()
            "==" -> if (a == b) 1L else 0L
            "!=" -> if (a != b) 1L else 0L
            "<" -> if (a < b) 1L else 0L
            "<=" -> if (a <= b) 1L else 0L
            ">" -> if (a > b) 1L else 0L
            ">=" -> if (a >= b) 1L else 0L
            "&&" -> if (a != 0L && b != 0L) 1L else 0L
            "||" -> if (a != 0L || b != 0L) 1L else 0L
            else -> 0L
        }

        private fun call(name: String, args: List<Long>): Long {
            fun arg(index: Int, fallback: Long = 0L): Long = args.getOrElse(index) { fallback }
            return when (name) {
                "band" -> arg(0) and arg(1)
                "bor" -> arg(0) or arg(1)
                "bxor" -> arg(0) xor arg(1)
                "nand" -> (arg(0) and arg(1)).inv()
                "nor" -> (arg(0) or arg(1)).inv()
                "xnor" -> (arg(0) xor arg(1)).inv()
                "bnot" -> Logic.bnot(arg(0), args.getOrElse(1) { width.toLong() }.toInt())
                "mask" -> Logic.mask(arg(0).toInt())
                "shl" -> arg(0) shl arg(1).toInt()
                "shr" -> arg(0) shr arg(1).toInt()
                "ushr" -> arg(0) ushr arg(1).toInt()
                "min" -> Math.min(arg(0), arg(1))
                "max" -> Math.max(arg(0), arg(1))
                "abs" -> Math.abs(arg(0))
                "floor" -> arg(0)
                "ceil" -> arg(0)
                "clamp" -> Math.max(arg(1), Math.min(arg(2), arg(0)))
                "sign" -> when {
                    arg(0) > 0 -> 1L
                    arg(0) < 0 -> -1L
                    else -> 0L
                }

                else -> 0L
            }
        }
    }

    /**
     * Runs a compiled program. Outputs are already clamped to [width]; the
     * caller stores memory back on the cell.
     */
    fun run(
        program: Program,
        input: Map<Side, Long>,
        memory: MutableMap<String, Long>,
        width: Int,
        tick: Long,
    ): Map<Side, Long> = Runner(input, memory, width, tick).run(program)
}
