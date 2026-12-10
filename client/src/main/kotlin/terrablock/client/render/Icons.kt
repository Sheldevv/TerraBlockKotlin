package terrablock.client.render

import terrablock.core.use

import com.raylib.Raylib
import terrablock.core.Cfg
import terrablock.core.GameDirs
import terrablock.core.S
import terrablock.core.model.Block
import terrablock.core.model.Player
import terrablock.core.model.Enemy
import terrablock.core.systems.Logic
import terrablock.core.systems.LogicCell
import java.nio.file.Files

/**
 * Sprite loading plus the procedural fallbacks from `src/ui/icons.lua`.
 *
 * Textures are discovered by filename inside `assets/` instead of a hardcoded
 * table, so adding `assets/blocks/MyBlock.PNG` is enough for a datapack to give
 * a block a sprite. Missing sprites fall back to drawn shapes, exactly like the
 * original, which keeps every item readable even with no assets at all.
 */
object Icons {

    private val index = HashMap<String, String>()
    private val cache = HashMap<String, Raylib.Texture?>()
    private var scanned = false

    /** Names that differ from the sprite filename. */
    private val aliases = mapOf(
        "planks" to "birchplanks",
        "wire" to "wire",
        "chest" to "chest",
    )

    fun init() {
        if (scanned) return
        scanned = true
        val root = GameDirs.assets
        if (!Files.isDirectory(root)) {
            System.err.println("[assets] directory not found: $root (using procedural art)")
            return
        }
        try {
            Files.walk(root).use { walk ->
                walk.filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().lowercase().endsWith(".png") }
                    .forEach { path -> index[normalize(path.fileName.toString())] = path.toString() }
            }
        } catch (e: Exception) {
            System.err.println("[assets] ${e.message}")
        }
        println("[assets] ${index.size} sprites indexed from $root")
    }

    private fun normalize(name: String): String =
        name.substringBeforeLast('.').lowercase().filter { it.isLetterOrDigit() }

    private fun resolvePath(id: String): String? {
        S.textureOverrides[id]?.let { custom ->
            if (Files.isRegularFile(java.nio.file.Paths.get(custom))) return custom
        }
        val key = aliases[id.lowercase()] ?: id.lowercase()
        // One sprite covers a family: Wire4 -> Wire, Lever16On -> LeverOn.
        val on = key.endsWith("on")
        val stem = (if (on) key.dropLast(2) else key).replace(Regex("[0-9]+$"), "")
        for (candidate in listOf(key, stem + if (on) "on" else "")) {
            index[normalize(candidate)]?.let { return it }
        }
        return null
    }

    private val reported = HashSet<String>()

    private fun load(path: String): Raylib.Texture? = try {
        val texture = Raylib.LoadTexture(path)
        val width = texture?.width() ?: 0
        val height = texture?.height() ?: 0
        if (texture == null || width <= 0 || height <= 0) {
            if (reported.add(path)) {
                System.err.println("[assets] unusable texture for $path (read ${width}x$height)")
            }
            null
        } else {
            Raylib.SetTextureFilter(texture, Raylib.TEXTURE_FILTER_POINT)
            texture
        }
    } catch (e: Throwable) {
        if (reported.add(path)) System.err.println("[assets] $path: ${e.message}")
        null
    }

    fun textureFor(id: String): Raylib.Texture? {
        init()
        if (cache.containsKey(id)) return cache[id]
        val path = resolvePath(id)
        val texture = if (path == null) null else load(path)
        cache[id] = texture
        return texture
    }

    fun hasTexture(id: String): Boolean = textureFor(id) != null

    private val pathCache = HashMap<String, Raylib.Texture?>()

    /** Loads an arbitrary sprite path, used by mod/data-pack icons. */
    fun textureByPath(path: String): Raylib.Texture? {
        if (pathCache.containsKey(path)) return pathCache[path]
        val texture = if (java.nio.file.Files.isRegularFile(java.nio.file.Paths.get(path))) load(path) else null
        pathCache[path] = texture
        return texture
    }

    fun shutdown() {
        for (texture in cache.values) if (texture != null) Raylib.UnloadTexture(texture)
        cache.clear()
    }

    // ---------------------------------------------------------------- blocks --
    private fun alphaFor(type: String, block: Block?): Float {
        S.blockDefs[type]?.alpha?.let { return it }
        return when (type) {
            "Water" -> 0.72f
            "Ice" -> 0.85f
            "Glass" -> 0.55f
            else -> 1f
        }
    }

    /**
     * @param cell live logic state of the tile, when it has one: levers and
     *   buttons swap to their `…On` sprite, wires are tinted by their power.
     * @param links connected-wire mask from [Logic.wireLinks]; -1 means "not in
     *   a network" (item icons) and keeps the plain wire sprite.
     * @param state configuration suffix tried before the base sprite, e.g. a
     *   gate's facing (`E`/`S`/`W`/`N`) or a platform's `Top`/`Middle`/`Bottom`.
     *   A block only needs to ship the extra PNGs; no code changes per block.
     */
    fun drawBlock(
        type: String, px: Float, py: Float, size: Float, background: Boolean,
        block: Block?, cell: LogicCell? = null, links: Int = -1, state: String? = null,
    ) {
        val def = S.blockDefs[type]
        val shape = def?.shape
        val wire = Logic.isWire(type) || shape == "wire"
        // A block names the sprite it uses, so a whole family shares one PNG.
        val base = def?.texture ?: type
        val key = when {
            wire && links >= 0 -> Logic.wireSprite(base, links)
            state != null -> base + state
            else -> base
        }
        val lit = cell != null && cell.value != 0L
        val texture = (if (lit) textureFor("${key}On") else null)
            ?: textureFor(key) ?: textureFor(base) ?: textureFor(type)
        val alpha = if (wire) 1f else alphaFor(type, block)
        if (texture != null) {
            val brightness = if (background) 0.72f else 1f
            val tint = if (wire) wireTint(cell, brightness) else Draw.shade(brightness, alpha)
            Draw.texture(texture, px, py, size, size, tint)
            return
        }
        drawProcedural(type, shape ?: type, px, py, size, background, alpha, lit)
    }

    /**
     * Wire sprites are greyscale so the engine can tint them: an unpowered run
     * is a dull dark red and a full net glows. An item icon has no cell, so it
     * gets the middle of the ramp and still reads as a red wire.
     */
    private fun wireTint(cell: LogicCell?, brightness: Float): Raylib.Color {
        val level = if (cell == null) {
            0.55f
        } else {
            val mask = Logic.mask(cell.bitWidth)
            if (mask <= 0L) 0f else (cell.value.toFloat() / mask).coerceIn(0f, 1f)
        }
        return Draw.c(
            (0.42f + 0.58f * level) * brightness,
            (0.10f + 0.28f * level) * brightness,
            (0.08f + 0.22f * level) * brightness,
        )
    }

    /** Drawn stand-in for a block that has no sprite, picked by its `shape`. */
    private fun drawProcedural(
        type: String, shape: String, px: Float, py: Float, size: Float,
        background: Boolean, alpha: Float, lit: Boolean,
    ) {
        val u = size / Cfg.GRID.toFloat()
        val base = S.getColor(type)
        val brightness = if (background) 0.72f else 1f
        Draw.rect(px, py, size, size, Draw.c(base, alpha * brightness))

        when (shape) {
            // ---- placeholder shapes a block def can name with "shape" ----
            "wire" -> {
                val col = if (lit) Draw.c(0.95f, 0.25f, 0.22f, alpha) else Draw.c(0.45f, 0.16f, 0.14f, alpha)
                Draw.rect(px + size / 2f - 3f * u, py, 6f * u, size, col)
                Draw.rect(px, py + size / 2f - 3f * u, size, 6f * u, col)
            }

            "lever" -> {
                Draw.rect(px + 2f * u, py + 4f * u, size - 4f * u, size - 8f * u, Draw.c(0.26f, 0.26f, 0.30f, alpha))
                Draw.rect(px + 4f * u, py + 6f * u, size - 8f * u, size - 12f * u, Draw.c(0.48f, 0.36f, 0.20f, alpha))
                val cx = px + size / 2f
                val cy = py + size / 2f
                val tipX = cx + if (lit) 4f * u else -4f * u
                Draw.lineThick(cx, cy + 3f * u, tipX, cy - 5f * u, 3f * u, Draw.c(0.78f, 0.78f, 0.82f, alpha))
                Draw.circle(
                    tipX, cy - 5f * u, 2.4f * u,
                    Draw.c(if (lit) 1f else 0.72f, if (lit) 0.42f else 0.30f, if (lit) 0.26f else 0.22f, alpha),
                )
            }

            "button" -> {
                Draw.rect(px + 2f * u, py + 2f * u, size - 4f * u, size - 4f * u, Draw.c(0.30f, 0.30f, 0.34f, alpha))
                val inset = if (lit) 5f else 3.5f
                Draw.rect(
                    px + inset * u, py + inset * u, size - inset * 2f * u, size - inset * 2f * u,
                    Draw.c(if (lit) 0.90f else 0.62f, if (lit) 0.36f else 0.30f, 0.28f, alpha),
                )
                if (lit) Draw.circle(px + size / 2f, py + size / 2f, 7f * u, Draw.c(1f, 0.55f, 0.35f, 0.45f))
            }

            "gate" -> {
                Draw.rect(px + 2f * u, py + 2f * u, size - 4f * u, size - 4f * u, Draw.c(0.18f, 0.22f, 0.30f, alpha))
                Draw.rectOutline(px + 2f * u, py + 2f * u, size - 4f * u, size - 4f * u, Draw.c(0.55f, 0.78f, 0.98f, alpha * 0.9f))
                Draw.rect(px + 6f * u, py + 12f * u, size - 12f * u, 3f * u, Draw.c(0.55f, 0.78f, 0.98f, alpha * 0.8f))
            }

            "lamp" -> {
                Draw.rect(px + 4f * u, py + 4f * u, size - 8f * u, size - 8f * u, Draw.c(if (lit) 1f else 0.55f, if (lit) 0.85f else 0.45f, 0.30f, alpha))
                if (lit) Draw.circle(px + size / 2f, py + size / 2f, 9f * u, Draw.c(1f, 0.95f, 0.55f, 0.55f))
            }

            "box" -> {
                Draw.rect(px + 2f * u, py + 2f * u, size - 4f * u, size - 4f * u, Draw.c(base, alpha * brightness))
                Draw.rectOutline(px + 2f * u, py + 2f * u, size - 4f * u, size - 4f * u, Draw.c(0f, 0f, 0f, 0.35f * alpha))
            }

            "Grass" -> {
                Draw.rect(px, py, size, 6f * u, Draw.c(0.36f, 0.62f, 0.28f, alpha))
                Draw.rect(px, py + 6f * u, size, 3f * u, Draw.c(0.29f, 0.50f, 0.22f, alpha))
            }

            "Log", "BirchLog" -> {
                val ring = if (type == "BirchLog") Draw.c(0.86f, 0.84f, 0.78f, alpha) else Draw.c(0.35f, 0.24f, 0.15f, alpha)
                Draw.rect(px + 4f * u, py + 4f * u, 5f * u, size - 8f * u, ring)
                Draw.rect(px + size - 11f * u, py + 8f * u, 3f * u, size - 14f * u, ring)
            }

            "Leaves", "PineLeaves" -> {
                val dark = Draw.c(0.18f, 0.34f, 0.16f, alpha)
                val step = 7f * u
                var gx = px + 3f * u
                while (gx < px + size - 2f * u) {
                    var gy = py + 3f * u
                    while (gy < py + size - 2f * u) {
                        if (S.hash2((gx / u).toInt(), (gy / u).toInt(), 7, 3) > 0.55) {
                            Draw.rect(gx, gy, 4f * u, 4f * u, dark)
                        }
                        gy += step
                    }
                    gx += step
                }
            }

            "Torch" -> {
                Draw.rect(px + size / 2f - 2f * u, py + 10f * u, 4f * u, size - 10f * u, Draw.c(0.42f, 0.29f, 0.16f, alpha))
                Draw.rect(px + size / 2f - 4f * u, py + 2f * u, 8f * u, 9f * u, Draw.c(1f, 0.72f, 0.20f, alpha))
                Draw.rect(px + size / 2f - 2f * u, py + 4f * u, 4f * u, 6f * u, Draw.c(1f, 0.94f, 0.55f, alpha))
            }

            "Tnt" -> {
                Draw.rect(px, py + 8f * u, size, 16f * u, Draw.c(0.88f, 0.20f, 0.18f, alpha))
                Draw.rect(px + 3f * u, py + 13f * u, 8f * u, 6f * u, Draw.c(1f, 1f, 1f, alpha))
                Draw.rect(px + 13f * u, py + 13f * u, 8f * u, 6f * u, Draw.c(1f, 1f, 1f, alpha))
                Draw.rect(px + 12f * u, py + 13f * u, 2f * u, 6f * u, Draw.c(0.88f, 0.20f, 0.18f, alpha))
            }

            "Ladder" -> {
                Draw.rect(px, py, size, size, Draw.c(0f, 0f, 0f, 0f))
                val rail = Draw.c(0.55f, 0.38f, 0.20f, alpha)
                Draw.rect(px + 6f * u, py, 4f * u, size, rail)
                Draw.rect(px + size - 10f * u, py, 4f * u, size, rail)
                var ry = py + 5f * u
                while (ry < py + size) {
                    Draw.rect(px + 6f * u, ry, size - 12f * u, 4f * u, rail)
                    ry += 10f * u
                }
            }

            "Platform" -> {
                Draw.rect(px, py, size, 6f * u, Draw.c(0.62f, 0.45f, 0.24f, alpha))
            }

            "Rope" -> {
                Draw.rect(px + size / 2f - 3f * u, py, 6f * u, size, Draw.c(0.72f, 0.62f, 0.40f, alpha))
                var ry = py + 4f * u
                while (ry < py + size) {
                    Draw.rect(px + size / 2f - 5f * u, ry, 10f * u, 3f * u, Draw.c(0.52f, 0.42f, 0.26f, alpha))
                    ry += 9f * u
                }
            }

            "Bed" -> {
                Draw.rect(px, py + 10f * u, size, 18f * u, Draw.c(0.82f, 0.24f, 0.26f, alpha))
                Draw.rect(px, py + 8f * u, size, 8f * u, Draw.c(0.95f, 0.95f, 0.95f, alpha))
            }

            "Door" -> {
                Draw.rect(px + 2f * u, py, size - 4f * u, size, Draw.c(0.66f, 0.47f, 0.26f, alpha))
                Draw.circle(px + size - 9f * u, py + size / 2f, 2f * u, Draw.c(0.9f, 0.8f, 0.3f, alpha))
            }

            "Chest" -> {
                Draw.rect(px + 2f * u, py + 6f * u, size - 4f * u, 22f * u, Draw.c(0.62f, 0.42f, 0.20f, alpha))
                Draw.rect(px + 2f * u, py + 6f * u, size - 4f * u, 7f * u, Draw.c(0.72f, 0.52f, 0.26f, alpha))
                Draw.rect(px + size / 2f - 3f * u, py + 12f * u, 6f * u, 6f * u, Draw.c(0.95f, 0.82f, 0.32f, alpha))
            }

            "Workbench" -> {
                Draw.rect(px, py, size, 8f * u, Draw.c(0.72f, 0.55f, 0.31f, alpha))
                Draw.rect(px + 3f * u, py + 8f * u, 5f * u, size - 8f * u, Draw.c(0.52f, 0.38f, 0.21f, alpha))
                Draw.rect(px + size - 8f * u, py + 8f * u, 5f * u, size - 8f * u, Draw.c(0.52f, 0.38f, 0.21f, alpha))
            }

            "Furnace" -> {
                Draw.rect(px, py, size, size, Draw.c(0.36f, 0.36f, 0.38f, alpha))
                Draw.rect(px + 6f * u, py + 14f * u, size - 12f * u, 12f * u, Draw.c(0.10f, 0.09f, 0.09f, alpha))
                Draw.rect(px + 9f * u, py + 18f * u, size - 18f * u, 8f * u, Draw.c(0.95f, 0.55f, 0.18f, alpha))
            }

            "Bookshelf" -> {
                Draw.rect(px, py, size, size, Draw.c(0.55f, 0.38f, 0.20f, alpha))
                Draw.rect(px + 2f * u, py + 3f * u, size - 4f * u, 10f * u, Draw.c(0.75f, 0.60f, 0.40f, alpha))
                Draw.rect(px + 2f * u, py + 18f * u, size - 4f * u, 10f * u, Draw.c(0.75f, 0.60f, 0.40f, alpha))
                Draw.rect(px + 6f * u, py + 4f * u, 4f * u, 8f * u, Draw.c(0.80f, 0.25f, 0.25f, alpha))
                Draw.rect(px + 14f * u, py + 4f * u, 4f * u, 8f * u, Draw.c(0.30f, 0.45f, 0.80f, alpha))
            }

            "Cactus" -> {
                Draw.rect(px + 8f * u, py, 16f * u, size, Draw.c(0.30f, 0.60f, 0.32f, alpha))
                Draw.rect(px + 2f * u, py + 10f * u, 8f * u, 5f * u, Draw.c(0.30f, 0.60f, 0.32f, alpha))
                Draw.rect(px + 22f * u, py + 16f * u, 8f * u, 5f * u, Draw.c(0.30f, 0.60f, 0.32f, alpha))
            }

            "Mushroom" -> {
                Draw.rect(px + 12f * u, py + 16f * u, 8f * u, 14f * u, Draw.c(0.92f, 0.90f, 0.80f, alpha))
                Draw.circle(px + 16f * u, py + 14f * u, 11f * u, Draw.c(0.80f, 0.22f, 0.22f, alpha))
                Draw.circle(px + 11f * u, py + 12f * u, 2.5f * u, Draw.c(1f, 1f, 1f, alpha))
                Draw.circle(px + 20f * u, py + 15f * u, 2f * u, Draw.c(1f, 1f, 1f, alpha))
            }

            "Crystal" -> {
                Draw.triangle(
                    px + size / 2f, py + 2f * u,
                    px + size - 5f * u, py + size - 4f * u,
                    px + 5f * u, py + size - 4f * u,
                    Draw.c(0.55f, 0.85f, 0.95f, alpha),
                )
            }

            else -> {
                if (Logic.isLogic(type)) {
                    Draw.rectOutline(px + 2f * u, py + 2f * u, size - 4f * u, size - 4f * u, Draw.c(0.85f, 0.85f, 0.95f, alpha * 0.7f))
                } else {
                    Draw.rect(px + 3f * u, py + 3f * u, size - 6f * u, size - 6f * u, Draw.c(base, alpha * brightness * 0.85f))
                }
            }
        }
    }

    // ----------------------------------------------------------------- icons --
    /** Draws a block/item icon at `size` square, centred in the box. */
    fun drawIcon(id: String, cx: Float, cy: Float, size: Float) {
        val x = cx - size / 2f
        val y = cy - size / 2f
        // Armor first: its shape is drawn, never a block or item sprite.
        val worn = terrablock.core.data.Armor.of(id)
        if (worn != null) {
            drawArmorIcon(worn, x, y, size)
            return
        }
        val def = S.blockDefs[id]
        val texture = textureFor(def?.texture ?: id)
        if (texture != null) {
            Draw.texture(texture, x, y, size, size, Draw.shade(1f))
            return
        }
        if (S.isBlock(id)) {
            // Icons are not part of a network, so a wire shows every arm it could have.
            val links = if (Logic.isWire(id) || def?.shape == "wire") 15 else -1
            drawBlock(id, x, y, size, false, null, null, links, null)
            return
        }
        val col = S.getColor(id)
        Draw.rectRound(x + 2f, y + 2f, size - 4f, size - 4f, 0.25f, Draw.c(col))
        Draw.rectOutlineRound(x + 2f, y + 2f, size - 4f, size - 4f, 0.25f, Draw.c(0f, 0f, 0f, 0.35f))
    }

    /**
     * A helmet, torso, legs or boots in the piece's material colour.
     *
     * `Draw.c` hands back one shared color object, so every call here is made
     * inline with its own `Draw.c`; keeping two colors in locals makes the
     * second call overwrite the first and the shapes turn invisible.
     */
    private fun drawArmorIcon(def: terrablock.core.data.ArmorDef, x: Float, y: Float, size: Float) {
        val u = size / Cfg.GRID.toFloat()
        val color = def.color
        when (def.slot) {
            terrablock.core.data.Armor.HEAD -> {
                Draw.rectRound(x + 4f * u, y + 6f * u, size - 8f * u, size - 14f * u, 0.35f, Draw.c(color))
                Draw.rect(x + 2f * u, y + 12f * u, size - 4f * u, 4f * u, Draw.c(color))
                Draw.rectOutline(x + 4f * u, y + 6f * u, size - 8f * u, size - 14f * u, Draw.c(0f, 0f, 0f, 0.35f))
                Draw.rect(x + 12f * u, y + 16f * u, 8f * u, 3f * u, Draw.c(0f, 0f, 0f, 0.45f))
            }

            terrablock.core.data.Armor.CHEST -> {
                Draw.rectRound(x + 6f * u, y + 8f * u, size - 12f * u, size - 12f * u, 0.2f, Draw.c(color))
                Draw.rect(x + 2f * u, y + 9f * u, 5f * u, size - 20f * u, Draw.c(color))
                Draw.rect(x + size - 7f * u, y + 9f * u, 5f * u, size - 20f * u, Draw.c(color))
                Draw.rectOutline(x + 6f * u, y + 8f * u, size - 12f * u, size - 12f * u, Draw.c(0f, 0f, 0f, 0.35f))
            }

            terrablock.core.data.Armor.LEGS -> {
                Draw.rect(x + 7f * u, y + 6f * u, size - 14f * u, 8f * u, Draw.c(color))
                Draw.rect(x + 7f * u, y + 14f * u, 7f * u, size - 20f * u, Draw.c(color))
                Draw.rect(x + size - 14f * u, y + 14f * u, 7f * u, size - 20f * u, Draw.c(color))
                Draw.rectOutline(x + 7f * u, y + 6f * u, size - 14f * u, 8f * u, Draw.c(0f, 0f, 0f, 0.35f))
            }

            else -> {
                Draw.rect(x + 5f * u, y + 8f * u, 8f * u, size - 16f * u, Draw.c(color))
                Draw.rect(x + 4f * u, y + 18f * u, 13f * u, 6f * u, Draw.c(color))
                Draw.rect(x + size - 13f * u, y + 8f * u, 8f * u, size - 16f * u, Draw.c(color))
                Draw.rect(x + size - 17f * u, y + 18f * u, 13f * u, 6f * u, Draw.c(color))
            }
        }
    }

    // ---------------------------------------------------------------- player --
    fun drawPlayer(player: Player, offX: Float = 0f, offY: Float = 0f) {
        val texture = textureFor("player")
        val px = player.x.toFloat() + offX
        val py = player.y.toFloat() + offY
        val w = player.w.toFloat()
        val h = player.h.toFloat()
        val tint = if (player.hurt > 0) Draw.c(1f, 0.55f, 0.55f) else Draw.shade(1f)
        if (texture != null) {
            Draw.texture(texture, px, py, w, h, tint, flipX = player.facing < 0)
        } else {
            Draw.rect(px, py, w, h, Draw.c(0.35f, 0.55f, 0.95f))
            Draw.rect(px + 6f, py + 6f, w - 12f, 10f, Draw.c(0.95f, 0.85f, 0.72f))
            Draw.rect(px + 10f, py + 9f, 3f, 3f, Draw.c(0.1f, 0.1f, 0.1f))
            Draw.rect(px + w - 13f, py + 9f, 3f, 3f, Draw.c(0.1f, 0.1f, 0.1f))
        }
    }

    /** Remote players are drawn like the local one, tinted per player id. */
    fun drawRemotePlayer(x: Double, y: Double, facing: Int, name: String, offX: Float = 0f, offY: Float = 0f) {
        val texture = textureFor("player")
        val tint = Draw.c(1f, 1f, 1f, 0.95f)
        val px = x.toFloat() + offX
        val py = y.toFloat() + offY
        if (texture != null) {
            Draw.texture(texture, px, py, 32f, 32f, tint, flipX = facing < 0)
        } else {
            Draw.rect(px, py, 32f, 32f, Draw.c(0.95f, 0.55f, 0.30f))
        }
        Draw.textCentered(name, px - 40f, py - 20f, 112f, Draw.FONT_SMALL, Draw.shade(1f))
    }

    // ---------------------------------------------------------------- mobs --
    fun drawEnemy(enemy: Enemy, offX: Float = 0f, offY: Float = 0f) {
        val texture = textureFor(enemy.kind)
        val tint = if (enemy.hurt > 0) Draw.c(1f, 0.5f, 0.5f) else Draw.shade(1f)
        if (texture != null) {
            Draw.texture(texture, enemy.x.toFloat() + offX, enemy.y.toFloat() + offY, enemy.w.toFloat(), enemy.h.toFloat(), tint)
            return
        }
        val x = enemy.x.toFloat() + offX
        val y = enemy.y.toFloat() + offY
        val w = enemy.w.toFloat()
        val h = enemy.h.toFloat()
        when (enemy.kind) {
            "slime" -> {
                Draw.rectRound(x, y + h * 0.25f, w, h * 0.75f, 0.5f, Draw.c(0.30f, 0.75f, 0.35f, 0.9f))
                Draw.rect(x + w * 0.25f, y + h * 0.45f, 4f, 4f, Draw.c(0.05f, 0.10f, 0.05f))
                Draw.rect(x + w * 0.65f, y + h * 0.45f, 4f, 4f, Draw.c(0.05f, 0.10f, 0.05f))
            }

            "bat" -> {
                Draw.rect(x + w * 0.3f, y + h * 0.25f, w * 0.4f, h * 0.6f, Draw.c(0.45f, 0.30f, 0.55f))
                Draw.triangle(x, y + h * 0.2f, x + w * 0.3f, y + h * 0.35f, x + w * 0.1f, y + h * 0.8f, Draw.c(0.32f, 0.20f, 0.42f))
                Draw.triangle(x + w, y + h * 0.2f, x + w * 0.7f, y + h * 0.35f, x + w * 0.9f, y + h * 0.8f, Draw.c(0.32f, 0.20f, 0.42f))
            }

            "zombie" -> {
                Draw.rect(x + 4f, y + 4f, w - 8f, h - 4f, Draw.c(0.36f, 0.55f, 0.34f))
                Draw.rect(x, y + h * 0.35f, 4f, h * 0.35f, Draw.c(0.30f, 0.48f, 0.28f))
                Draw.rect(x + w - 4f, y + h * 0.35f, 4f, h * 0.35f, Draw.c(0.30f, 0.48f, 0.28f))
                Draw.rect(x + 8f, y + 9f, 4f, 4f, Draw.c(0.85f, 0.15f, 0.15f))
                Draw.rect(x + w - 12f, y + 9f, 4f, 4f, Draw.c(0.85f, 0.15f, 0.15f))
            }

            "blood" -> {
                Draw.rectRound(x, y, w, h, 0.5f, Draw.c(0.70f, 0.10f, 0.10f, 0.92f))
                Draw.rect(x + w * 0.28f, y + h * 0.35f, 5f, 5f, Draw.c(0.05f, 0f, 0f))
                Draw.rect(x + w * 0.62f, y + h * 0.35f, 5f, 5f, Draw.c(0.05f, 0f, 0f))
            }

            else -> Draw.rect(x, y, w, h, Draw.c(0.75f, 0.35f, 0.55f))
        }
    }

    // --------------------------------------------------------------- cursor --
    fun drawCursor(mx: Int, my: Int) {
        val texture = textureFor("cursor")
        if (texture != null) {
            // The sprite's tip is its top-left corner, so the pointer sits on it:
            // draw at native size instead of squaring 24x32 into a 24x24 box.
            val w = texture.width().toFloat()
            val h = texture.height().toFloat()
            Draw.texture(
                texture,
                mx.toFloat(), my.toFloat(),
                if (w > 0f) w else 24f, if (h > 0f) h else 32f,
                Draw.shade(1f),
            )
            return
        }
        Draw.triangle(
            mx.toFloat(), my.toFloat(),
            mx.toFloat(), my + 18f,
            mx + 13f, my + 13f,
            Draw.shade(1f),
        )
        Draw.triangle(
            mx.toFloat() + 1f, my.toFloat() + 1f,
            mx.toFloat() + 1f, my + 16f,
            mx + 11f, my + 12f,
            Draw.shade(0f),
        )
    }

    /** Item stack following the cursor while an inventory move is pending. */
    fun drawHeldStack() {
        val stack = S.heldStack ?: return
        val mx = Raylib.GetMouseX().toFloat()
        val my = Raylib.GetMouseY().toFloat()
        drawIcon(stack.id, mx, my, 32f)
        if (stack.count > 1) {
            Draw.textRight(
                stack.count.toString(),
                mx - 12f, my + 10f, 28f,
                Draw.FONT_SMALL, Draw.shade(1f),
            )
        }
    }

    // --------------------------------------------------------------- panels --
    fun panel(x: Float, y: Float, w: Float, h: Float) {
        Draw.rectRound(x, y, w, h, 0.06f, Draw.c(0.10f, 0.11f, 0.14f, 0.96f))
        Draw.rectOutlineRound(x, y, w, h, 0.06f, Draw.c(0.32f, 0.36f, 0.44f))
    }
}
