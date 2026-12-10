package terrablock.core.world

import terrablock.core.Cfg
import terrablock.core.S
import terrablock.core.model.Chunk

/** Deterministic terrain generation for a single chunk. */
object TerrainGen {

    private const val G = Cfg.GRID

    // ------------------------------------------------------------- helpers --
    private fun treeBlocked(x: Int, surfaceY: Int): Boolean {
        for (ox in -3..3) {
            for (oy in 0..6) {
                val b = S.blocks[S.key(x + ox * G, surfaceY - oy * G)]
                if (b != null && b.type == "Log") return true
            }
        }
        return false
    }

    private fun genTree(x: Int, surfaceY: Int, seed: Int, kind: String) {
        if (treeBlocked(x, surfaceY)) return

        var h = 4 + Math.floor(S.hash2(x, surfaceY, seed, 50) * 5).toInt()
        if (kind == "pine") h += 2

        val trunk = if (kind == "birch") "BirchLog" else "Log"
        for (i in 1..h) Chunks.place(x, surfaceY - i * G, trunk, false)
        val top = surfaceY - h * G

        if (kind == "pine") {
            val widths = intArrayOf(3, 2, 2, 1)
            for (layer in 1..4) {
                val w = widths[layer - 1]
                val ly = top - (4 - layer) * G
                for (ox in -w..w) Chunks.place(x + ox * G, ly, "PineLeaves", false)
            }
            Chunks.place(x, top - 4 * G, "PineLeaves", false)
        } else {
            // Oak and birch share a round canopy.
            for (ox in -2..2) {
                for (oy in -2..2) {
                    val dist = Math.abs(ox) + Math.abs(oy)
                    if (dist < 4 && !(Math.abs(ox) == 2 && oy == 2)) {
                        Chunks.place(x + ox * G, top + oy * G, "Leaves", false)
                    }
                }
            }
            Chunks.place(x, top - 3 * G, "Leaves", false)
        }
    }

    private fun genCactus(x: Int, surfaceY: Int, seed: Int) {
        val h = 2 + Math.floor(S.hash2(x, surfaceY, seed, 60) * 3).toInt()
        for (i in 1..h) Chunks.place(x, surfaceY - i * G, "Cactus", false)
    }

    private fun genRuin(cx: Int, surfaceY: Int, seed: Int) {
        val w = 4 + Math.floor(S.hash2(cx, surfaceY, seed, 70) * 3).toInt()
        for (ox in 0..w) {
            Chunks.place(cx + ox * G, surfaceY, "Cobble", false)
            if (ox == 0 || ox == w) {
                for (oy in 1..3) Chunks.place(cx + ox * G, surfaceY - oy * G, "Cobble", false)
            }
        }
        Chunks.place(cx + G, surfaceY - 3 * G, "Cobble", false)
        Chunks.place(cx + (w - 1) * G, surfaceY - 2 * G, "Cobble", false)
        if (S.hash2(cx, surfaceY, seed, 71) > 0.5) {
            Chunks.place(cx + 2 * G, surfaceY - G, "Chest", false)
        }
    }

    // -------------------------------------------------------------- caves --
    private fun genCaveNetwork(
        seed: Int,
        first: Int,
        last: Int,
        getSurfaceY: (Int) -> Int,
    ): HashMap<Long, String> {
        val caves = HashMap<Long, String>()

        fun mark(x: Int, y: Int) {
            caves[S.key(x, y)] = ""
            caves[S.key(x + G, y)] = ""
            caves[S.key(x, y + G)] = ""
        }

        var col = first
        while (col <= last - G) {
            if (S.hash1(col, seed, 80) > 0.4) {
                val sy = getSurfaceY(col)
                var y = sy + G * (6 + Math.floor(S.hash1(col, seed, 81) * 8).toInt())
                var dir = if (S.hash1(col, seed, 82) > 0.5) 1 else -1
                var x = col
                val len = 12 + Math.floor(S.hash1(col, seed, 83) * 22).toInt()
                for (i in 1..len) {
                    mark(x, y)
                    if (i % 7 == 0) {
                        for (ox in -2..2) {
                            for (oy in -1..1) mark(x + ox * G, y + oy * G)
                        }
                        if (S.hash2(x, y, seed, 84) > 0.55) {
                            val ores = arrayOf("Coal", "Copper", "Iron", "Gold", "Redstone", "Crystal")
                            val ore = ores[Math.floor(S.hash2(x, y, seed, 85) * ores.size).toInt()
                                .coerceIn(0, ores.size - 1)]
                            for (ox in -1..1) {
                                for (oy in -1..1) {
                                    if (S.hash2(x + ox, y + oy, seed, 86) > 0.35) {
                                        caves[S.key(x + ox * G, y + oy * G)] = ore
                                    }
                                }
                            }
                        }
                    }
                    val turn = S.hash2(x, y, seed, 87 + i)
                    if (turn < 0.25) y += G else if (turn > 0.75) y -= G
                    if (turn > 0.4 && turn < 0.6) dir = -dir
                    x += dir * G
                    val minY = getSurfaceY(x) + G * 4
                    if (y < minY) y = minY
                }
            }
            col += G * 10
        }
        return caves
    }

    private fun genOreSeams(
        seed: Int,
        first: Int,
        last: Int,
        getSurfaceY: (Int) -> Int,
    ): HashMap<Long, String> {
        val seams = HashMap<Long, String>()
        val table = arrayOf("Coal", "Coal", "Copper", "Iron", "Iron", "Gold", "Redstone", "Crystal")

        var col = first
        while (col <= last - G) {
            val sy = getSurfaceY(col)
            for (layer in 1..4) {
                if (S.hash1(col + layer, seed, 90 + layer) > 0.35) {
                    val depth = sy + G * (5 + layer * 4 +
                        Math.floor(S.hash1(col, seed, 91) * 3).toInt())
                    val ores = table[(layer + Math.floor(S.hash1(col, seed, 92) * 3).toInt())
                        .coerceIn(0, table.size - 1)]
                    val len = 3 + Math.floor(S.hash1(col, seed, 93) * 5).toInt()
                    for (i in 0..len) {
                        seams[S.key(col + i * G, depth)] = ores
                        if (S.hash1(col + i, seed, 94) > 0.5) {
                            seams[S.key(col + i * G, depth + G)] = ores
                        }
                    }
                }
            }
            col += G * 8
        }
        return seams
    }

    // -------------------------------------------------------------- entry --
    /** Fills [chunk] with terrain; called while the chunk is `S.activeChunk`. */
    fun generateChunkData(chunk: Chunk) {
        S.generatingChunk = true
        try {
            val seed = S.currentSeed
            val first = chunk.firstX
            val last = chunk.lastX
            val getSurfaceY: (Int) -> Int = { col -> Noise.surfaceY(col, seed) }

            val caves = genCaveNetwork(seed, first, last, getSurfaceY)
            val seams = genOreSeams(seed, first, last, getSurfaceY)

            var col = first
            while (col <= last - G) {
                val sy = getSurfaceY(col)
                val biome = Noise.biomeAt(col.toDouble(), seed)
                val moist = S.hash1(col, seed, 100)
                val isPond = (biome == "swamp" || biome == "plains") && moist > 0.78 &&
                    S.hash1(col, seed, 101) > 0.7
                val isLake = biome == "swamp" && moist > 0.85

                var y = sy
                while (y <= sy + G * 32) {
                    val depth = (y - sy) / G.toDouble()
                    var btype = "Stone"

                    if (depth < 1) {
                        btype = when (biome) {
                            "desert" -> "Sand"
                            "snow" -> "Snow"
                            else -> "Grass"
                        }
                    } else if (depth < 3) {
                        btype = if (biome == "desert") "Sand" else "Dirt"
                    } else if (depth < 5 && biome == "desert") {
                        btype = "Sandstone"
                    } else if (depth > 18) {
                        btype = "DeepStone"
                    }

                    if (isPond && depth >= 1 && depth <= 3 && S.hash2(col, y, seed, 102) > 0.6) {
                        btype = "Clay"
                    }

                    val sk = S.key(col, y)
                    seams[sk]?.let { btype = it }

                    if (caves.containsKey(sk) && depth > 3) {
                        val oreMark = caves[sk]
                        Chunks.place(col, y, "CaveBlock", true)
                        if (!oreMark.isNullOrEmpty()) Chunks.place(col, y, oreMark, false)
                    } else {
                        Chunks.place(col, y, btype, false)
                        if (depth >= 1) {
                            Chunks.place(col, y, if (depth > 14) "DeepStone" else "Stone", true)
                        }
                    }
                    y += G
                }

                if (isPond || isLake) {
                    val depthW = if (isLake) 5 else 3
                    var wy = sy
                    while (wy <= sy + G * depthW) {
                        Chunks.place(col, wy, if (biome == "snow") "Ice" else "Water", false)
                        wy += G
                    }
                }

                if (!isPond && !isLake) {
                    val r = S.hash1(col, seed, 110)
                    // Space trees out so canopies do not merge.
                    val space = S.hash1(Math.floorDiv(col, G * 3), seed, 111) > 0.55
                    when {
                        biome == "desert" && r > 0.88 -> genCactus(col, sy, seed)
                        biome == "forest" && r > 0.80 && space -> {
                            // 45% pine, 30% birch, 25% oak
                            val roll = S.hash1(col, seed, 112)
                            val kind = when {
                                roll < 0.45 -> "pine"
                                roll < 0.75 -> "birch"
                                else -> "oak"
                            }
                            genTree(col, sy, seed, kind)
                        }
                        biome == "plains" && r > 0.90 && space -> genTree(col, sy, seed, "oak")
                        biome == "snow" && r > 0.86 && space -> genTree(col, sy, seed, "pine")
                        biome == "swamp" && r > 0.87 && space -> {
                            genTree(col, sy, seed, "oak")
                            if (S.hash1(col, seed, 113) > 0.6) {
                                Chunks.place(col + G, sy - G, "Mushroom", false)
                            }
                        }
                    }
                    if (biome != "desert" && S.hash1(col, seed, 114) > 0.93) {
                        Chunks.place(col, sy - G, "Mushroom", false)
                    }
                    if (S.hash1(Math.floorDiv(col, G * 20), seed, 115) > 0.92 &&
                        Math.floorMod(col, G * 20) < G
                    ) {
                        genRuin(col, sy, seed)
                    }
                }
                col += G
            }
        } finally {
            S.generatingChunk = false
        }
    }
}
