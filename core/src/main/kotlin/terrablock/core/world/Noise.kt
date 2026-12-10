package terrablock.core.world

import terrablock.core.Cfg
import terrablock.core.S

/** Height field and biome bands. Mirrors `src/world/noise.lua`. */
object Noise {

    private fun fbm(
        tileX: Double,
        seed: Int,
        salt: Double,
        octaves: Int,
        startFreq: Double,
        startAmp: Double,
    ): Double {
        var total = 0.0
        var maxA = 0.0
        var f = startFreq
        var a = startAmp
        for (i in 1..octaves) {
            total += Perlin.noise(tileX * f, seed * 0.137, salt + i * 41.7) * a
            maxA += a
            f *= 2.0
            a *= 0.5
        }
        return total / maxA
    }

    /** Height offset in pixels for a column (grid aligned). */
    fun designedHeight(col: Double, seed: Int): Int {
        val tx = col / Cfg.GRID
        var h = fbm(tx, seed, 0.0, 3, 0.012, 1.0) * 26   // continents
        h += fbm(tx, seed, 7.0, 3, 0.060, 1.0) * 9       // hills
        h += fbm(tx, seed, 19.0, 2, 0.180, 1.0) * 2.5    // roughness
        h -= 10
        return Math.floor(h).toInt() * Cfg.GRID
    }

    fun surfaceY(col: Double, seed: Int): Int = Cfg.SEA + designedHeight(col, seed)

    fun surfaceY(col: Int, seed: Int): Int = surfaceY(col.toDouble(), seed)

    /** One of: desert, forest, snow, swamp, plains. */
    fun biomeAt(col: Double, seed: Int): String {
        val band = Math.floorMod(
            Math.floor((col / Cfg.GRID + seed * 7) / 48).toInt(),
            5,
        )
        val r = S.hash1(Math.floor(col / (Cfg.GRID * 16)).toInt(), seed, 40)
        return when {
            band == 0 || r < 0.18 -> "desert"
            band == 1 || (r > 0.18 && r < 0.32) -> "forest"
            band == 2 -> "snow"
            band == 3 -> "swamp"
            else -> "plains"
        }
    }
}
