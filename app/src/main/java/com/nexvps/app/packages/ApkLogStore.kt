package com.nexvps.app.packages

import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Menyimpan log setiap operasi apk ke `runtime/logs/apk`, di luar rootfs.
 * Hanya [MAX_FILES] berkas terbaru yang dipertahankan.
 */
class ApkLogStore(private val dir: File) {

    /** Harus dipanggil dari thread IO karena membuka berkas. */
    fun newSession(operation: String): ApkLogSession {
        dir.mkdirs()
        prune(MAX_FILES - 1)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        return ApkLogSession(File(dir, "$stamp-$operation.log"))
    }

    /** Berkas log, terbaru di depan. */
    fun list(): List<File> = dir.listFiles()
        ?.filter { it.isFile && it.name.endsWith(".log") }
        ?.sortedByDescending { it.name }
        .orEmpty()

    fun read(file: File): String = file.readText().takeLast(MAX_READ_CHARS)

    private fun prune(keep: Int) {
        list().drop(keep).forEach { it.delete() }
    }

    companion object {
        const val MAX_FILES = 30
        private const val MAX_READ_CHARS = 200_000
    }
}

class ApkLogSession(val file: File) {

    private val writer: BufferedWriter = file.bufferedWriter()

    /** Aman dipanggil dari thread pembaca proses. Setiap baris langsung di-flush agar tidak hilang bila aplikasi berhenti. */
    @Synchronized
    fun line(text: String) {
        writer.write(text)
        writer.newLine()
        writer.flush()
    }

    @Synchronized
    fun close() {
        writer.close()
    }
}
