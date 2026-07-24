package com.mnlife.homestorage.data.storage.nfs

import java.io.ByteArrayOutputStream

/**
 * Minimal XDR (RFC 4506) encoder used to build ONC-RPC / NFSv3 request bodies. Only the pieces the
 * app needs are implemented: 32/64-bit integers, opaque byte blobs (fixed and variable) and
 * strings, all padded to 4-byte boundaries as XDR requires.
 */
class XdrWriter {
    private val out = ByteArrayOutputStream()

    fun int(value: Int): XdrWriter {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
        return this
    }

    fun uint(value: Long): XdrWriter = int(value.toInt())

    fun long(value: Long): XdrWriter {
        int((value ushr 32).toInt())
        int(value.toInt())
        return this
    }

    fun bool(value: Boolean): XdrWriter = int(if (value) 1 else 0)

    /** Variable-length opaque: a 4-byte length followed by the bytes, padded to 4 bytes. */
    fun opaque(bytes: ByteArray): XdrWriter {
        int(bytes.size)
        fixedOpaque(bytes)
        return this
    }

    /** Fixed-length opaque: the bytes followed by padding to a 4-byte boundary (no length prefix). */
    fun fixedOpaque(bytes: ByteArray): XdrWriter {
        out.write(bytes)
        val pad = (4 - (bytes.size % 4)) % 4
        repeat(pad) { out.write(0) }
        return this
    }

    fun string(value: String): XdrWriter = opaque(value.toByteArray(Charsets.UTF_8))

    fun toByteArray(): ByteArray = out.toByteArray()
}

/**
 * Minimal XDR decoder matching [XdrWriter], reading from a byte array produced by an RPC reply.
 */
class XdrReader(private val data: ByteArray) {
    var position: Int = 0
        private set

    fun int(): Int {
        val v = ((data[position].toInt() and 0xFF) shl 24) or
            ((data[position + 1].toInt() and 0xFF) shl 16) or
            ((data[position + 2].toInt() and 0xFF) shl 8) or
            (data[position + 3].toInt() and 0xFF)
        position += 4
        return v
    }

    fun uint(): Long = int().toLong() and 0xFFFFFFFFL

    fun long(): Long {
        val hi = int().toLong() and 0xFFFFFFFFL
        val lo = int().toLong() and 0xFFFFFFFFL
        return (hi shl 32) or lo
    }

    fun bool(): Boolean = int() != 0

    /** Read a variable-length opaque (length-prefixed), consuming its 4-byte padding. */
    fun opaque(): ByteArray {
        val len = int()
        return fixedOpaque(len)
    }

    /** Read [len] bytes and skip padding to the next 4-byte boundary. */
    fun fixedOpaque(len: Int): ByteArray {
        val bytes = data.copyOfRange(position, position + len)
        position += len
        val pad = (4 - (len % 4)) % 4
        position += pad
        return bytes
    }

    fun string(): String = String(opaque(), Charsets.UTF_8)

    fun skip(bytes: Int) {
        position += bytes
    }

    fun remaining(): Int = data.size - position
}
