package terrablock.core.util

/**
 * Minimal JSON support (no external dependency).
 *
 * Values map to: `Map<String, Any?>`, `List<Any?>`, `String`, `Double`, `Long`,
 * `Boolean` and `null`. Written output is deterministic enough for save files
 * and readable enough for hand-edited content packs.
 */
object Json {

    fun parse(text: String): Any? = Parser(text).run {
        val value = readValue()
        skipWhitespace()
        if (!atEnd()) error("Trailing data at offset $pos")
        value
    }

    fun parseObject(text: String): MutableMap<String, Any?> {
        val v = parse(text)
        @Suppress("UNCHECKED_CAST")
        return v as? MutableMap<String, Any?> ?: error("Expected a JSON object")
    }

    fun write(value: Any?, pretty: Boolean = false): String =
        StringBuilder().also { Writer(it, pretty).writeValue(value, 0) }.toString()

    // ---------------------------------------------------------------- parser --

    private class Parser(private val src: String) {
        var pos = 0

        fun atEnd() = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun readValue(): Any? {
            skipWhitespace()
            if (atEnd()) error("Unexpected end of input")
            return when (val c = src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> {
                    if (c == '-' || c.isDigit()) readNumber()
                    else error("Unexpected character '$c' at offset $pos")
                }
            }
        }

        private fun readLiteral(word: String, value: Any?): Any? {
            if (!src.startsWith(word, pos)) error("Expected $word at offset $pos")
            pos += word.length
            return value
        }

        private fun readObject(): MutableMap<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            pos++ // {
            skipWhitespace()
            if (!atEnd() && src[pos] == '}') { pos++; return out }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                out[key] = readValue()
                skipWhitespace()
                when {
                    atEnd() -> error("Unterminated object")
                    src[pos] == ',' -> pos++
                    src[pos] == '}' -> { pos++; return out }
                    else -> error("Expected ',' or '}' at offset $pos")
                }
            }
        }

        private fun readArray(): MutableList<Any?> {
            val out = ArrayList<Any?>()
            pos++ // [
            skipWhitespace()
            if (!atEnd() && src[pos] == ']') { pos++; return out }
            while (true) {
                out.add(readValue())
                skipWhitespace()
                when {
                    atEnd() -> error("Unterminated array")
                    src[pos] == ',' -> pos++
                    src[pos] == ']' -> { pos++; return out }
                    else -> error("Expected ',' or ']' at offset $pos")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) error("Unterminated string")
                when (val c = src[pos++]) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (atEnd()) error("Unterminated escape")
                        when (val e = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = src.substring(pos, minOf(pos + 4, src.length))
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> error("Bad escape '\\$e'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun readNumber(): Any {
            val start = pos
            if (!atEnd() && src[pos] == '-') pos++
            while (!atEnd() && (src[pos].isDigit() || src[pos] == '.' ||
                        src[pos] == 'e' || src[pos] == 'E' || src[pos] == '+' || src[pos] == '-')) {
                pos++
            }
            val raw = src.substring(start, pos)
            return if (raw.contains('.') || raw.contains('e') || raw.contains('E')) {
                raw.toDoubleOrNull() ?: error("Bad number '$raw'")
            } else {
                raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: error("Bad number '$raw'")
            }
        }

        private fun expect(c: Char) {
            if (atEnd() || src[pos] != c) error("Expected '$c' at offset $pos")
            pos++
        }
    }

    // ---------------------------------------------------------------- writer --

    private class Writer(private val out: StringBuilder, private val pretty: Boolean) {

        fun writeValue(value: Any?, depth: Int) {
            when (value) {
                null -> out.append("null")
                is String -> writeString(value)
                is Boolean -> out.append(value)
                is Double -> writeNumber(value)
                is Float -> writeNumber(value.toDouble())
                is Number -> out.append(value.toString())
                is Map<*, *> -> writeObject(value, depth)
                is Iterable<*> -> writeArray(value, depth)
                is BooleanArray -> writeArray(value.toList(), depth)
                is IntArray -> writeArray(value.toList(), depth)
                else -> writeString(value.toString())
            }
        }

        private fun writeNumber(d: Double) {
            if (d.isFinite() && d == Math.floor(d) && Math.abs(d) < 1e15) {
                out.append(d.toLong())
            } else if (!d.isFinite()) {
                out.append('0')
            } else {
                out.append(d)
            }
        }

        private fun writeObject(map: Map<*, *>, depth: Int) {
            if (map.isEmpty()) { out.append("{}"); return }
            out.append('{')
            var first = true
            for ((k, v) in map) {
                if (!first) out.append(',')
                first = false
                newline(depth + 1)
                writeString(k.toString())
                out.append(':')
                if (pretty) out.append(' ')
                writeValue(v, depth + 1)
            }
            newline(depth)
            out.append('}')
        }

        private fun writeArray(list: Iterable<*>, depth: Int) {
            val items = list.toList()
            if (items.isEmpty()) { out.append("[]"); return }
            out.append('[')
            var first = true
            for (v in items) {
                if (!first) out.append(',')
                first = false
                newline(depth + 1)
                writeValue(v, depth + 1)
            }
            newline(depth)
            out.append(']')
        }

        private fun newline(depth: Int) {
            if (!pretty) return
            out.append('\n')
            repeat(depth) { out.append("  ") }
        }

        private fun writeString(s: String) {
            out.append('"')
            for (c in s) {
                when (c) {
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    '\b' -> out.append("\\b")
                    else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
                }
            }
            out.append('"')
        }
    }
}

// ------------------------------------------------------------ typed access --

@Suppress("UNCHECKED_CAST")
fun Any?.asMap(): MutableMap<String, Any?>? = this as? MutableMap<String, Any?>

fun Any?.asMapOrEmpty(): MutableMap<String, Any?> = asMap() ?: LinkedHashMap()

@Suppress("UNCHECKED_CAST")
fun Any?.asList(): List<Any?>? = this as? List<Any?>

fun Any?.asDouble(): Double? = when (this) {
    is Number -> toDouble()
    is String -> toDoubleOrNull()
    else -> null
}

fun Any?.asInt(): Int? = asDouble()?.toInt()

fun Any?.asString(): String? = when (this) {
    null -> null
    is String -> this
    else -> toString()
}

fun Any?.asBool(fallback: Boolean = false): Boolean = when (this) {
    is Boolean -> this
    is Number -> toInt() != 0
    is String -> equals("true", ignoreCase = true)
    else -> fallback
}

fun Map<String, Any?>.str(key: String): String? = this[key].asString()
fun Map<String, Any?>.int(key: String, fallback: Int = 0): Int = this[key].asInt() ?: fallback
fun Map<String, Any?>.dbl(key: String, fallback: Double = 0.0): Double = this[key].asDouble() ?: fallback
fun Map<String, Any?>.bool(key: String, fallback: Boolean = false): Boolean = this[key].asBool(fallback)
fun Map<String, Any?>.obj(key: String): MutableMap<String, Any?>? = this[key].asMap()
fun Map<String, Any?>.list(key: String): List<Any?> = this[key].asList() ?: emptyList()
