package com.nexvps.app.files

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermission.*

class GuestFsException(message: String) : Exception(message)

data class GuestEntry(
    val name: String,
    val guestPath: String,
    val kind: Kind,
    val size: Long,
    val modifiedMillis: Long,
    val mode: Int,
    /** Target symlink sebagaimana tertulis di guest, null bila bukan symlink. */
    val linkTarget: String?,
    val brokenLink: Boolean
) {
    enum class Kind { DIR, FILE, OTHER }
}

/**
 * Operasi file di dalam rootfs Alpine. Path masuk sebagai path guest dan diterjemahkan lewat [GuestPath].
 * Kegagalan selalu dikembalikan sebagai Result.failure dengan pesan yang bisa dibaca pengguna.
 */
class GuestFileSystem(private val rootDir: File) {

    val path = GuestPath(rootDir)

    fun listDir(guestDir: String, showHidden: Boolean): Result<List<GuestEntry>> {
        val dir = path.normalize(guestDir)
        return opValue(dir) {
            val host = path.toHost(dir).toPath()
            if (!Files.isDirectory(host)) throw GuestFsException("Bukan direktori: $dir")
            val out = ArrayList<GuestEntry>()
            Files.newDirectoryStream(host).use { stream ->
                for (child in stream) {
                    val name = child.fileName.toString()
                    if (!showHidden && name.startsWith(".")) continue
                    out.add(entryOf(path.join(dir, name), child))
                }
            }
            out.sortedWith(compareBy<GuestEntry>({ it.kind != GuestEntry.Kind.DIR }, { it.name.lowercase() }))
        }
    }

    fun mkdir(guestDir: String, name: String): Result<Unit> {
        val dir = path.normalize(guestDir)
        return op(dir) {
            val target = path.join(dir, name)
            ensureParentDir(dir)
            ensureAbsent(target)
            Files.createDirectory(path.toHost(target, false).toPath())
        }
    }

    fun createFile(guestDir: String, name: String): Result<Unit> {
        val dir = path.normalize(guestDir)
        return op(dir) {
            val target = path.join(dir, name)
            ensureParentDir(dir)
            ensureAbsent(target)
            Files.createFile(path.toHost(target, false).toPath())
        }
    }

    fun rename(guestPath: String, newName: String): Result<Unit> {
        val src = path.normalize(guestPath)
        return op(src) {
            guardNotRoot(src)
            val dst = path.join(path.parentOf(src), newName)
            if (dst != src) {
                val from = srcHost(src)
                ensureAbsent(dst)
                Files.move(from, path.toHost(dst, false).toPath())
            }
        }
    }

    /** Menghapus file, symlink, atau folder beserta isinya. Symlink di dalam folder tidak diikuti. */
    fun delete(guestPath: String): Result<Unit> {
        val g = path.normalize(guestPath)
        return op(g) {
            guardNotRoot(g)
            val host = srcHost(g)
            Files.walkFileTree(host, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) throw exc
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            })
        }
    }

    /** Menyalin file atau folder ke folder tujuan. Symlink disalin sebagai symlink dengan target yang sama. */
    fun copy(srcGuest: String, dstDirGuest: String, newName: String? = null): Result<Unit> {
        val src = path.normalize(srcGuest)
        return op(src) {
            guardNotRoot(src)
            val dstDir = path.normalize(dstDirGuest)
            val dst = path.join(dstDir, newName ?: path.nameOf(src))
            guardNotInside(src, dst)
            val from = srcHost(src)
            ensureParentDir(dstDir)
            ensureAbsent(dst)
            copyTree(from, path.toHost(dst, false).toPath())
        }
    }

    /** Memindahkan file atau folder. Cukup rename karena semuanya berada di satu rootfs. */
    fun move(srcGuest: String, dstDirGuest: String): Result<Unit> {
        val src = path.normalize(srcGuest)
        return op(src) {
            guardNotRoot(src)
            val dstDir = path.normalize(dstDirGuest)
            val dst = path.join(dstDir, path.nameOf(src))
            if (dst != src) {
                guardNotInside(src, dst)
                val from = srcHost(src)
                ensureParentDir(dstDir)
                ensureAbsent(dst)
                Files.move(from, path.toHost(dst, false).toPath())
            }
        }
    }

    /** Membaca file teks untuk editor. File biner dan file di atas [MAX_EDIT_BYTES] ditolak. */
    fun readText(guestPath: String): Result<String> {
        val g = path.normalize(guestPath)
        return opValue(g) {
            val host = path.toHost(g).toPath()
            if (!Files.isRegularFile(host)) throw GuestFsException("Bukan file biasa: $g")
            val size = Files.size(host)
            if (size > MAX_EDIT_BYTES) {
                throw GuestFsException("File $size byte terlalu besar untuk editor (maks $MAX_EDIT_BYTES byte)")
            }
            val bytes = Files.readAllBytes(host)
            if (looksBinary(bytes)) throw GuestFsException("File biner, tidak bisa diedit sebagai teks: $g")
            String(bytes, StandardCharsets.UTF_8)
        }
    }

    /**
     * Menyimpan teks secara atomik: tulis ke berkas sementara di folder yang sama, salin izin,
     * lalu rename. Jika gagal, berkas asli tetap utuh.
     */
    fun writeText(guestPath: String, text: String): Result<Unit> {
        val g = path.normalize(guestPath)
        return op(g) {
            val target = path.toHost(g, true).toPath()
            if (!Files.isRegularFile(target)) throw GuestFsException("Bukan file biasa: $g")
            val perms = Files.getPosixFilePermissions(target)
            val tmp = target.resolveSibling(".${target.fileName}.nexvps-tmp")
            try {
                Files.write(tmp, text.toByteArray(StandardCharsets.UTF_8))
                Files.setPosixFilePermissions(tmp, perms)
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(tmp)
            }
        }
    }

    /** Mengubah mode izin (0..0777). Owner di host tetap uid aplikasi; chown tidak tersedia tanpa root. */
    fun chmod(guestPath: String, mode: Int): Result<Unit> {
        val g = path.normalize(guestPath)
        return op(g) {
            guardNotRoot(g)
            if (mode !in 0..0x1FF) throw GuestFsException("Mode di luar 0-777: $mode")
            Files.setPosixFilePermissions(path.toHost(g).toPath(), permsOf(mode))
        }
    }

    /** Menulis aliran dari luar (Storage Access Framework) menjadi file baru di folder guest. */
    fun importStream(dirGuest: String, name: String, input: InputStream): Result<Unit> {
        val dir = path.normalize(dirGuest)
        return op(dir) {
            val target = path.join(dir, name)
            ensureParentDir(dir)
            ensureAbsent(target)
            Files.copy(input, path.toHost(target, false).toPath())
        }
    }

    /** Menyalin isi file guest ke aliran keluar (Storage Access Framework). */
    fun copyOut(guestPath: String, output: OutputStream): Result<Unit> {
        val g = path.normalize(guestPath)
        return op(g) {
            val host = path.toHost(g).toPath()
            if (!Files.isRegularFile(host)) throw GuestFsException("Bukan file biasa: $g")
            Files.copy(host, output)
        }
    }

    /** Total ukuran file di dalam rootfs. Symlink dihitung sebagai ukuran link itu sendiri. */
    fun usedBytes(): Result<Long> = opValue("/") {
        var total = 0L
        Files.walkFileTree(rootDir.toPath(), object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                total += attrs.size()
                return FileVisitResult.CONTINUE
            }
        })
        total
    }

    // ---- internal ----

    private fun entryOf(guestPath: String, child: Path): GuestEntry {
        val name = child.fileName.toString()
        val attrs = Files.readAttributes(child, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        val mode = modeOf(Files.getPosixFilePermissions(child, LinkOption.NOFOLLOW_LINKS))
        val mtime = attrs.lastModifiedTime().toMillis()
        if (attrs.isSymbolicLink) {
            val target = Files.readSymbolicLink(child).toString()
            val followed = runCatching { path.toHost(guestPath, true).toPath() }.getOrNull()
            val kind = when {
                followed != null && Files.isDirectory(followed) -> GuestEntry.Kind.DIR
                followed != null && Files.isRegularFile(followed) -> GuestEntry.Kind.FILE
                else -> GuestEntry.Kind.OTHER
            }
            val broken = followed == null || !Files.exists(followed)
            return GuestEntry(name, guestPath, kind, attrs.size(), mtime, mode, target, broken)
        }
        val kind = when {
            attrs.isDirectory -> GuestEntry.Kind.DIR
            attrs.isRegularFile -> GuestEntry.Kind.FILE
            else -> GuestEntry.Kind.OTHER
        }
        return GuestEntry(name, guestPath, kind, attrs.size(), mtime, mode, null, false)
    }

    private fun copyTree(src: Path, dst: Path) {
        val attrs = Files.readAttributes(src, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        when {
            attrs.isSymbolicLink -> Files.createSymbolicLink(dst, Files.readSymbolicLink(src))
            attrs.isDirectory -> {
                Files.createDirectory(dst)
                Files.newDirectoryStream(src).use { stream ->
                    for (child in stream) copyTree(child, dst.resolve(child.fileName.toString()))
                }
                // Izin folder dipasang setelah isinya, supaya folder read-only tetap bisa diisi.
                Files.setPosixFilePermissions(dst, Files.getPosixFilePermissions(src, LinkOption.NOFOLLOW_LINKS))
            }
            attrs.isRegularFile -> Files.copy(src, dst, StandardCopyOption.COPY_ATTRIBUTES)
            else -> throw GuestFsException("Jenis file tidak didukung: ${src.fileName}")
        }
    }

    /** Path host untuk sumber operasi. Link di komponen terakhir tidak diikuti, karena link itu yang dipindah atau dihapus. */
    private fun srcHost(guest: String): Path {
        val host = path.toHost(guest, false).toPath()
        if (!exists(host)) throw GuestFsException("Tidak ditemukan: $guest")
        return host
    }

    private fun ensureParentDir(dirGuest: String) {
        if (!Files.isDirectory(path.toHost(dirGuest).toPath())) {
            throw GuestFsException("Tujuan bukan direktori: $dirGuest")
        }
    }

    private fun ensureAbsent(guest: String) {
        if (exists(path.toHost(guest, false).toPath())) throw GuestFsException("Sudah ada: $guest")
    }

    private fun guardNotRoot(guest: String) {
        if (guest == "/") throw GuestFsException("Root Alpine tidak bisa diubah dari file manager")
    }

    private fun guardNotInside(src: String, dst: String) {
        if (dst == src) throw GuestFsException("Sumber dan tujuan sama")
        if (dst.startsWith("$src/")) throw GuestFsException("Folder tidak bisa dimasukkan ke dalam dirinya sendiri")
    }

    private fun exists(p: Path): Boolean = Files.exists(p, LinkOption.NOFOLLOW_LINKS)

    private fun looksBinary(bytes: ByteArray): Boolean {
        val n = minOf(bytes.size, 8000)
        for (i in 0 until n) if (bytes[i] == 0.toByte()) return true
        return false
    }

    private fun describe(e: Exception, guest: String): String = when (e) {
        is GuestFsException -> e.message ?: "Operasi gagal"
        is IllegalArgumentException -> e.message ?: "Nama tidak valid"
        is NoSuchFileException -> "Tidak ditemukan: $guest"
        is FileAlreadyExistsException -> "Sudah ada: $guest"
        is DirectoryNotEmptyException -> "Folder tidak kosong: $guest"
        is AccessDeniedException -> "Akses ditolak: $guest"
        is NotDirectoryException -> "Bukan direktori: $guest"
        else -> "Gagal pada $guest: ${e.message ?: e.javaClass.simpleName}"
    }

    private inline fun op(guest: String, block: () -> Unit): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(GuestFsException(describe(e, guest)))
    }

    private inline fun <T> opValue(guest: String, block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: Exception) {
        Result.failure(GuestFsException(describe(e, guest)))
    }

    companion object {
        const val MAX_EDIT_BYTES: Long = 1L shl 20

        private val PERM_BITS = listOf(
            OWNER_READ to 0x100, OWNER_WRITE to 0x80, OWNER_EXECUTE to 0x40,
            GROUP_READ to 0x20, GROUP_WRITE to 0x10, GROUP_EXECUTE to 0x08,
            OTHERS_READ to 0x04, OTHERS_WRITE to 0x02, OTHERS_EXECUTE to 0x01
        )

        fun modeOf(perms: Set<PosixFilePermission>): Int =
            PERM_BITS.filter { it.first in perms }.sumOf { it.second }

        fun permsOf(mode: Int): Set<PosixFilePermission> =
            PERM_BITS.filter { mode and it.second != 0 }.map { it.first }.toSet()

        /** Format ls-style: 0x1ED menjadi "rwxr-xr-x". */
        fun symbolic(mode: Int): String = (8 downTo 0).joinToString("") { idx ->
            if (mode and (1 shl idx) != 0) "rwx"[(8 - idx) % 3].toString() else "-"
        }
    }
}
