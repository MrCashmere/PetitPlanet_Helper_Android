package com.cashmere.svt.miyoushe

import kotlin.math.abs

object QrEncoder {
    private data class BlockSpec(val count: Int, val dataCodewords: Int)
    private data class VersionSpec(val ecPerBlock: Int, val blocks: List<BlockSpec>)

    private val EC_L = listOf(
        VersionSpec(7, listOf(BlockSpec(1, 19))),
        VersionSpec(10, listOf(BlockSpec(1, 34))),
        VersionSpec(15, listOf(BlockSpec(1, 55))),
        VersionSpec(20, listOf(BlockSpec(1, 80))),
        VersionSpec(26, listOf(BlockSpec(1, 108))),
        VersionSpec(18, listOf(BlockSpec(2, 68))),
        VersionSpec(20, listOf(BlockSpec(2, 78))),
        VersionSpec(24, listOf(BlockSpec(2, 97))),
        VersionSpec(30, listOf(BlockSpec(2, 116))),
        VersionSpec(18, listOf(BlockSpec(2, 68), BlockSpec(2, 69)))
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun rsGenerator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], GF_EXP[i])
            }
            poly = next
        }
        return poly
    }

    private fun rsEncode(data: IntArray, ecLength: Int): IntArray {
        val generator = rsGenerator(ecLength)
        val ecc = IntArray(ecLength)
        for (value in data) {
            val factor = value xor ecc[0]
            System.arraycopy(ecc, 1, ecc, 0, ecLength - 1)
            ecc[ecLength - 1] = 0
            for (i in 0 until ecLength) {
                ecc[i] = ecc[i] xor gfMul(generator[i + 1], factor)
            }
        }
        return ecc
    }

    private fun maskMatches(mask: Int, row: Int, col: Int): Boolean = when (mask) {
        0 -> (row + col) % 2 == 0
        1 -> row % 2 == 0
        2 -> col % 3 == 0
        3 -> (row + col) % 3 == 0
        4 -> ((row / 2) + (col / 3)) % 2 == 0
        5 -> ((row * col) % 2) + ((row * col) % 3) == 0
        6 -> (((row * col) % 2) + ((row * col) % 3)) % 2 == 0
        else -> (((row + col) % 2) + ((row * col) % 3)) % 2 == 0
    }

    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        var version = 0
        for (v in 1..EC_L.size) {
            val capacityBits = dataCodewordsOf(v) * 8
            val countBits = if (v >= 10) 16 else 8
            if (4 + countBits + bytes.size * 8 <= capacityBits) {
                version = v
                break
            }
        }
        require(version > 0) { "二维码内容过长" }

        val capacityCodewords = dataCodewordsOf(version)
        val capacityBits = capacityCodewords * 8
        val bits = ArrayList<Int>(capacityBits)
        putBits(bits, 0b0100, 4)
        putBits(bits, bytes.size, if (version >= 10) 16 else 8)
        for (b in bytes) putBits(bits, b.toInt() and 0xFF, 8)
        repeat(4) { if (bits.size < capacityBits) bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val dataBytes = ArrayList<Int>(capacityCodewords)
        var idx = 0
        while (idx < bits.size) {
            var v = 0
            for (j in 0 until 8) v = (v shl 1) or bits[idx + j]
            dataBytes.add(v)
            idx += 8
        }
        val pads = intArrayOf(0xec, 0x11)
        var padIdx = 0
        while (dataBytes.size < capacityCodewords) {
            dataBytes.add(pads[padIdx % 2])
            padIdx++
        }

        val spec = EC_L[version - 1]
        val dataBlocks = ArrayList<IntArray>()
        val ecBlocks = ArrayList<IntArray>()
        var offset = 0
        for (blockSpec in spec.blocks) {
            repeat(blockSpec.count) {
                val block = IntArray(blockSpec.dataCodewords) { dataBytes[offset + it] }
                offset += blockSpec.dataCodewords
                dataBlocks.add(block)
                ecBlocks.add(rsEncode(block, spec.ecPerBlock))
            }
        }
        val maxData = dataBlocks.maxOf { it.size }
        val finalBytes = ArrayList<Int>(capacityCodewords + ecBlocks.size * spec.ecPerBlock)
        for (i in 0 until maxData) {
            for (block in dataBlocks) {
                if (i < block.size) finalBytes.add(block[i])
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (block in ecBlocks) {
                finalBytes.add(block[i])
            }
        }
        val dataBits = IntArray(finalBytes.size * 8)
        var bitPos = 0
        for (value in finalBytes) {
            for (k in 7 downTo 0) {
                dataBits[bitPos++] = (value ushr k) and 1
            }
        }

        val size = version * 4 + 17
        val matrix = Matrix(version, size)
        matrix.drawFunctionPatterns()
        matrix.drawCodewords(dataBits)
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        for (mask in 0 until 8) {
            matrix.applyMask(mask)
            matrix.drawFormatBits(mask)
            val penalty = matrix.penalty()
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
            }
            matrix.applyMask(mask)
        }
        matrix.applyMask(bestMask)
        matrix.drawFormatBits(bestMask)
        return matrix.modules
    }

    private fun dataCodewordsOf(version: Int): Int =
        EC_L[version - 1].blocks.sumOf { it.count * it.dataCodewords }

    private fun putBits(out: MutableList<Int>, value: Int, length: Int) {
        for (i in length - 1 downTo 0) {
            out.add((value ushr i) and 1)
        }
    }

    fun alignmentPositions(size: Int): IntArray {
        val version = (size - 17) / 4
        if (version == 1) return IntArray(0)
        val num = (version / 7) + 2
        val step = ((version * 4 + num * 2 + 1) / (num * 2 - 2)) * 2
        val result = IntArray(num)
        result[0] = 6
        var pos = size - 7
        for (i in num - 1 downTo 1) {
            result[i] = pos
            pos -= step
        }
        return result
    }

    private class Matrix(private val version: Int, private val size: Int) {
        val modules = Array(size) { BooleanArray(size) }
        private val isFunction = Array(size) { BooleanArray(size) }

        private fun setFunction(x: Int, y: Int, dark: Boolean) {
            modules[y][x] = dark
            isFunction[y][x] = true
        }

        fun drawFunctionPatterns() {
            for (i in 0 until size) {
                setFunction(6, i, i % 2 == 0)
                setFunction(i, 6, i % 2 == 0)
            }
            drawFinder(3, 3)
            drawFinder(size - 4, 3)
            drawFinder(3, size - 4)
            val positions = alignmentPositions(size)
            for (x in positions) {
                for (y in positions) {
                    if ((x == 6 && y == 6) || (x == 6 && y == size - 7) || (x == size - 7 && y == 6)) continue
                    drawAlignment(x, y)
                }
            }
            drawFormatBits(0)
            drawVersionBits()
            setFunction(8, size - 8, true)
        }

        private fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(abs(dx), abs(dy))
                    val x = cx + dx
                    val y = cy + dy
                    if (x in 0 until size && y in 0 until size) {
                        setFunction(x, y, dist != 2 && dist != 4)
                    }
                }
            }
        }

        private fun drawAlignment(cx: Int, cy: Int) {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    setFunction(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
                }
            }
        }

        fun drawCodewords(dataBits: IntArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) {
                    for (j in 0 until 2) {
                        val x = right - j
                        val upward = ((right + 1) and 2) == 0
                        val y = if (upward) size - 1 - vert else vert
                        if (!isFunction[y][x] && i < dataBits.size) {
                            modules[y][x] = dataBits[i++] == 1
                        }
                    }
                }
                right -= 2
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (!isFunction[y][x] && maskMatches(mask, y, x)) {
                        modules[y][x] = !modules[y][x]
                    }
                }
            }
        }

        fun drawFormatBits(mask: Int) {
            val data = (1 shl 3) or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = ((data shl 10) or rem) xor 0x5412
            fun bit(index: Int) = ((bits ushr index) and 1) != 0
            for (i in 0..5) setFunction(8, i, bit(i))
            setFunction(8, 7, bit(6))
            setFunction(8, 8, bit(7))
            setFunction(7, 8, bit(8))
            for (i in 9 until 15) setFunction(14 - i, 8, bit(i))
            for (i in 0 until 8) setFunction(size - 1 - i, 8, bit(i))
            for (i in 8 until 15) setFunction(8, size - 15 + i, bit(i))
            setFunction(8, size - 8, true)
        }

        private fun drawVersionBits() {
            if (version < 7) return
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1f25) }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFunction(a, b, dark)
                setFunction(b, a, dark)
            }
        }

        fun penalty(): Int {
            var score = 0
            for (y in 0 until size) {
                var runColor = modules[y][0]
                var runLen = 1
                for (x in 1 until size) {
                    if (modules[y][x] == runColor) runLen++
                    else {
                        if (runLen >= 5) score += 3 + (runLen - 5)
                        runColor = modules[y][x]
                        runLen = 1
                    }
                }
                if (runLen >= 5) score += 3 + (runLen - 5)
            }
            for (x in 0 until size) {
                var runColor = modules[0][x]
                var runLen = 1
                for (y in 1 until size) {
                    if (modules[y][x] == runColor) runLen++
                    else {
                        if (runLen >= 5) score += 3 + (runLen - 5)
                        runColor = modules[y][x]
                        runLen = 1
                    }
                }
                if (runLen >= 5) score += 3 + (runLen - 5)
            }
            for (y in 0 until size - 1) {
                for (x in 0 until size - 1) {
                    val c = modules[y][x]
                    if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) {
                        score += 3
                    }
                }
            }
            for (y in 0 until size) {
                for (x in 0..size - 7) {
                    if (matchesFinderPattern({ modules[y][it] }, x)) score += 40
                }
            }
            for (x in 0 until size) {
                for (y in 0..size - 7) {
                    if (matchesFinderPattern({ modules[it][x] }, y)) score += 40
                }
            }
            var dark = 0
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (modules[y][x]) dark++
                }
            }
            val percent = (dark * 100) / (size * size)
            score += (abs(percent - 50) / 5) * 10
            return score
        }

        private fun matchesFinderPattern(get: (Int) -> Boolean, start: Int): Boolean {
            if (!(get(start) && !get(start + 1) && get(start + 2) && get(start + 3) && get(start + 4) && !get(start + 5) && get(start + 6))) {
                return false
            }
            var before = true
            for (i in 1..4) if (start - i >= 0 && get(start - i)) before = false
            var after = true
            for (i in 1..4) if (start + 6 + i < size && get(start + 6 + i)) after = false
            return before || after
        }
    }
}
