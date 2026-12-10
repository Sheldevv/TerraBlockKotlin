package terrablock.client.render

import com.raylib.Raylib
import terrablock.core.GameDirs
import java.nio.file.Files
import java.nio.file.Path

/** Text roles: a screen asks for a role, never a number. */
enum class TextRole(val px: Float, val bold: Boolean) {
    DISPLAY(34f, true),
    HEADING(24f, true),
    BODY(16f, false),
    LABEL(16f, true),
    CAPTION(16f, false),
}

/**
 * The game's font: Silkscreen (OFL), rasterised once per pixel size and drawn
 * with a point filter so glyphs stay crisp at every UI scale.
 *
 * raylib's built-in font is a 10px bitmap that blurs the moment it is scaled;
 * this replaces it for the whole UI and falls back to it only when the font
 * file is missing, so a stripped build still runs.
 */
object Fonts {

    const val ASCII_FIRST = 32
    const val ASCII_COUNT = 95

    private val faces = HashMap<Long, Raylib.Font>()
    private val widths = HashMap<String, Float>()
    private val vec = Raylib.Vector2()
    private var fallback: Raylib.Font? = null
    private var reported = false

    /** Pixel size for [role] at the current [Theme.uiScale]. */
    fun size(role: TextRole): Int = Math.max(8, Math.round(role.px * Theme.uiScale))

    fun init() {
        // Warm the two most common faces during startup instead of mid-frame.
        face(size(TextRole.BODY), false)
        face(size(TextRole.HEADING), true)
    }

    private fun path(bold: Boolean): Path = GameDirs.assets.resolve(
        "ui/font/" + if (bold) "Silkscreen-Bold.ttf" else "Silkscreen-Regular.ttf",
    )

    private fun face(px: Int, bold: Boolean): Raylib.Font {
        val key = (if (bold) 1L else 0L) shl 40 or px.toLong()
        faces[key]?.let { return it }

        val file = path(bold)
        var font: Raylib.Font? = null
        if (Files.isRegularFile(file)) {
            val codepoints = IntArray(ASCII_COUNT) { ASCII_FIRST + it }
            try {
                font = Raylib.LoadFontEx(file.toString(), px, codepoints, codepoints.size)
            } catch (e: Throwable) {
                if (!reported) {
                    reported = true
                    System.err.println("[font] ${file.fileName}: ${e.message}")
                }
            }
        } else if (!reported) {
            reported = true
            System.err.println("[font] missing ${file} — using the raylib default font")
        }

        val chosen = font?.takeIf { it.baseSize() > 0 } ?: run {
            val f = fallback ?: Raylib.GetFontDefault().also { fallback = it }
            f
        }
        if (font != null && font.baseSize() > 0) {
            Raylib.SetTextureFilter(font.texture(), Raylib.TEXTURE_FILTER_POINT)
        }
        faces[key] = chosen
        return chosen
    }

    // ---------------------------------------------------------------- draw --
    /**
     * The atlas only carries ASCII, so typographic characters (em dashes,
     * ellipses, curly quotes, bullets) are folded to their ASCII stand-ins
     * instead of rendering as a row of missing glyphs.
     */
    fun sanitize(text: String): String {
        var needs = false
        for (ch in text) if (ch.code > 126) { needs = true; break }
        if (!needs) return text
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(
                when (ch) {
                    '\u2014', '\u2013', '\u00b7', '\u2022' -> '-'
                    '\u2026' -> "..."
                    '\u2018', '\u2019' -> "'"
                    '\u201c', '\u201d' -> "\""
                    '\u00d7' -> "x"
                    else -> if (ch.code in 32..126) ch else ' '
                },
            )
        }
        return sb.toString()
    }

    fun draw(text: String, x: Float, y: Float, px: Int, bold: Boolean, color: Raylib.Color) {
        if (text.isEmpty()) return
        val safe = sanitize(text)
        vec.x(x).y(y)
        Raylib.DrawTextEx(face(px, bold), safe, vec, px.toFloat(), 0f, color)
    }

    fun drawCentered(text: String, x: Float, y: Float, w: Float, px: Int, bold: Boolean, color: Raylib.Color) {
        if (text.isEmpty()) return
        draw(text, x + (w - width(text, px, bold)) / 2f, y, px, bold, color)
    }

    fun drawRight(text: String, x: Float, y: Float, w: Float, px: Int, bold: Boolean, color: Raylib.Color) {
        if (text.isEmpty()) return
        draw(text, x + w - width(text, px, bold), y, px, bold, color)
    }

    // ------------------------------------------------------------- measure --
    fun width(text: String, px: Int, bold: Boolean): Float {
        if (text.isEmpty()) return 0f
        val clean = sanitize(text)
        val key = "${if (bold) 'b' else 'r'}$px|$clean"
        widths[key]?.let { return it }
        if (widths.size > 8192) widths.clear()
        val measured = Raylib.MeasureTextEx(face(px, bold), clean, px.toFloat(), 0f).x()
        widths[key] = measured
        return measured
    }

    fun width(text: String, role: TextRole): Float = width(text, size(role), role.bold)

    fun size(text: String, role: TextRole): Pair<Float, Float> =
        width(text, role) to (size(role).toFloat() + Theme.px(2f))

    /** Vertical offset that centres one line of [px] text in a [h] tall box. */
    fun baseline(px: Int, h: Float): Float = (h - px) / 2f

    /** Greedy word wrap against a measured pixel width. */
    fun wrap(text: String, maxWidth: Float, role: TextRole): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        val current = StringBuilder()
        for (word in text.split(' ')) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (width(candidate, role) <= maxWidth || current.isEmpty()) {
                current.setLength(0)
                current.append(candidate)
            } else {
                out += current.toString()
                current.setLength(0)
                current.append(word)
            }
        }
        if (current.isNotEmpty()) out += current.toString()
        return out.ifEmpty { listOf("") }
    }

    /** Cuts [text] so it fits [maxWidth], ending in an ellipsis when shortened. */
    fun ellipsize(text: String, maxWidth: Float, role: TextRole): String {
        if (width(text, role) <= maxWidth) return text
        var cut = text
        while (cut.isNotEmpty() && width("$cut...", role) > maxWidth) {
            cut = cut.dropLast(1)
        }
        return if (cut.isEmpty()) "" else "$cut..."
    }

    /** Drops the font atlases; called when the UI scale changes. */
    fun clear() {
        for (font in faces.values.toSet()) {
            if (font !== fallback) Raylib.UnloadFont(font)
        }
        faces.clear()
        widths.clear()
    }
}
