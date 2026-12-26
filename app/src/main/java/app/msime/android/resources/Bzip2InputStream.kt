/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import java.io.InputStream
import java.util.zip.ZipException

private const val BLOCK_UNIT = 100_000
private const val MOST_GROUPS = 6
private const val MOST_SELECTORS = 18_002
private const val GROUP_RUN = 50
private const val LONGEST_CODE = 20
private const val BLOCK_MAGIC_HIGH = 0x314159
private const val BLOCK_MAGIC_LOW = 0x265359
private const val END_MAGIC_HIGH = 0x177245
private const val END_MAGIC_LOW = 0x385090
private const val RUN_BEFORE_COUNT = 4

private val crcTable = IntArray(256) { index ->
    var value = index shl 24
    repeat(8) { value = if (value < 0) (value shl 1) xor 0x04C11DB7 else value shl 1 }
    value
}

private fun corrupt(what: String): Nothing = throw ZipException("bzip2: $what")

private class Bits(private val source: InputStream) {
    private val buffer = ByteArray(64 * 1024)
    private var filled = 0
    private var at = 0
    private var held = 0
    private var count = 0

    fun read(width: Int): Int {
        while (count < width) {
            val next = nextByte()
            if (next < 0) corrupt("truncated")
            held = (held shl 8) or next
            count += 8
        }
        count -= width
        return (held ushr count) and ((1 shl width) - 1)
    }

    fun read32(): Int = (read(16) shl 16) or read(16)

    fun nextStreamByte(): Int {
        count = 0
        return nextByte()
    }

    private fun nextByte(): Int {
        if (at == filled) {
            filled = source.read(buffer)
            at = 0
            if (filled <= 0) {
                filled = 0
                return -1
            }
        }
        return buffer[at++].toInt() and 0xFF
    }
}

private class HuffmanCode(lengths: IntArray) {
    private val symbols = IntArray(lengths.size)
    private val limit = IntArray(LONGEST_CODE + 1)
    private val offset = IntArray(LONGEST_CODE + 1)
    private val shortest = lengths.min()

    init {
        var index = 0
        var code = 0
        for (length in 1..LONGEST_CODE) {
            val first = index
            for (symbol in lengths.indices) {
                if (lengths[symbol] == length) symbols[index++] = symbol
            }
            offset[length] = code - first
            code += index - first
            limit[length] = code - 1
            code = code shl 1
        }
    }

    fun decode(bits: Bits): Int {
        var length = shortest
        var value = bits.read(length)
        while (value > limit[length]) {
            if (++length > LONGEST_CODE) corrupt("unknown code")
            value = (value shl 1) or bits.read(1)
        }
        return symbols.getOrNull(value - offset[length]) ?: corrupt("unknown code")
    }
}

class Bzip2InputStream(source: InputStream) : InputStream() {
    private val input = source
    private val bits = Bits(source)
    private var blockSize = 0
    private var links = IntArray(0)
    private var position = 0
    private var left = 0
    private var repeating = 0
    private var repeated = 0
    private var same = 0
    private var blockCrc = 0
    private var expectedBlockCrc = 0
    private var streamCrc = 0
    private var inBlock = false
    private var finished = false

    init {
        startStream(bits.nextStreamByte())
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(into: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        var written = 0
        while (written < length && !finished) {
            when {
                repeating > 0 -> {
                    repeating--
                    into[offset + written++] = emit(repeated)
                }

                left > 0 -> {
                    val next = nextSymbol()
                    if (same == RUN_BEFORE_COUNT) {
                        repeating = next
                        same = 0
                    } else {
                        same = if (same > 0 && next == repeated) same + 1 else 1
                        repeated = next
                        into[offset + written++] = emit(next)
                    }
                }

                else -> advance()
            }
        }
        return if (written == 0) -1 else written
    }

    override fun close() = input.close()

    private fun emit(value: Int): Byte {
        blockCrc = (blockCrc shl 8) xor crcTable[(blockCrc ushr 24) xor value]
        return value.toByte()
    }

    private fun nextSymbol(): Int {
        val link = links[position]
        position = link ushr 8
        left--
        return link and 0xFF
    }

    private fun startStream(first: Int) {
        if (first != 'B'.code || bits.read(8) != 'Z'.code || bits.read(8) != 'h'.code) corrupt("not a bzip2 stream")
        val level = bits.read(8) - '0'.code
        if (level !in 1..9) corrupt("bad block size")
        blockSize = level * BLOCK_UNIT
        if (links.size < blockSize) links = IntArray(blockSize)
        streamCrc = 0
    }

    private fun advance() {
        finishBlock()
        val high = bits.read(24)
        val low = bits.read(24)
        when {
            high == BLOCK_MAGIC_HIGH && low == BLOCK_MAGIC_LOW -> readBlock()
            high == END_MAGIC_HIGH && low == END_MAGIC_LOW -> finishStream()
            else -> corrupt("bad block header")
        }
    }

    private fun finishBlock() {
        if (!inBlock) return
        inBlock = false
        val actual = blockCrc.inv()
        if (actual != expectedBlockCrc) corrupt("block checksum mismatch")
        streamCrc = streamCrc.rotateLeft(1) xor actual
    }

    private fun finishStream() {
        if (bits.read32() != streamCrc) corrupt("stream checksum mismatch")
        val next = bits.nextStreamByte()
        if (next < 0) finished = true else startStream(next)
    }

    private fun readBlock() {
        expectedBlockCrc = bits.read32()
        blockCrc = -1
        same = 0
        inBlock = true
        if (bits.read(1) != 0) corrupt("randomised blocks are not supported")
        val origin = bits.read(24)
        val alphabet = readAlphabet()
        val selectors = readSelectors()
        val codes = readCodes(selectors.groups, alphabet.size + 2)
        val counts = IntArray(256)
        val size = readSymbols(alphabet, selectors.chosen, codes, counts)
        if (origin >= size) corrupt("bad origin")
        link(counts, size)
        position = links[origin] ushr 8
        left = size
    }

    private fun readAlphabet(): IntArray {
        val ranges = bits.read(16)
        val used = ArrayList<Int>(256)
        for (range in 0 until 16) {
            if (ranges and (0x8000 ushr range) == 0) continue
            val present = bits.read(16)
            for (value in 0 until 16) {
                if (present and (0x8000 ushr value) != 0) used.add(range * 16 + value)
            }
        }
        if (used.isEmpty()) corrupt("empty alphabet")
        return used.toIntArray()
    }

    private class Selectors(val groups: Int, val chosen: IntArray)

    private fun readSelectors(): Selectors {
        val groups = bits.read(3)
        if (groups !in 2..MOST_GROUPS) corrupt("bad table count")
        val count = bits.read(15)
        if (count < 1) corrupt("no selectors")
        val order = IntArray(groups) { it }
        val chosen = IntArray(minOf(count, MOST_SELECTORS))
        for (index in 0 until count) {
            var rank = 0
            while (bits.read(1) != 0) {
                if (++rank >= groups) corrupt("bad selector")
            }
            if (index >= chosen.size) continue
            val group = order[rank]
            order.copyInto(order, 1, 0, rank)
            order[0] = group
            chosen[index] = group
        }
        return Selectors(groups, chosen)
    }

    private fun readCodes(groups: Int, symbols: Int): List<HuffmanCode> = List(groups) {
        var length = bits.read(5)
        val lengths = IntArray(symbols) {
            while (true) {
                if (length !in 1..LONGEST_CODE) corrupt("bad code length")
                if (bits.read(1) == 0) break
                length += if (bits.read(1) == 0) 1 else -1
            }
            length
        }
        HuffmanCode(lengths)
    }

    private fun readSymbols(alphabet: IntArray, selectors: IntArray, codes: List<HuffmanCode>, counts: IntArray): Int {
        val endOfBlock = alphabet.size + 1
        val front = IntArray(256) { it }
        var size = 0
        var run = 0
        var runUnit = 1
        var decoded = 0
        while (true) {
            val selector = decoded / GROUP_RUN
            if (selector >= selectors.size) corrupt("ran out of selectors")
            val symbol = codes[selectors[selector]].decode(bits)
            decoded++
            if (symbol <= 1) {
                if (runUnit > blockSize) corrupt("run too long")
                run += runUnit shl symbol
                runUnit = runUnit shl 1
                continue
            }
            if (run > 0) {
                if (run > blockSize - size) corrupt("block overflow")
                val value = alphabet[front[0]]
                links.fill(value, size, size + run)
                counts[value] += run
                size += run
                run = 0
                runUnit = 1
            }
            if (symbol == endOfBlock) return size
            val rank = symbol - 1
            val moved = front[rank]
            front.copyInto(front, 1, 0, rank)
            front[0] = moved
            if (size >= blockSize) corrupt("block overflow")
            val value = alphabet[moved]
            links[size++] = value
            counts[value]++
        }
    }

    private fun link(counts: IntArray, size: Int) {
        var total = 0
        for (value in counts.indices) {
            val count = counts[value]
            counts[value] = total
            total += count
        }
        for (index in 0 until size) {
            val value = links[index] and 0xFF
            links[counts[value]] = links[counts[value]] or (index shl 8)
            counts[value]++
        }
    }
}
