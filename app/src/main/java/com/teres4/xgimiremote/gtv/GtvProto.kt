package com.teres4.xgimiremote.gtv

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Minimal protobuf wire-format helpers. The Android TV remote protocol only needs
 * varints, length-delimited fields (strings, bytes, nested messages) and nothing else,
 * so hand-rolling the encoding keeps the app free of protobuf runtime dependencies.
 */
internal object PbWire {
    const val VARINT = 0
    const val FIXED64 = 1
    const val LENGTH_DELIMITED = 2
    const val FIXED32 = 5

    fun fieldNumber(tag: Int): Int = tag ushr 3
    fun wireType(tag: Int): Int = tag and 0x07
}

internal class PbWriter(initialCapacity: Int = 64) {

    private val out = ByteArrayOutputStream(initialCapacity)

    private fun writeRawVarint(value: Long) {
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    private fun writeTag(fieldNumber: Int, wireType: Int) {
        writeRawVarint(((fieldNumber shl 3) or wireType).toLong())
    }

    fun varint(fieldNumber: Int, value: Long): PbWriter {
        writeTag(fieldNumber, PbWire.VARINT)
        writeRawVarint(value)
        return this
    }

    fun int32(fieldNumber: Int, value: Int): PbWriter = varint(fieldNumber, value.toLong())

    fun bool(fieldNumber: Int, value: Boolean): PbWriter =
        varint(fieldNumber, if (value) 1L else 0L)

    fun bytes(fieldNumber: Int, value: ByteArray): PbWriter {
        writeTag(fieldNumber, PbWire.LENGTH_DELIMITED)
        writeRawVarint(value.size.toLong())
        out.write(value)
        return this
    }

    fun string(fieldNumber: Int, value: String): PbWriter =
        bytes(fieldNumber, value.toByteArray(Charsets.UTF_8))

    fun message(fieldNumber: Int, block: PbWriter.() -> Unit): PbWriter =
        bytes(fieldNumber, PbWriter().apply(block).toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()
}

internal class PbReader(private val data: ByteArray) {

    private var position = 0

    val atEnd: Boolean
        get() = position >= data.size

    fun readTag(): Int = readVarint().toInt()

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (position >= data.size) throw IllegalArgumentException("Truncated varint")
            val b = data[position++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 63) throw IllegalArgumentException("Malformed varint")
        }
    }

    fun readBytes(): ByteArray {
        val length = readVarint().toInt()
        if (length < 0 || position + length > data.size) {
            throw IllegalArgumentException("Truncated length-delimited field")
        }
        val slice = data.copyOfRange(position, position + length)
        position += length
        return slice
    }

    fun readString(): String = String(readBytes(), Charsets.UTF_8)

    fun skip(wireType: Int) {
        when (wireType) {
            PbWire.VARINT -> readVarint()
            PbWire.FIXED64 -> position += 8
            PbWire.LENGTH_DELIMITED -> {
                // Read the length before touching `position`: a compound assignment would
                // capture the old offset and undo the varint read.
                val length = readVarint().toInt()
                position += length
            }
            PbWire.FIXED32 -> position += 4
            else -> throw IllegalArgumentException("Unsupported wire type $wireType")
        }
        if (position > data.size) throw IllegalArgumentException("Truncated skipped field")
    }
}

/**
 * Android TV remote protocol framing: every protobuf payload is prefixed with its own
 * length encoded as a varint.
 */
internal object GtvFraming {

    fun write(output: OutputStream, payload: ByteArray) {
        output.write(encodeLength(payload.size))
        output.write(payload)
        output.flush()
    }

    fun encodeLength(length: Int): ByteArray {
        var v = length
        val bytes = ArrayList<Byte>(5)
        while (true) {
            if (v and 0x7F.inv() == 0) {
                bytes.add(v.toByte())
                return bytes.toByteArray()
            }
            bytes.add(((v and 0x7F) or 0x80).toByte())
            v = v ushr 7
        }
    }

    /** Reads one frame; returns null on clean EOF at a frame boundary. */
    fun read(input: InputStream): ByteArray? {
        var length = 0L
        var shift = 0
        var first = true
        while (true) {
            val b = input.read()
            if (b == -1) {
                if (first) return null
                throw EOFException("Connection closed inside message length")
            }
            first = false
            length = length or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 35) throw IllegalArgumentException("Message length varint too long")
        }
        val size = length.toInt()
        if (size < 0 || size > MAX_MESSAGE_SIZE) {
            throw IllegalArgumentException("Invalid message length $size")
        }
        val payload = ByteArray(size)
        var read = 0
        while (read < size) {
            val n = input.read(payload, read, size - read)
            if (n == -1) throw EOFException("Connection closed inside message payload")
            read += n
        }
        return payload
    }

    private const val MAX_MESSAGE_SIZE = 64 * 1024
}
