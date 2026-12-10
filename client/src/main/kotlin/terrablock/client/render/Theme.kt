package terrablock.client.render

import terrablock.core.data.Rgb

/**
 * The one place the UI gets its colours, spacing and type sizes.
 *
 * Nothing in `ui/` should contain an `Rgb(...)` literal or a raw pixel gap;
 * screens compose tokens instead so the whole game stays consistent and a
 * single change here restyles every screen.
 */
object Theme {

    // ------------------------------------------------------------- palette --
    val bg = Rgb(0.043f, 0.055f, 0.078f)
    val bgDeep = Rgb(0.025f, 0.032f, 0.047f)
    val surface = Rgb(0.086f, 0.104f, 0.136f)
    val surfaceHi = Rgb(0.129f, 0.157f, 0.200f)
    val surfaceLo = Rgb(0.035f, 0.045f, 0.062f)

    val border = Rgb(0.196f, 0.239f, 0.300f)
    val borderHi = Rgb(0.353f, 0.439f, 0.541f)

    val text = Rgb(0.918f, 0.941f, 0.972f)
    val textMuted = Rgb(0.588f, 0.647f, 0.737f)
    val textDim = Rgb(0.404f, 0.451f, 0.529f)

    val accent = Rgb(0.376f, 0.784f, 0.560f)
    val accentHover = Rgb(0.478f, 0.870f, 0.642f)
    val accentDark = Rgb(0.129f, 0.310f, 0.220f)
    val accentInk = Rgb(0.027f, 0.086f, 0.047f)
    val gold = Rgb(0.980f, 0.800f, 0.290f)
    val info = Rgb(0.450f, 0.820f, 0.960f)
    val danger = Rgb(0.878f, 0.290f, 0.310f)
    val dangerBg = Rgb(0.196f, 0.070f, 0.086f)
    val dangerHover = Rgb(0.290f, 0.098f, 0.118f)

    // ------------------------------------------------------------- metrics --
    /** 4px base grid, scaled with the window. */
    val XS: Float get() = 4f * uiScale
    val SM: Float get() = 8f * uiScale
    val MD: Float get() = 12f * uiScale
    val LG: Float get() = 16f * uiScale
    val XL: Float get() = 24f * uiScale
    val XXL: Float get() = 32f * uiScale

    val radius: Float get() = 6f * uiScale
    val radiusSm: Float get() = 3f * uiScale

    /**
     * True while a touch screen drives the UI. A finger is wider than a mouse
     * cursor, so every button and row grows, and screens reflow around it.
     */
    var touch = false

    val rowHeight: Float get() = (if (touch) 44f else 34f) * uiScale
    val controlH: Float get() = (if (touch) 54f else 40f) * uiScale

    // --------------------------------------------------------------- scale --
    /** `auto`, `small`, `normal` or `large`; settable from the Settings screen. */
    var scaleMode = "auto"
        private set

    var uiScale = 1f
        private set

    fun setScaleMode(mode: String) {
        scaleMode = mode
        update(sizeW, sizeH)
    }

    private var sizeW = 1280f
    private var sizeH = 720f

    /** Recomputes [uiScale] for the current window. Cheap; call once a frame. */
    fun update(sw: Float, sh: Float) {
        sizeW = sw
        sizeH = sh
        uiScale = when (scaleMode) {
            "small" -> 0.8f
            "normal" -> 1f
            "large" -> 1.3f
            else -> Math.min(sw / 1280f, sh / 720f).coerceIn(0.72f, 1.6f)
        }
    }

    fun px(v: Float): Float = v * uiScale
    fun px(v: Float, min: Float): Float = (v * uiScale).coerceAtLeast(min)
}
