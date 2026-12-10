package terrablock.client.render

import com.raylib.Raylib
import com.raylib.Raylib.Color
import terrablock.core.data.Rgb

/**
 * Thin drawing helpers over Raylib.
 *
 * Colours, vectors and rectangles are reused mutable structs: Raylib's Java
 * bindings allocate native memory per struct, so allocating inside the draw
 * loop would leak. Every helper here is only valid until the next call.
 */
object Draw {

    private val color = Color()
    private val vecA = Raylib.Vector2()
    private val vecB = Raylib.Vector2()
    private val vecC = Raylib.Vector2()
    private val rectSrc = Raylib.Rectangle()
    private val rectDst = Raylib.Rectangle()

    /** Colour from 0..1 components. */
    fun c(r: Float, g: Float, b: Float, a: Float = 1f): Color {
        color.r(byte(r)).g(byte(g)).b(byte(b)).a(byte(a))
        return color
    }

    fun c(rgb: Rgb, alpha: Float = rgb.a): Color = c(rgb.r, rgb.g, rgb.b, alpha)

    fun c(rgb: FloatArray, alpha: Float = 1f): Color =
        c(rgb[0], rgb[1], rgb[2], alpha)

    /** Grey/white helper: `shade(1f)` is white, `shade(0f)` is black. */
    fun shade(v: Float, alpha: Float = 1f): Color = c(v, v, v, alpha)

    private fun byte(v: Float): Byte =
        (v.coerceIn(0f, 1f) * 255f).toInt().toByte()

    /** Mixes two colours; [t] = 0 gives [a], 1 gives [b]. */
    fun mix(a: Rgb, b: Rgb, t: Float): Color {
        val k = t.coerceIn(0f, 1f)
        return c(a.r + (b.r - a.r) * k, a.g + (b.g - a.g) * k, a.b + (b.b - a.b) * k, a.a + (b.a - a.a) * k)
    }

    /** The same colour at a different opacity. */
    fun fade(rgb: Rgb, alpha: Float): Color = c(rgb, alpha)

    // ------------------------------------------------------------- shapes --
    fun rect(x: Float, y: Float, w: Float, h: Float, col: Color) {
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleRec(rectDst, col)
    }

    fun rect(x: Int, y: Int, w: Int, h: Int, col: Color) {
        Raylib.DrawRectangle(x, y, w, h, col)
    }

    fun rectRound(x: Float, y: Float, w: Float, h: Float, round: Float, col: Color) {
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleRounded(rectDst, round, 6, col)
    }

    fun rectOutline(x: Float, y: Float, w: Float, h: Float, col: Color) {
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleLinesEx(rectDst, 1f, col)
    }

    fun rectOutline(x: Float, y: Float, w: Float, h: Float, thickness: Float, col: Color) {
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleLinesEx(rectDst, thickness, col)
    }

    fun rectOutlineRound(x: Float, y: Float, w: Float, h: Float, round: Float, col: Color) {
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleRoundedLines(rectDst, round, 6, col)
    }

    /**
     * Rounded rect whose corner radius is in **pixels** — the unit the UI uses.
     * raylib's own variant takes a 0..1 corner fraction, which is easy to get
     * wrong (a radius of 6f becomes a full ellipse).
     */
    fun round(x: Float, y: Float, w: Float, h: Float, radius: Float, col: Color, segments: Int = 10) {
        if (w <= 0f || h <= 0f) return
        val r = (radius / Math.min(w, h)).coerceIn(0f, 1f)
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleRounded(rectDst, r, segments, col)
    }

    fun roundOutline(x: Float, y: Float, w: Float, h: Float, radius: Float, col: Color, segments: Int = 10) {
        if (w <= 0f || h <= 0f) return
        val r = (radius / Math.min(w, h)).coerceIn(0f, 1f)
        rectDst.x(x).y(y).width(w).height(h)
        Raylib.DrawRectangleRoundedLines(rectDst, r, segments, col)
    }

    fun circle(cx: Float, cy: Float, radius: Float, col: Color) {
        Raylib.DrawCircle(cx.toInt(), cy.toInt(), radius, col)
    }

    fun circleOutline(cx: Float, cy: Float, radius: Float, col: Color) {
        Raylib.DrawCircleLines(cx.toInt(), cy.toInt(), radius, col)
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, col: Color) {
        Raylib.DrawLine(x1.toInt(), y1.toInt(), x2.toInt(), y2.toInt(), col)
    }

    fun lineThick(x1: Float, y1: Float, x2: Float, y2: Float, thickness: Float, col: Color) {
        Raylib.DrawLineEx(vecA.x(x1).y(y1), vecB.x(x2).y(y2), thickness, col)
    }

    fun triangle(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float,
        col: Color,
    ) {
        vecA.x(x1).y(y1)
        vecB.x(x2).y(y2)
        vecC.x(x3).y(y3)
        Raylib.DrawTriangle(vecA, vecB, vecC, col)
    }

    /** Soft vertical gradient used by the menu and pause backdrops. */
    fun verticalGradient(
        x: Float, y: Float, w: Float, h: Float,
        top: Rgb, topAlpha: Float,
        bottom: Rgb, bottomAlpha: Float,
        steps: Int = 28,
    ) {
        val n = steps.coerceAtLeast(1)
        val band = h / n
        for (i in 0 until n) {
            val t = if (n == 1) 0f else i / (n - 1f)
            rect(
                x, y + band * i, w, band + 1f,
                c(
                    top.r + (bottom.r - top.r) * t,
                    top.g + (bottom.g - top.g) * t,
                    top.b + (bottom.b - top.b) * t,
                    topAlpha + (bottomAlpha - topAlpha) * t,
                ),
            )
        }
    }

    // --------------------------------------------------------------- text --
    /** Low-level: draw at an explicit pixel size with the game font. */
    fun text(value: String, x: Float, y: Float, size: Int, col: Color) {
        Fonts.draw(value, x, y, size, false, col)
    }

    fun textBold(value: String, x: Float, y: Float, size: Int, col: Color) {
        Fonts.draw(value, x, y, size, true, col)
    }

    /** Preferred: draw a line of text in a role from the type scale. */
    fun text(value: String, x: Float, y: Float, role: TextRole, col: Color) {
        Fonts.draw(value, x, y, Fonts.size(role), role.bold, col)
    }

    fun textWidth(value: String, size: Int): Int = Math.round(Fonts.width(value, size, false))

    fun textWidth(value: String, role: TextRole): Float = Fonts.width(value, role)

    fun textCentered(value: String, x: Float, y: Float, w: Float, size: Int, col: Color) {
        Fonts.drawCentered(value, x, y, w, size, false, col)
    }

    fun textCentered(value: String, x: Float, y: Float, w: Float, role: TextRole, col: Color) {
        Fonts.drawCentered(value, x, y, w, Fonts.size(role), role.bold, col)
    }

    fun textRight(value: String, x: Float, y: Float, w: Float, size: Int, col: Color) {
        Fonts.drawRight(value, x, y, w, size, false, col)
    }

    fun textRight(value: String, x: Float, y: Float, w: Float, role: TextRole, col: Color) {
        Fonts.drawRight(value, x, y, w, Fonts.size(role), role.bold, col)
    }

    /** Size used for body text everywhere, so layouts stay consistent. */
    const val FONT = 16
    const val FONT_SMALL = 16
    const val LINE = 20

    /** Greedy word wrap based on measured pixel width. */
    fun wrap(value: String, maxWidth: Int, size: Int = FONT): List<String> {
        if (value.isEmpty()) return listOf("")
        val words = value.split(' ')
        val lines = ArrayList<String>()
        val current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (textWidth(candidate, size) <= maxWidth || current.isEmpty()) {
                current.setLength(0)
                current.append(candidate)
            } else {
                lines += current.toString()
                current.setLength(0)
                current.append(word)
            }
        }
        if (current.isNotEmpty()) lines += current.toString()
        return lines.ifEmpty { listOf("") }
    }

    // ------------------------------------------------------------ scissor --
    fun pushScissor(x: Float, y: Float, w: Float, h: Float) {
        Raylib.BeginScissorMode(x.toInt(), y.toInt(), Math.max(0, w.toInt()), Math.max(0, h.toInt()))
    }

    fun popScissor() {
        Raylib.EndScissorMode()
    }

    // ------------------------------------------------------------ textures --
    /** Draws [texture] scaled into a rectangle, optionally mirrored on X. */
    fun texture(
        texture: Raylib.Texture,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        tint: Color,
        flipX: Boolean = false,
    ) {
        val tw = texture.width().toFloat()
        val th = texture.height().toFloat()
        rectSrc.x(if (flipX) tw else 0f).y(0f)
            .width(if (flipX) -tw else tw).height(th)
        rectDst.x(x).y(y).width(w).height(h)
        vecA.x(0f).y(0f)
        Raylib.DrawTexturePro(texture, rectSrc, rectDst, vecA, 0f, tint)
    }
}
