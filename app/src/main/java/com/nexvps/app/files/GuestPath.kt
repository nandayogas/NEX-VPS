package com.nexvps.app.files

import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Menerjemahkan path guest Alpine ke path host di bawah rootfs.
 *
 * Symlink di dalam rootfs (misalnya /bin/sh -> /bin/busybox) hanya bermakna di ruang guest.
 * Karena itu setiap komponen ditelusuri sendiri dan target symlink dihitung ulang di ruang guest,
 * sehingga akses tidak pernah keluar dari rootfs, termasuk lewat symlink absolut.
 */
class GuestPath(private val rootDir: File) {

    /** Path guest ternormalisasi, selalu diawali "/". ".." di atas root ditahan di root. */
    fun normalize(guestPath: String): String {
        val parts = ArrayList<String>()
        for (seg in guestPath.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return "/" + parts.joinToString("/")
    }

    /** Menggabungkan folder guest dengan satu nama. Nama yang berisi "/" atau kosong ditolak. */
    fun join(dir: String, name: String): String {
        require(name.isNotEmpty() && name != "." && name != ".." && !name.contains('/') && !name.contains('\u0000')) {
            "Nama tidak valid: \"$name\""
        }
        return normalize("${normalize(dir)}/$name")
    }

    fun parentOf(guestPath: String): String {
        val n = normalize(guestPath)
        if (n == "/") return "/"
        return normalize(n.substringBeforeLast('/'))
    }

    fun nameOf(guestPath: String): String = normalize(guestPath).substringAfterLast('/')

    /**
     * File host untuk path guest. Jika [followFinal] false, symlink di komponen terakhir tidak diikuti
     * (dipakai untuk hapus, ganti nama, dan memindahkan link itu sendiri).
     */
    fun toHost(guestPath: String, followFinal: Boolean = true): File {
        val guest = resolveInGuest(guestPath, followFinal)
        return if (guest == "/") rootDir else File(rootDir, guest.removePrefix("/"))
    }

    /** Menelusuri komponen satu per satu dan mengembalikan path guest tanpa symlink (kecuali yang terakhir bila [followFinal] false). */
    fun resolveInGuest(guestPath: String, followFinal: Boolean = true): String {
        val pending = ArrayDeque(guestPath.split('/').filter { it.isNotEmpty() })
        val resolved = ArrayList<String>()
        var hops = 0
        while (pending.isNotEmpty()) {
            val seg = pending.removeFirst()
            if (seg == ".") continue
            if (seg == "..") {
                if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
                continue
            }
            val isLast = pending.isEmpty()
            val probe = File(rootDir, (resolved + seg).joinToString("/"))
            if (!isLast || followFinal) {
                if (Files.isSymbolicLink(probe.toPath())) {
                    hops++
                    if (hops > MAX_SYMLINK_HOPS) throw IOException("Terlalu banyak symlink di \"$guestPath\"")
                    val target = Files.readSymbolicLink(probe.toPath()).toString()
                    if (target.startsWith("/")) resolved.clear()
                    for (s in target.split('/').filter { it.isNotEmpty() }.asReversed()) {
                        pending.addFirst(s)
                    }
                    continue
                }
            }
            resolved.add(seg)
        }
        return "/" + resolved.joinToString("/")
    }

    companion object {
        private const val MAX_SYMLINK_HOPS = 40
    }
}
