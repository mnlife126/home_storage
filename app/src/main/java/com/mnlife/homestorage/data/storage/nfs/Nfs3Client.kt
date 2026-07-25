package com.mnlife.homestorage.data.storage.nfs

import java.io.IOException

/** File attributes we care about, decoded from an NFSv3 `fattr3`. */
data class NfsAttr(val type: Int, val size: Long, val mtimeMillis: Long) {
    val isDirectory: Boolean get() = type == NFS_DIR

    companion object {
        const val NFS_REG = 1
        const val NFS_DIR = 2
    }
}

/** A directory entry from READDIRPLUS: its name, file handle and (optional) attributes. */
data class NfsEntry(val name: String, val handle: ByteArray, val attr: NfsAttr?) {
    override fun equals(other: Any?): Boolean =
        other is NfsEntry && other.name == name && other.handle.contentEquals(handle)

    override fun hashCode(): Int = name.hashCode() * 31 + handle.contentHashCode()
}

/**
 * A compact, dependency-free NFSv3 (RFC 1813) client over TCP. It performs the portmapper lookup,
 * the MOUNT handshake to obtain the export's root file handle, and the handful of NFS procedures the
 * app needs: LOOKUP, GETATTR, READDIRPLUS, READ, WRITE, CREATE and MKDIR.
 *
 * Instances wrap a single NFS TCP connection and serialize calls; create one per browsing session
 * and [close] it when done.
 */
class Nfs3Client(
    private val host: String,
    private val exportPath: String,
    private val auth: RpcAuth,
) : AutoCloseable {

    private var nfs: RpcClient? = null
    private lateinit var rootHandle: ByteArray

    /** Connect: resolve mountd, MOUNT the export for its root handle, then open the NFS channel. */
    fun connect() {
        val mountPort = queryPort(MOUNT_PROG, MOUNT_VERS)
        RpcClient(host, mountPort, auth).use { mount ->
            rootHandle = doMount(mount, normalizedExport())
        }
        val nfsPort = runCatching { queryPort(NFS_PROG, NFS_VERS) }.getOrDefault(NFS_DEFAULT_PORT)
        nfs = RpcClient(host, nfsPort, auth)
    }

    private fun normalizedExport(): String {
        val p = exportPath.trim()
        return if (p.startsWith("/")) p else "/$p"
    }

    private fun queryPort(program: Int, version: Int): Int {
        RpcClient(host, PORTMAP_PORT, auth).use { pm ->
            val args = XdrWriter()
                .int(program)
                .int(version)
                .int(IPPROTO_TCP)
                .int(0)
                .toByteArray()
            val r = pm.call(PORTMAP_PROG, PORTMAP_VERS, PMAP_GETPORT, args)
            val port = r.int()
            if (port == 0) throw RpcException("Program $program not registered with portmapper")
            return port
        }
    }

    private fun doMount(mount: RpcClient, dir: String): ByteArray {
        val args = XdrWriter().string(dir).toByteArray()
        val r = mount.call(MOUNT_PROG, MOUNT_VERS, MOUNT_MNT, args)
        val status = r.int()
        if (status != 0) {
            val errorDetail = getStatusErrorMessage(status)
            val debugInfo = buildDebugInfo(dir)
            throw RpcException(
                "MOUNT failed for $dir (status=$status)\n" +
                "$errorDetail\n" +
                "$debugInfo"
            )
        }
        return r.opaque() // nfs_fh3
    }

    private fun getStatusErrorMessage(status: Int): String {
        return when (status) {
            13 -> "❌ Status 13 (EACCES - Permission Denied)\n" +
                  "   Possible causes:\n" +
                  "   • NFS server has 'root_squash' enabled (uid=0 rejected)\n" +
                  "   • Client IP not in server's allowed list (check /etc/exports)\n" +
                  "   • Client uid/gid (${auth.uid}/${auth.gid}) not authorized"
            2 -> "❌ Status 2 (ENOENT - Export Not Found)\n" +
                 "   Check that the export path exists and is correctly spelled"
            5 -> "❌ Status 5 (EIO - I/O Error)\n" +
                 "   Check NFS server logs: journalctl -u nfs-server"
            else -> "❌ Status $status - Check NFS server documentation and logs"
        }
    }

    private fun buildDebugInfo(dir: String): String {
        return "Debug Info:\n" +
               "   Server: $host\n" +
               "   Export: $dir\n" +
               "   Auth UID: ${auth.uid}\n" +
               "   Auth GID: ${auth.gid}\n" +
               "   Machine: ${auth.machineName}\n" +
               "\n" +
               "Quick Fix:\n" +
               "   1. On the NFS server, check /etc/exports contains:\n" +
               "      $dir <client-ip>(rw,sync,no_root_squash,no_subtree_check)\n" +
               "   2. Run: sudo exportfs -ra\n" +
               "   3. Or in the app, try different uid/gid values (e.g., 1000)"
    }

    private fun nfs(): RpcClient = nfs ?: throw IOException("NFS client not connected")

    /** Resolve an export-relative [path] (e.g. "/dir/file") to its file handle. */
    fun lookupPath(path: String): ByteArray {
        var handle = rootHandle
        for (segment in path.split('/')) {
            if (segment.isEmpty()) continue
            handle = lookup(handle, segment)
        }
        return handle
    }

    private fun lookup(dirHandle: ByteArray, name: String): ByteArray {
        val args = XdrWriter().opaque(dirHandle).string(name).toByteArray()
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_LOOKUP, args)
        val status = r.int()
        if (status != 0) throw RpcException("LOOKUP '$name' failed (status=$status)")
        return r.opaque() // object handle
    }

    fun getAttr(handle: ByteArray): NfsAttr {
        val args = XdrWriter().opaque(handle).toByteArray()
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_GETATTR, args)
        val status = r.int()
        if (status != 0) throw RpcException("GETATTR failed (status=$status)")
        return readFattr3(r)
    }

    /** List a directory via READDIRPLUS, following cookies until the server reports EOF. */
    fun readDirPlus(dirHandle: ByteArray): List<NfsEntry> {
        val entries = mutableListOf<NfsEntry>()
        var cookie = 0L
        var cookieVerf = ByteArray(8)
        while (true) {
            val args = XdrWriter()
                .opaque(dirHandle)
                .long(cookie)
                .fixedOpaque(cookieVerf)
                .uint(DIR_COUNT.toLong())
                .uint(MAX_COUNT.toLong())
                .toByteArray()
            val r = nfs().call(NFS_PROG, NFS_VERS, NFS_READDIRPLUS, args)
            val status = r.int()
            if (status != 0) throw RpcException("READDIRPLUS failed (status=$status)")
            readPostOpAttr(r) // dir_attributes
            cookieVerf = r.fixedOpaque(8)
            var lastCookie = cookie
            while (r.bool()) { // value_follows
                r.long() // fileid
                val name = r.string()
                lastCookie = r.long() // cookie
                val attr = readPostOpAttr(r) // name_attributes
                val handle = readPostOpFh(r) // name_handle
                if (name != "." && name != "..") {
                    val resolved = handle ?: runCatching { lookup(dirHandle, name) }.getOrNull()
                    if (resolved != null) entries += NfsEntry(name, resolved, attr)
                }
            }
            val eof = r.bool()
            if (eof) break
            cookie = lastCookie
        }
        return entries
    }

    /** Read [count] bytes at [offset]; returns the data (possibly shorter) and whether EOF hit. */
    fun read(handle: ByteArray, offset: Long, count: Int): Pair<ByteArray, Boolean> {
        val args = XdrWriter().opaque(handle).long(offset).uint(count.toLong()).toByteArray()
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_READ, args)
        val status = r.int()
        if (status != 0) throw RpcException("READ failed (status=$status)")
        readPostOpAttr(r) // file_attributes
        r.uint() // count
        val eof = r.bool()
        val data = r.opaque()
        return data to eof
    }

    /** Create (or truncate) a file named [name] under [dirHandle] and return its handle. */
    fun createFile(dirHandle: ByteArray, name: String): ByteArray {
        val w = XdrWriter().opaque(dirHandle).string(name)
        w.int(CREATE_UNCHECKED)
        writeDefaultSattr(w)
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_CREATE, w.toByteArray())
        val status = r.int()
        if (status != 0) throw RpcException("CREATE '$name' failed (status=$status)")
        val handle = readPostOpFh(r)
        return handle ?: lookup(dirHandle, name)
    }

    /** Write [data] (\[off, off+len)) at file [offset]; returns bytes written. */
    fun write(handle: ByteArray, offset: Long, data: ByteArray, off: Int, len: Int): Int {
        val slice = if (off == 0 && len == data.size) data else data.copyOfRange(off, off + len)
        val w = XdrWriter()
            .opaque(handle)
            .long(offset)
            .uint(len.toLong())
            .int(STABLE_FILE_SYNC)
            .opaque(slice)
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_WRITE, w.toByteArray())
        val status = r.int()
        if (status != 0) throw RpcException("WRITE failed (status=$status)")
        readWccData(r)
        return r.int() // count written
    }

    fun makeDir(dirHandle: ByteArray, name: String): ByteArray {
        val w = XdrWriter().opaque(dirHandle).string(name)
        writeDefaultSattr(w)
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_MKDIR, w.toByteArray())
        val status = r.int()
        if (status != 0) throw RpcException("MKDIR '$name' failed (status=$status)")
        val handle = readPostOpFh(r)
        return handle ?: lookup(dirHandle, name)
    }

    /** Remove the regular file [name] from [dirHandle]. */
    fun remove(dirHandle: ByteArray, name: String) {
        val args = XdrWriter().opaque(dirHandle).string(name).toByteArray()
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_REMOVE, args)
        val status = r.int()
        if (status != 0) throw RpcException("REMOVE '$name' failed (status=$status)")
    }

    /** Remove the (empty) directory [name] from [dirHandle]. */
    fun removeDir(dirHandle: ByteArray, name: String) {
        val args = XdrWriter().opaque(dirHandle).string(name).toByteArray()
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_RMDIR, args)
        val status = r.int()
        if (status != 0) throw RpcException("RMDIR '$name' failed (status=$status)")
    }

    /** Rename/move [fromName] under [fromDir] to [toName] under [toDir]. */
    fun rename(fromDir: ByteArray, fromName: String, toDir: ByteArray, toName: String) {
        val args = XdrWriter()
            .opaque(fromDir).string(fromName)
            .opaque(toDir).string(toName)
            .toByteArray()
        val r = nfs().call(NFS_PROG, NFS_VERS, NFS_RENAME, args)
        val status = r.int()
        if (status != 0) throw RpcException("RENAME '$fromName' failed (status=$status)")
    }

    override fun close() {
        nfs?.close()
        nfs = null
    }

    // --- decoding helpers -------------------------------------------------------------------

    private fun readFattr3(r: XdrReader): NfsAttr {
        val type = r.int()
        r.skip(16) // mode, nlink, uid, gid
        val size = r.long()
        r.long() // used
        r.skip(8) // rdev
        r.long() // fsid
        r.long() // fileid
        r.skip(8) // atime
        val mtimeSec = r.uint()
        val mtimeNsec = r.uint()
        r.skip(8) // ctime
        return NfsAttr(type, size, mtimeSec * 1000 + mtimeNsec / 1_000_000)
    }

    private fun readPostOpAttr(r: XdrReader): NfsAttr? =
        if (r.bool()) readFattr3(r) else null

    private fun readPostOpFh(r: XdrReader): ByteArray? =
        if (r.bool()) r.opaque() else null

    private fun readWccData(r: XdrReader) {
        // before: pre_op_attr (bool + wcc_attr{size(8), mtime(8), ctime(8)})
        if (r.bool()) r.skip(24)
        // after: post_op_attr
        readPostOpAttr(r)
    }

    private fun writeDefaultSattr(w: XdrWriter) {
        // sattr3: leave every field unset.
        w.bool(false) // mode
        w.bool(false) // uid
        w.bool(false) // gid
        w.bool(false) // size
        w.int(SET_TIME_DONT_CHANGE) // atime
        w.int(SET_TIME_DONT_CHANGE) // mtime
    }

    companion object {
        const val PORTMAP_PORT = 111
        const val PORTMAP_PROG = 100000
        const val PORTMAP_VERS = 2
        const val PMAP_GETPORT = 3
        const val IPPROTO_TCP = 6

        const val MOUNT_PROG = 100005
        const val MOUNT_VERS = 3
        const val MOUNT_MNT = 1

        const val NFS_PROG = 100003
        const val NFS_VERS = 3
        const val NFS_DEFAULT_PORT = 2049
        const val NFS_GETATTR = 1
        const val NFS_LOOKUP = 3
        const val NFS_READ = 6
        const val NFS_WRITE = 7
        const val NFS_CREATE = 8
        const val NFS_MKDIR = 9
        const val NFS_REMOVE = 12
        const val NFS_RMDIR = 13
        const val NFS_RENAME = 14
        const val NFS_READDIRPLUS = 17

        const val CREATE_UNCHECKED = 0
        const val STABLE_FILE_SYNC = 2
        const val SET_TIME_DONT_CHANGE = 0

        const val DIR_COUNT = 8192
        const val MAX_COUNT = 32768

        /** Max bytes to request per READ / send per WRITE call. */
        const val IO_CHUNK = 32768
    }
}
