package app.shasha.core.qr

/** Error correction level, with the two bits it writes into the format information (ISO/IEC 18004 table 12). */
enum class QrEcc(internal val formatBits: Int) { L(1), M(0), Q(3), H(2) }

/**
 * A QR code (model 2), byte mode, versions 1–10: enough for the casting links (`http://<ip>:<port>/pair?code=…`,
 * about 50 bytes) and up to 213 bytes at level M. Written for Shasha so no QR library is needed.
 *
 * [get] reads a module: `true` is dark. The quiet zone (4 modules) is not included; the drawing adds it.
 */
class QrCode private constructor(val version: Int, val ecc: QrEcc, val mask: Int, private val modules: Array<BooleanArray>) {

    val size: Int get() = modules.size

    operator fun get(x: Int, y: Int): Boolean = modules[y][x]

    companion object {
        const val MAX_VERSION = 10

        /** Encodes [text] as UTF-8 in the smallest version that fits; `mask` -1 picks the mask with the lowest penalty. */
        fun encode(text: String, ecc: QrEcc = QrEcc.M, mask: Int = -1): QrCode = encodeBytes(text.encodeToByteArray(), ecc, mask)

        fun encodeBytes(data: ByteArray, ecc: QrEcc = QrEcc.M, mask: Int = -1): QrCode {
            require(mask in -1..7) { "mask must be -1..7" }
            val version = (1..MAX_VERSION).firstOrNull { capacityBytes(it, ecc) >= data.size }
                ?: throw IllegalArgumentException("Too long for a version $MAX_VERSION QR code: ${data.size} bytes")
            val codewords = interleave(version, ecc, dataCodewords(data, version, ecc))
            val base = Matrix(version)
            base.drawFunctionPatterns()
            base.placeData(codewords)
            val chosen = if (mask >= 0) mask else (0..7).minBy { m -> base.copy().also { it.applyMask(m); it.drawFormat(ecc, m) }.penalty() }
            base.applyMask(chosen)
            base.drawFormat(ecc, chosen)
            return QrCode(version, ecc, chosen, base.modules)
        }

        /** Bytes of user data that fit in [version] at [ecc] in byte mode. */
        fun capacityBytes(version: Int, ecc: QrEcc): Int {
            val bits = numDataCodewords(version, ecc) * 8 - 4 - countBits(version)
            return bits / 8
        }

        private fun countBits(version: Int) = if (version <= 9) 8 else 16

        // ISO/IEC 18004 table 9, versions 1–10, in QrEcc order L, M, Q, H.
        private val ECC_PER_BLOCK = arrayOf(
            intArrayOf(7, 10, 15, 20, 26, 18, 20, 24, 30, 18),
            intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26),
            intArrayOf(13, 22, 18, 26, 18, 24, 18, 22, 20, 24),
            intArrayOf(17, 28, 22, 16, 22, 28, 26, 26, 24, 28),
        )
        private val NUM_BLOCKS = arrayOf(
            intArrayOf(1, 1, 1, 1, 1, 2, 2, 2, 2, 4),
            intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5),
            intArrayOf(1, 1, 2, 2, 4, 4, 6, 6, 8, 8),
            intArrayOf(1, 1, 2, 4, 4, 4, 5, 6, 8, 8),
        )

        internal fun eccPerBlock(version: Int, ecc: QrEcc) = ECC_PER_BLOCK[ecc.ordinal][version - 1]
        internal fun numBlocks(version: Int, ecc: QrEcc) = NUM_BLOCKS[ecc.ordinal][version - 1]

        /** Modules left for data and error correction once the function patterns are drawn. */
        internal fun rawDataModules(version: Int): Int {
            var result = (16 * version + 128) * version + 64
            if (version >= 2) {
                val align = version / 7 + 2
                result -= (25 * align - 10) * align - 55
                if (version >= 7) result -= 36
            }
            return result
        }

        internal fun numDataCodewords(version: Int, ecc: QrEcc) =
            rawDataModules(version) / 8 - eccPerBlock(version, ecc) * numBlocks(version, ecc)

        /** Mode, count, data, terminator and padding, as data codewords. */
        internal fun dataCodewords(data: ByteArray, version: Int, ecc: QrEcc): ByteArray {
            val capacity = numDataCodewords(version, ecc) * 8
            val bits = BitBuffer()
            bits.append(0b0100, 4)
            bits.append(data.size, countBits(version))
            data.forEach { bits.append(it.toInt() and 0xFF, 8) }
            bits.append(0, minOf(4, capacity - bits.size))
            bits.append(0, (8 - bits.size % 8) % 8)
            var pad = 0xEC
            while (bits.size < capacity) { bits.append(pad, 8); pad = pad xor 0xEC xor 0x11 }
            return bits.toBytes()
        }

        /** Splits the data into blocks, adds Reed–Solomon codewords and interleaves them (ISO/IEC 18004 §7.6). */
        internal fun interleave(version: Int, ecc: QrEcc, data: ByteArray): ByteArray {
            val blocks = numBlocks(version, ecc)
            val eccLen = eccPerBlock(version, ecc)
            val raw = rawDataModules(version) / 8
            val shortBlocks = blocks - raw % blocks
            val shortLen = raw / blocks
            val divisor = ReedSolomon.divisor(eccLen)
            val all = ArrayList<ByteArray>(blocks)
            var k = 0
            for (i in 0 until blocks) {
                val len = shortLen - eccLen + if (i < shortBlocks) 0 else 1
                val dat = data.copyOfRange(k, k + len)
                k += len
                all += dat + ReedSolomon.remainder(dat, divisor)
            }
            val out = ByteArray(raw)
            var n = 0
            for (i in 0..shortLen) {
                for ((j, block) in all.withIndex()) {
                    // Short blocks have one data codeword fewer: skip the gap they leave.
                    val index = if (j < shortBlocks && i >= shortLen - eccLen) i - 1 else i
                    if (j < shortBlocks && i == shortLen - eccLen) continue
                    if (index < block.size) out[n++] = block[index]
                }
            }
            check(n == raw)
            return out
        }

        /** Positions of the alignment pattern centres on each axis. */
        internal fun alignmentPositions(version: Int): IntArray {
            if (version == 1) return IntArray(0)
            val count = version / 7 + 2
            val size = version * 4 + 17
            val step = (version * 4 + count * 2 + 1) / (count * 2 - 2) * 2
            val result = IntArray(count)
            result[0] = 6
            var pos = size - 7
            for (i in count - 1 downTo 1) { result[i] = pos; pos -= step }
            return result
        }

        /** 15 format bits for [ecc] and [mask], BCH-protected and masked with 0x5412. */
        internal fun formatBits(ecc: QrEcc, mask: Int): Int {
            val data = ecc.formatBits shl 3 or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            return (data shl 10 or rem) xor 0x5412
        }

        /** 18 version bits (versions 7 and up). */
        internal fun versionBits(version: Int): Int {
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            return version shl 12 or rem
        }

        internal fun maskBit(mask: Int, x: Int, y: Int): Boolean = when (mask) {
            0 -> (x + y) % 2 == 0
            1 -> y % 2 == 0
            2 -> x % 3 == 0
            3 -> (x + y) % 3 == 0
            4 -> (x / 3 + y / 2) % 2 == 0
            5 -> x * y % 2 + x * y % 3 == 0
            6 -> (x * y % 2 + x * y % 3) % 2 == 0
            else -> ((x + y) % 2 + x * y % 3) % 2 == 0
        }

        /** Which modules belong to function patterns in [version] (for tests and the data walk). */
        internal fun functionMap(version: Int): Array<BooleanArray> = Matrix(version).apply { drawFunctionPatterns() }.function
    }

    /** The grid while it is being built. */
    private class Matrix(val version: Int) {
        val size = version * 4 + 17
        var modules = Array(size) { BooleanArray(size) }
        var function = Array(size) { BooleanArray(size) }

        fun copy(): Matrix = Matrix(version).also { c ->
            c.modules = Array(size) { modules[it].copyOf() }
            c.function = function
        }

        private fun set(x: Int, y: Int, dark: Boolean) { modules[y][x] = dark; function[y][x] = true }

        fun drawFunctionPatterns() {
            for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
            finder(3, 3); finder(size - 4, 3); finder(3, size - 4)
            val align = alignmentPositions(version)
            val last = align.size - 1
            for (i in align.indices) for (j in align.indices) {
                if ((i == 0 && j == 0) || (i == 0 && j == last) || (i == last && j == 0)) continue
                alignment(align[i], align[j])
            }
            drawFormat(QrEcc.L, 0) // reserves the area; the real bits are drawn after masking
            if (version >= 7) {
                val bits = versionBits(version)
                for (i in 0 until 18) {
                    val dark = (bits ushr i) and 1 != 0
                    val a = size - 11 + i % 3
                    val b = i / 3
                    set(a, b, dark); set(b, a, dark)
                }
            }
        }

        private fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                if (x !in 0 until size || y !in 0 until size) continue
                val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                set(x, y, d != 2 && d != 4)
            }
        }

        private fun alignment(cx: Int, cy: Int) {
            for (dy in -2..2) for (dx in -2..2) set(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
        }

        fun drawFormat(ecc: QrEcc, mask: Int) {
            val bits = formatBits(ecc, mask)
            fun bit(i: Int) = (bits ushr i) and 1 != 0
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6)); set(8, 8, bit(7)); set(7, 8, bit(8))
            for (i in 9..14) set(14 - i, 8, bit(i))
            for (i in 0..7) set(size - 1 - i, 8, bit(i))
            for (i in 8..14) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true) // the dark module
        }

        /** Places the codewords in the two-column zigzag, right to left, skipping the vertical timing column. */
        fun placeData(data: ByteArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) for (j in 0..1) {
                    val x = right - j
                    val upward = (right + 1) and 2 == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!function[y][x] && i < data.size * 8) {
                        modules[y][x] = (data[i ushr 3].toInt() ushr (7 - (i and 7))) and 1 != 0
                        i++
                    }
                }
                right -= 2
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                if (!function[y][x] && maskBit(mask, x, y)) modules[y][x] = !modules[y][x]
            }
        }

        /** ISO/IEC 18004 §7.8.3 penalty rules N1–N4. */
        fun penalty(): Int {
            var score = 0
            for (line in 0 until size) {
                score += runPenalty { modules[line][it] }
                score += runPenalty { modules[it][line] }
                score += finderLikePenalty { modules[line][it] }
                score += finderLikePenalty { modules[it][line] }
            }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = modules[y][x]
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) score += 3
            }
            val dark = modules.sumOf { row -> row.count { it } }
            val total = size * size
            score += kotlin.math.abs(dark * 20 - total * 10) / total * 10
            return score
        }

        private inline fun runPenalty(at: (Int) -> Boolean): Int {
            var score = 0
            var run = 1
            for (i in 1 until size) {
                if (at(i) == at(i - 1)) run++ else { if (run >= 5) score += run - 2; run = 1 }
            }
            if (run >= 5) score += run - 2
            return score
        }

        private inline fun finderLikePenalty(at: (Int) -> Boolean): Int {
            var score = 0
            val pattern = booleanArrayOf(true, false, true, true, true, false, true)
            for (i in 0..size - 7) {
                if ((0 until 7).all { at(i + it) == pattern[it] }) {
                    val before = i >= 4 && (1..4).none { at(i - it) }
                    val after = i + 11 <= size && (7 until 11).none { at(i + it) }
                    if (before || after) score += 40
                }
            }
            return score
        }
    }
}

/** GF(256) arithmetic and Reed–Solomon codewords for QR (polynomial 0x11D, generator roots 2^0…2^(n−1)). */
internal object ReedSolomon {
    fun multiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    fun divisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in 0 until degree) {
                result[j] = multiply(result[j], root)
                if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
            }
            root = multiply(root, 0x02)
        }
        return result
    }

    fun remainder(data: ByteArray, divisor: IntArray): ByteArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor result[0]
            System.arraycopy(result, 1, result, 0, result.size - 1)
            result[result.size - 1] = 0
            for (i in result.indices) result[i] = result[i] xor multiply(divisor[i], factor)
        }
        return ByteArray(result.size) { result[it].toByte() }
    }
}

private class BitBuffer {
    private val bits = ArrayList<Boolean>()
    val size: Int get() = bits.size

    fun append(value: Int, length: Int) {
        for (i in length - 1 downTo 0) bits += (value ushr i) and 1 != 0
    }

    fun toBytes(): ByteArray = ByteArray(bits.size / 8) { i ->
        var b = 0
        for (j in 0 until 8) if (bits[i * 8 + j]) b = b or (0x80 ushr j)
        b.toByte()
    }
}
