package com.mnlife.homestorage.data.storage.nfs

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/** Thrown when an ONC-RPC / NFS call fails at the protocol level. */
class RpcException(message: String) : IOException(message)

/** Authentication identity sent as AUTH_UNIX (uid/gid) on every call. */
data class RpcAuth(val uid: Int, val gid: Int, val machineName: String = "homestorage")

/**
 * A tiny synchronous ONC-RPC (RFC 5531) client over TCP with record marking. It sends one request
 * and reads one reply per [call]; a single [RpcClient] wraps one TCP connection and serializes
 * calls, so callers should not share it across threads without external coordination.
 */
class RpcClient(
    private val host: String,
    private val port: Int,
    private val auth: RpcAuth,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) : AutoCloseable {

    private val socket = Socket()
    private lateinit var input: DataInputStream
    private lateinit var output: DataOutputStream
    private val xidCounter = AtomicInteger((System.nanoTime() and 0x7FFFFFFF).toInt())
    private val lock = Any()

    private fun ensureConnected() {
        if (socket.isConnected) return
        socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        socket.soTimeout = readTimeoutMs
        input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        output = DataOutputStream(socket.getOutputStream())
    }

    /**
     * Perform an RPC call to [program]/[version]/[procedure] with the already-encoded [args] body,
     * returning an [XdrReader] positioned at the start of the procedure results.
     */
    fun call(program: Int, version: Int, procedure: Int, args: ByteArray): XdrReader =
        synchronized(lock) {
            ensureConnected()
            val xid = xidCounter.incrementAndGet()
            val message = buildCall(xid, program, version, procedure, args)
            writeRecord(message)
            val reply = readRecord()
            parseReply(xid, reply)
        }

    private fun buildCall(
        xid: Int,
        program: Int,
        version: Int,
        procedure: Int,
        args: ByteArray,
    ): ByteArray {
        val w = XdrWriter()
        w.int(xid)
        w.int(CALL)
        w.int(RPC_VERSION)
        w.int(program)
        w.int(version)
        w.int(procedure)
        // Credential: AUTH_UNIX.
        val cred = XdrWriter()
            .int(0) // stamp
            .string(auth.machineName)
            .int(auth.uid)
            .int(auth.gid)
            .int(0) // empty aux gids array
            .toByteArray()
        w.int(AUTH_UNIX)
        w.opaque(cred)
        // Verifier: AUTH_NONE, empty body.
        w.int(AUTH_NONE)
        w.opaque(ByteArray(0))
        w.fixedOpaque(args)
        return w.toByteArray()
    }

    private fun parseReply(expectedXid: Int, body: ByteArray): XdrReader {
        val r = XdrReader(body)
        val xid = r.int()
        if (xid != expectedXid) throw RpcException("RPC xid mismatch: $xid != $expectedXid")
        if (r.int() != REPLY) throw RpcException("Not an RPC reply")
        val replyStat = r.int()
        if (replyStat != MSG_ACCEPTED) {
            throw RpcException("RPC denied (reply_stat=$replyStat)")
        }
        // Verifier (flavor + opaque body) — ignored.
        r.int()
        r.opaque()
        val acceptStat = r.int()
        if (acceptStat != SUCCESS) {
            throw RpcException("RPC not successful (accept_stat=$acceptStat)")
        }
        return r
    }

    private fun writeRecord(payload: ByteArray) {
        // Single fragment: high bit set marks the last fragment.
        val header = payload.size or LAST_FRAGMENT
        output.writeInt(header)
        output.write(payload)
        output.flush()
    }

    private fun readRecord(): ByteArray {
        val chunks = ByteArrayBuilder()
        while (true) {
            val header = input.readInt()
            val last = (header and LAST_FRAGMENT) != 0
            val length = header and LAST_FRAGMENT.inv()
            val buffer = ByteArray(length)
            input.readFully(buffer)
            chunks.append(buffer)
            if (last) break
        }
        return chunks.toByteArray()
    }

    override fun close() {
        runCatching { socket.close() }
    }

    private class ByteArrayBuilder {
        private val out = java.io.ByteArrayOutputStream()
        fun append(b: ByteArray) = out.write(b)
        fun toByteArray(): ByteArray = out.toByteArray()
    }

    companion object {
        const val CALL = 0
        const val REPLY = 1
        const val RPC_VERSION = 2
        const val MSG_ACCEPTED = 0
        const val SUCCESS = 0
        const val AUTH_NONE = 0
        const val AUTH_UNIX = 1
        const val LAST_FRAGMENT = 0x80000000.toInt()
    }
}
