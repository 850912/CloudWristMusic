package com.cloudwrist.music.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor

/**
 * Self-contained ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level M, Versions 1..10).
 * Keeps offline builds dependency-free and produces crisp bitmaps for round Wear OS displays.
 */
internal object QrCodeBitmap {
    // Version 1..10 (index = version), ECC Level M parameters:
    // totalCodewords, ecCodewordsPerBlock, group1Blocks, group1Data, group2Blocks, group2Data
    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int = 0,
        val g2Data: Int = 0,
    ) {
        val dataCapacityBytes: Int get() = g1Blocks * g1Data + g2Blocks * g2Data
        val size: Int get() = 17 + version * 4
    }

    private val SPECS_M = listOf(
        VersionSpec(1, 26, 10, 1, 16),
        VersionSpec(2, 44, 16, 1, 28),
        VersionSpec(3, 70, 26, 1, 44),
        VersionSpec(4, 100, 18, 2, 32),
        VersionSpec(5, 134, 24, 2, 43),
        VersionSpec(6, 172, 16, 4, 27),
        VersionSpec(7, 196, 18, 4, 31),
        VersionSpec(8, 242, 22, 2, 38, 2, 39),
        VersionSpec(9, 292, 22, 3, 36, 2, 37),
        VersionSpec(10, 346, 26, 4, 43, 1, 44),
    )

    private val ALIGNMENT_POSITIONS = arrayOf(
        intArrayOf(),
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50),
    )

    // Precomputed 15-bit BCH format strings for ECC Level M (00) + mask 0..7, XORed with 0x5412.
    private val FORMAT_BITS_M = intArrayOf(
        0x5412, 0x5125, 0x5E7C, 0x5B4B, 0x45F9, 0x40CE, 0x4F97, 0x4AA0,
    )

    // Precomputed 18-bit version info bits for versions 7..10.
    private val VERSION_BITS = mapOf(
        7 to 0x07C94,
        8 to 0x085BC,
        9 to 0x09A99,
        10 to 0x0A4D3,
    )

    fun encode(text: String, quietZone: Int = 4, targetPx: Int = 0): Bitmap? {
        val payload = text.toByteArray(Charsets.UTF_8)
        val spec = SPECS_M.firstOrNull { payload.size <= it.dataCapacityBytes - (if (it.version <= 9) 2 else 3) }
            ?: return null
        val dataCodewords = buildDataCodewords(payload, spec)
        val finalBytes = interleaveWithEcc(dataCodewords, spec)
        val matrix = buildMatrix(spec, finalBytes)
        val dim = spec.size + quietZone * 2
        val cell = if (targetPx > dim) (targetPx / dim).coerceAtLeast(1) else 1
        val outDim = dim * cell
        val pixels = IntArray(outDim * outDim) { AndroidColor.WHITE }
        for (y in 0 until spec.size) {
            val baseY = (y + quietZone) * cell
            for (x in 0 until spec.size) {
                if (!matrix[y][x]) continue
                val baseX = (x + quietZone) * cell
                for (dy in 0 until cell) {
                    val rowStart = (baseY + dy) * outDim + baseX
                    for (dx in 0 until cell) {
                        pixels[rowStart + dx] = AndroidColor.BLACK
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, outDim, outDim, Bitmap.Config.ARGB_8888)
    }

    private fun buildDataCodewords(payload: ByteArray, spec: VersionSpec): IntArray {
        val bits = ArrayList<Int>(spec.dataCapacityBytes * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        // Mode indicator: Byte (0100)
        appendBits(0b0100, 4)
        // Character count indicator: 8 bits for v1..9, 16 bits for v10+
        appendBits(payload.size, if (spec.version <= 9) 8 else 16)
        for (b in payload) appendBits(b.toInt() and 0xFF, 8)
        val totalBits = spec.dataCapacityBytes * 8
        val terminator = minOf(4, totalBits - bits.size)
        repeat(terminator) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        val result = IntArray(spec.dataCapacityBytes)
        var byteIndex = 0
        var i = 0
        while (i < bits.size && byteIndex < result.size) {
            var v = 0
            for (b in 0 until 8) v = (v shl 1) or bits[i + b]
            result[byteIndex++] = v
            i += 8
        }
        val pad = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (byteIndex < result.size) {
            result[byteIndex++] = pad[padIdx and 1]
            padIdx++
        }
        return result
    }

    private fun interleaveWithEcc(data: IntArray, spec: VersionSpec): IntArray {
        val blocks = ArrayList<IntArray>(spec.g1Blocks + spec.g2Blocks)
        val ecs = ArrayList<IntArray>(spec.g1Blocks + spec.g2Blocks)
        var offset = 0
        repeat(spec.g1Blocks) {
            val slice = data.copyOfRange(offset, offset + spec.g1Data)
            offset += spec.g1Data
            blocks.add(slice)
            ecs.add(reedSolomon(slice, spec.ecPerBlock))
        }
        repeat(spec.g2Blocks) {
            val slice = data.copyOfRange(offset, offset + spec.g2Data)
            offset += spec.g2Data
            blocks.add(slice)
            ecs.add(reedSolomon(slice, spec.ecPerBlock))
        }
        val output = IntArray(spec.totalCodewords)
        var out = 0
        val maxDataLen = maxOf(spec.g1Data, spec.g2Data)
        for (col in 0 until maxDataLen) {
            for (block in blocks) {
                if (col < block.size) output[out++] = block[col]
            }
        }
        for (col in 0 until spec.ecPerBlock) {
            for (ec in ecs) output[out++] = ec[col]
        }
        return output
    }

    private fun reedSolomon(data: IntArray, ecCount: Int): IntArray {
        val gen = rsGenerator(ecCount)
        val rem = IntArray(ecCount)
        for (byte in data) {
            val factor = byte xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (i in 0 until ecCount) {
                rem[i] = rem[i] xor gfMul(gen[i], factor)
            }
        }
        return rem
    }

    private fun rsGenerator(degree: Int): IntArray {
        val poly = IntArray(degree + 1)
        poly[0] = 1
        var root = 1
        for (k in 0 until degree) {
            for (i in k + 1 downTo 1) {
                poly[i] = poly[i] xor gfMul(poly[i - 1], root)
            }
            root = gfMul(root, 2)
        }
        return poly.copyOfRange(1, degree + 1)
    }

    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var res = 0
        while (y > 0) {
            if ((y and 1) != 0) res = res xor x
            val hi = x and 0x80
            x = (x shl 1) and 0xFF
            if (hi != 0) x = x xor 0x1D
            y = y ushr 1
        }
        return res
    }

    private fun buildMatrix(spec: VersionSpec, codewords: IntArray): Array<BooleanArray> {
        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val isFunction = Array(n) { BooleanArray(n) }

        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until n && y in 0 until n) {
                modules[y][x] = dark
                isFunction[y][x] = true
            }
        }

        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunc(cx + dx, cy + dy, dist != 2 && dist != 4)
                }
            }
        }

        fun drawAlignment(cx: Int, cy: Int) {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunc(cx + dx, cy + dy, dist != 1)
                }
            }
        }

        // Timing patterns
        for (i in 0 until n) {
            setFunc(6, i, i % 2 == 0)
            setFunc(i, 6, i % 2 == 0)
        }
        // Finder patterns
        drawFinder(3, 3)
        drawFinder(n - 4, 3)
        drawFinder(3, n - 4)
        // Alignment patterns
        val align = ALIGNMENT_POSITIONS[spec.version]
        for (ay in align) {
            for (ax in align) {
                val topLeft = ax == 6 && ay == 6
                val topRight = ax == align.last() && ay == 6
                val bottomLeft = ax == 6 && ay == align.last()
                if (!topLeft && !topRight && !bottomLeft) drawAlignment(ax, ay)
            }
        }
        // Dark module & reserve format info areas
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false)
                setFunc(i, 8, false)
            }
        }
        for (i in 0..7) {
            setFunc(n - 1 - i, 8, false)
            setFunc(8, n - 1 - i, false)
        }
        setFunc(8, n - 8, true)

        // Version info (v7+)
        VERSION_BITS[spec.version]?.let { bits ->
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                val a = n - 11 + (i % 3)
                val b = i / 3
                setFunc(a, b, dark)
                setFunc(b, a, dark)
            }
        }

        // Place data bits in zigzag columns
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var right = n - 1
        var upward = true
        while (right >= 1) {
            if (right == 6) right--
            for (step in 0 until n) {
                val y = if (upward) n - 1 - step else step
                for (dx in 0..1) {
                    val x = right - dx
                    if (!isFunction[y][x]) {
                        val dark = if (bitIdx < totalBits) {
                            ((codewords[bitIdx ushr 3] ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else false
                        modules[y][x] = dark
                        bitIdx++
                    }
                }
            }
            upward = !upward
            right -= 2
        }

        // Evaluate masks 0..7 and pick lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix = modules
        for (mask in 0..7) {
            val candidate = Array(n) { y ->
                BooleanArray(n) { x ->
                    val bit = modules[y][x]
                    if (isFunction[y][x]) bit else bit xor maskBit(mask, x, y)
                }
            }
            applyFormatBits(candidate, FORMAT_BITS_M[mask])
            val penalty = penaltyScore(candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestMatrix = candidate
            }
        }
        applyFormatBits(bestMatrix, FORMAT_BITS_M[bestMask])
        return bestMatrix
    }

    private fun maskBit(mask: Int, x: Int, y: Int): Boolean = when (mask) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> ((y / 2) + (x / 3)) % 2 == 0
        5 -> ((x * y) % 2) + ((x * y) % 3) == 0
        6 -> (((x * y) % 2) + ((x * y) % 3)) % 2 == 0
        else -> (((x + y) % 2) + ((x * y) % 3)) % 2 == 0
    }

    private fun applyFormatBits(matrix: Array<BooleanArray>, bits: Int) {
        val n = matrix.size
        // Top-left format copy: bit 14 (MSB) at (x=0, y=8) -> bit 0 (LSB) at (x=8, y=0)
        for (i in 0..5) matrix[8][i] = ((bits ushr (14 - i)) and 1) != 0
        matrix[8][7] = ((bits ushr 8) and 1) != 0
        matrix[8][8] = ((bits ushr 7) and 1) != 0
        matrix[7][8] = ((bits ushr 6) and 1) != 0
        for (i in 9..14) matrix[14 - i][8] = ((bits ushr (14 - i)) and 1) != 0

        // Bottom-left vertical & top-right horizontal format copies
        for (i in 0..6) matrix[n - 1 - i][8] = ((bits ushr (14 - i)) and 1) != 0
        for (i in 7..14) matrix[8][n - 15 + i] = ((bits ushr (14 - i)) and 1) != 0
        matrix[n - 8][8] = true
    }

    private fun penaltyScore(m: Array<BooleanArray>): Int {
        val n = m.size
        var score = 0
        // Adjacent modules in row/col
        for (y in 0 until n) {
            var run = 1
            for (x in 1 until n) {
                if (m[y][x] == m[y][x - 1]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else run = 1
            }
        }
        for (x in 0 until n) {
            var run = 1
            for (y in 1 until n) {
                if (m[y][x] == m[y - 1][x]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else run = 1
            }
        }
        // 2x2 blocks
        for (y in 0 until n - 1) {
            for (x in 0 until n - 1) {
                val c = m[y][x]
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) score += 3
            }
        }
        return score
    }
}
