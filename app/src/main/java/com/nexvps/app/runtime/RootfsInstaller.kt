package com.nexvps.app.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest

/**
 * Mengunduh, memverifikasi SHA-256, dan mengekstrak Alpine minirootfs.
 */
class RootfsInstaller(private val paths: RuntimePaths) {

    suspend fun install(log: (String) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            paths.ensureDirs()

            log("Mengambil checksum: ${RuntimeConfig.ROOTFS_SHA256_URL}")
            val expected = fetchExpectedSha256()

            log("Mengunduh: ${RuntimeConfig.ROOTFS_URL}")
            download(RuntimeConfig.ROOTFS_URL, paths.rootfsArchive, log)

            log("Memverifikasi SHA-256")
            val actual = sha256(paths.rootfsArchive)
            check(actual.equals(expected, ignoreCase = true)) {
                "Checksum tidak cocok. Diharapkan $expected, didapat $actual"
            }

            log("Mengekstrak rootfs ke ${paths.rootfsDir.absolutePath}")
            paths.rootfsDir.deleteRecursively()
            paths.rootfsDir.mkdirs()
            extract(paths.rootfsArchive, paths.rootfsDir, log)

            check(paths.isRootfsInstalled()) {
                "Ekstraksi selesai, tetapi etc/alpine-release tidak ditemukan"
            }
            paths.rootfsArchive.delete()
            log("Rootfs Alpine ${RuntimeConfig.ALPINE_VERSION} siap")
        }
    }

    private fun fetchExpectedSha256(): String {
        val text = openConnection(RuntimeConfig.ROOTFS_SHA256_URL).inputStream.bufferedReader().use { it.readText() }
        return text.trim().split(Regex("\\s+")).first()
    }

    private fun openConnection(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        val code = conn.responseCode
        if (code !in 200..299) throw IOException("HTTP $code untuk $url")
        return conn
    }

    private fun download(url: String, target: File, log: (String) -> Unit) {
        val conn = openConnection(url)
        val total = conn.contentLengthLong
        var written = 0L
        var nextLog = 0L
        conn.inputStream.use { input ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    written += read
                    if (written >= nextLog) {
                        val pct = if (total > 0) " (${written * 100 / total}%)" else ""
                        log("Terunduh ${written / 1024} KB$pct")
                        nextLog = written + 512 * 1024
                    }
                }
            }
        }
        conn.disconnect()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extract(archive: File, dest: File, log: (String) -> Unit) {
        val root = dest.toPath().toAbsolutePath().normalize()
        var count = 0
        TarArchiveInputStream(
            GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive)))
        ).use { tar ->
            while (true) {
                val entry: TarArchiveEntry = tar.nextEntry ?: break
                val target = File(dest, entry.name)
                require(target.toPath().toAbsolutePath().normalize().startsWith(root)) {
                    "Entri tar di luar rootfs: ${entry.name}"
                }
                when {
                    entry.isDirectory -> target.mkdirs()
                    entry.isSymbolicLink -> {
                        target.parentFile?.mkdirs()
                        Files.deleteIfExists(target.toPath())
                        Files.createSymbolicLink(target.toPath(), Paths.get(entry.linkName))
                    }
                    entry.isLink -> {
                        target.parentFile?.mkdirs()
                        Files.deleteIfExists(target.toPath())
                        File(dest, entry.linkName).copyTo(target, overwrite = true)
                    }
                    entry.isFile -> {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { tar.copyTo(it) }
                        setMode(target, entry.mode)
                    }
                    else -> Unit // device node dan fifo dilewati
                }
                count++
            }
        }
        log("Ekstraksi selesai: $count entri")
    }

    private fun setMode(file: File, mode: Int) {
        val bits = listOf(
            0b100_000_000 to PosixFilePermission.OWNER_READ,
            0b010_000_000 to PosixFilePermission.OWNER_WRITE,
            0b001_000_000 to PosixFilePermission.OWNER_EXECUTE,
            0b000_100_000 to PosixFilePermission.GROUP_READ,
            0b000_010_000 to PosixFilePermission.GROUP_WRITE,
            0b000_001_000 to PosixFilePermission.GROUP_EXECUTE,
            0b000_000_100 to PosixFilePermission.OTHERS_READ,
            0b000_000_010 to PosixFilePermission.OTHERS_WRITE,
            0b000_000_001 to PosixFilePermission.OTHERS_EXECUTE
        )
        val perms = bits.filter { (bit, _) -> (mode and bit) != 0 }.map { it.second }.toSet()
        Files.setPosixFilePermissions(file.toPath(), perms)
    }
}
