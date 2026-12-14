package app.shasha.core.qr

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QrCodeTest {

    @Test
    fun `reed solomon matches the HELLO WORLD 1-M example`() {
        // Data and error correction codewords from the worked example in ISO/IEC 18004 annex I (and thonky.com).
        val data = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17).map { it.toByte() }.toByteArray()
        val ecc = ReedSolomon.remainder(data, ReedSolomon.divisor(10)).map { it.toInt() and 0xFF }
        assertEquals(listOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23), ecc)
    }

    @Test
    fun `format and version bits match the standard tables`() {
        assertEquals(0b111011111000100, QrCode.formatBits(QrEcc.L, 0))
        assertEquals(0b101010000010010, QrCode.formatBits(QrEcc.M, 0))
        assertEquals(0b011010101011111, QrCode.formatBits(QrEcc.Q, 0))
        assertEquals(0b001011010001001, QrCode.formatBits(QrEcc.H, 0))
        assertEquals(0b000111110010010100, QrCode.versionBits(7))
        assertEquals(0b001010010011010011, QrCode.versionBits(10))
    }

    @Test
    fun `capacities match the standard for byte mode`() {
        // ISO/IEC 18004 table 7, byte mode.
        assertEquals(14, QrCode.capacityBytes(1, QrEcc.M))
        assertEquals(17, QrCode.capacityBytes(1, QrEcc.L))
        assertEquals(7, QrCode.capacityBytes(1, QrEcc.H))
        assertEquals(62, QrCode.capacityBytes(4, QrEcc.M))
        assertEquals(122, QrCode.capacityBytes(7, QrEcc.M))
        assertEquals(213, QrCode.capacityBytes(10, QrEcc.M))
        assertEquals(119, QrCode.capacityBytes(10, QrEcc.H))
    }

    @Test
    fun `alignment patterns sit where the standard puts them`() {
        assertArrayEquals(intArrayOf(), QrCode.alignmentPositions(1))
        assertArrayEquals(intArrayOf(6, 18), QrCode.alignmentPositions(2))
        assertArrayEquals(intArrayOf(6, 34), QrCode.alignmentPositions(6))
        assertArrayEquals(intArrayOf(6, 22, 38), QrCode.alignmentPositions(7))
        assertArrayEquals(intArrayOf(6, 28, 50), QrCode.alignmentPositions(10))
    }

    @Test
    fun `function modules leave exactly the raw data modules free`() {
        for (v in 1..QrCode.MAX_VERSION) {
            val free = QrCode.functionMap(v).sumOf { row -> row.count { !it } }
            assertEquals(QrCode.rawDataModules(v), free, "version $v")
        }
    }

    @Test
    fun `pairing link picks a small version and reads back`() {
        val url = "http://192.168.100.200:8571/pair?code=K7Q2M9XW4T"
        val qr = QrCode.encode(url)
        assertEquals(4, qr.version)
        assertEquals(33, qr.size)
        assertEquals(url, QrTestDecoder.decode(qr))
    }

    @Test
    fun `every version, level and mask reads back`() {
        for (ecc in QrEcc.entries) for (v in 1..QrCode.MAX_VERSION) {
            val len = QrCode.capacityBytes(v, ecc)
            val text = buildString { for (i in 0 until len) append('a' + (i * 7 + v) % 26) }
            for (mask in 0..7) {
                val qr = QrCode.encode(text, ecc, mask)
                assertEquals(v, qr.version, "$ecc v$v")
                assertEquals(text, QrTestDecoder.decode(qr), "$ecc v$v mask $mask")
            }
        }
    }

    @Test
    fun `utf-8 text reads back`() {
        val text = "شاشة · Shasha"
        assertEquals(text, QrTestDecoder.decode(QrCode.encode(text, QrEcc.H)))
    }

    @Test
    fun `finder patterns are in three corners`() {
        val qr = QrCode.encode("x")
        val n = qr.size
        for ((ox, oy) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
            for (i in 0 until 7) {
                assertTrue(qr[ox + i, oy] && qr[ox + i, oy + 6] && qr[ox, oy + i] && qr[ox + 6, oy + i])
            }
            assertTrue(qr[ox + 3, oy + 3])
        }
    }

    @Test
    fun `too long text is refused`() {
        assertThrows<IllegalArgumentException> { QrCode.encode("x".repeat(QrCode.capacityBytes(10, QrEcc.M) + 1)) }
    }
}

/**
 * Reads a [QrCode] back the way a scanner does after locating it: format bits (with their BCH check), unmask,
 * zigzag, de-interleave, check every block's Reed–Solomon codewords, then parse the byte-mode segment.
 */
private object QrTestDecoder {
    fun decode(qr: QrCode): String {
        val n = qr.size
        val version = (n - 17) / 4
        // Format bits, first copy, in the order the encoder writes them.
        var format = 0
        val positions = buildList {
            for (i in 0..5) add(8 to i)
            add(8 to 7); add(8 to 8); add(7 to 8)
            for (i in 9..14) add((14 - i) to 8)
        }
        positions.forEachIndexed { i, (x, y) -> if (qr[x, y]) format = format or (1 shl i) }
        val (ecc, mask) = QrEcc.entries.flatMap { e -> (0..7).map { e to it } }.single { (e, m) -> QrCode.formatBits(e, m) == format }
        assertEquals(qr.ecc, ecc)
        assertEquals(qr.mask, mask)

        val function = QrCode.functionMap(version)
        val bits = ArrayList<Boolean>()
        var right = n - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until n) for (j in 0..1) {
                val x = right - j
                val y = if ((right + 1) and 2 == 0) n - 1 - vert else vert
                if (!function[y][x]) bits += qr[x, y] xor QrCode.maskBit(mask, x, y)
            }
            right -= 2
        }
        val raw = QrCode.rawDataModules(version) / 8
        val codewords = IntArray(raw) { i -> (0 until 8).fold(0) { acc, b -> acc shl 1 or if (bits[i * 8 + b]) 1 else 0 } }

        // De-interleave into blocks.
        val blocks = QrCode.numBlocks(version, ecc)
        val eccLen = QrCode.eccPerBlock(version, ecc)
        val shortBlocks = blocks - raw % blocks
        val shortLen = raw / blocks
        val dataLens = IntArray(blocks) { shortLen - eccLen + if (it < shortBlocks) 0 else 1 }
        val dataBlocks = Array(blocks) { IntArray(dataLens[it]) }
        val eccBlocks = Array(blocks) { IntArray(eccLen) }
        var k = 0
        for (i in 0 until dataLens.max()) for (b in 0 until blocks) if (i < dataLens[b]) dataBlocks[b][i] = codewords[k++]
        for (i in 0 until eccLen) for (b in 0 until blocks) eccBlocks[b][i] = codewords[k++]
        assertEquals(raw, k)
        val divisor = ReedSolomon.divisor(eccLen)
        for (b in 0 until blocks) {
            val expected = ReedSolomon.remainder(ByteArray(dataLens[b]) { dataBlocks[b][it].toByte() }, divisor).map { it.toInt() and 0xFF }
            assertEquals(expected, eccBlocks[b].toList(), "block $b")
        }

        val data = dataBlocks.flatMap { it.toList() }
        val stream = data.flatMap { byte -> (7 downTo 0).map { (byte ushr it) and 1 == 1 } }
        var p = 0
        fun read(len: Int): Int { var v = 0; repeat(len) { v = v shl 1 or if (stream[p++]) 1 else 0 }; return v }
        assertEquals(0b0100, read(4))
        val count = read(if (version <= 9) 8 else 16)
        val bytes = ByteArray(count) { read(8).toByte() }
        return bytes.decodeToString()
    }
}
