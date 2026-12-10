package terrablock.core.world

/**
 * Improved Perlin noise, ported line-for-line from `perlin.lua` so that a given
 * world seed produces the same terrain as the original game.
 */
object Perlin {

    private val permutation = intArrayOf(
        151, 160, 137, 91, 90, 15,
        131, 13, 201, 95, 96, 53, 194, 233, 7, 225, 140, 36, 103, 30, 69, 142, 8, 99, 37, 240, 21, 10, 23,
        190, 6, 148, 247, 120, 234, 75, 0, 26, 197, 62, 94, 252, 219, 203, 117, 35, 11, 32, 57, 177, 33,
        88, 237, 149, 56, 87, 174, 20, 125, 136, 171, 168, 68, 175, 74, 165, 71, 134, 139, 48, 27, 166,
        77, 146, 158, 231, 83, 111, 229, 122, 60, 211, 133, 230, 220, 105, 92, 41, 55, 46, 245, 40, 244,
        102, 143, 54, 65, 25, 63, 161, 1, 216, 80, 73, 209, 76, 132, 187, 208, 89, 18, 169, 200, 196,
        135, 130, 116, 188, 159, 86, 164, 100, 109, 198, 173, 186, 3, 64, 52, 217, 226, 250, 124, 123,
        5, 202, 38, 147, 118, 126, 255, 82, 85, 212, 207, 206, 59, 227, 47, 16, 58, 17, 182, 189, 28, 42,
        223, 183, 170, 213, 119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155, 167, 43, 172, 9,
        129, 22, 39, 253, 19, 98, 108, 110, 79, 113, 224, 232, 178, 185, 112, 104, 218, 246, 97, 228,
        251, 34, 242, 193, 238, 210, 144, 12, 191, 179, 162, 241, 81, 51, 145, 235, 249, 14, 239, 107,
        49, 192, 214, 31, 181, 199, 106, 157, 184, 84, 204, 176, 115, 121, 50, 45, 127, 4, 150, 254,
        138, 236, 205, 93, 222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66, 215, 61, 156, 180,
    )

    /** Permutation table, doubled to 512 entries like the original. */
    private val p = IntArray(512).also { table ->
        for (i in 0..255) {
            table[i] = permutation[i]
            table[i + 256] = permutation[i]
        }
    }

    private fun fade(t: Double): Double = t * t * t * (t * (t * 6 - 15) + 10)

    private fun lerp(t: Double, a: Double, b: Double): Double = a + t * (b - a)

    private fun grad(hash: Int, x: Double, y: Double, z: Double): Double =
        when (hash and 15) {
            0x0 -> x + y
            0x1 -> -x + y
            0x2 -> x - y
            0x3 -> -x - y
            0x4 -> x + z
            0x5 -> -x + z
            0x6 -> x - z
            0x7 -> -x - z
            0x8 -> y + z
            0x9 -> -y + z
            0xA -> y - z
            0xB -> -y - z
            0xC -> y + x
            0xD -> -y + z
            0xE -> y - x
            else -> -y - z
        }

    /** Returns noise in `[-1, 1]`. */
    fun noise(xIn: Double, yIn: Double = 0.0, zIn: Double = 0.0): Double {
        val xi = (Math.floor(xIn).toInt()) and 255
        val yi = (Math.floor(yIn).toInt()) and 255
        val zi = (Math.floor(zIn).toInt()) and 255

        val x = xIn - Math.floor(xIn)
        val y = yIn - Math.floor(yIn)
        val z = zIn - Math.floor(zIn)

        val u = fade(x)
        val v = fade(y)
        val w = fade(z)

        val a = p[xi] + yi
        val aa = p[a] + zi
        val ab = p[a + 1] + zi
        val aaa = p[aa]
        val aba = p[ab]
        val aab = p[aa + 1]
        val abb = p[ab + 1]

        val b = p[xi + 1] + yi
        val ba = p[b] + zi
        val bb = p[b + 1] + zi
        val baa = p[ba]
        val bba = p[bb]
        val bab = p[ba + 1]
        val bbb = p[bb + 1]

        return lerp(
            w,
            lerp(
                v,
                lerp(u, grad(aaa, x, y, z), grad(baa, x - 1, y, z)),
                lerp(u, grad(aba, x, y - 1, z), grad(bba, x - 1, y - 1, z)),
            ),
            lerp(
                v,
                lerp(u, grad(aab, x, y, z - 1), grad(bab, x - 1, y, z - 1)),
                lerp(u, grad(abb, x, y - 1, z - 1), grad(bbb, x - 1, y - 1, z - 1)),
            ),
        )
    }
}
