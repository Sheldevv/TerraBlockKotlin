package terrablock.core.network

/**
 * Line protocol: tab-separated fields terminated by `\n`.
 *
 * This is byte-for-byte the same format the Lua server used, so a Kotlin
 * client can talk to an original TerraBlock server and vice versa.
 */
object Protocol {

    fun line(vararg fields: Any?): String {
        val sb = StringBuilder()
        for ((i, value) in fields.withIndex()) {
            if (i > 0) sb.append('\t')
            val field = value?.toString() ?: ""
            require(!field.contains('\t') && !field.contains('\r') &&
                !field.contains('\n')) { "protocol fields cannot contain tabs or newlines" }
            sb.append(field)
        }
        sb.append('\n')
        return sb.toString()
    }

    fun fields(line: String): List<String> {
        val trimmed = line.trimEnd('\r', '\n')
        return trimmed.split('\t')
    }

    fun number(value: String?, minimum: Double, maximum: Double): Double? {
        val n = value?.toDoubleOrNull() ?: return null
        if (n.isNaN() || n < minimum || n > maximum) return null
        return n
    }

    fun int(value: String?, minimum: Int, maximum: Int): Int? {
        val n = value?.toDoubleOrNull() ?: return null
        if (n.isNaN() || n != Math.floor(n) || n < minimum || n > maximum) return null
        return n.toInt()
    }

    /** Player names: alphanumerics, spaces, underscores and dashes, max 16. */
    fun name(value: String?): String {
        val cleaned = (value ?: "").filter {
            it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-'
        }.take(16)
        return cleaned.ifEmpty { "Player" }
    }
}
