package com.nexvps.app.runtime

import java.io.File

/**
 * Penyiapan guest yang dipakai beberapa fitur, misalnya terminal dan package manager.
 */
object GuestSetup {

    /**
     * Minirootfs Alpine tidak punya resolv.conf, sehingga DNS tidak bekerja sampai file ini dibuat.
     * File yang sudah ada tidak ditimpa, supaya pengaturan yang dibuat pengguna tetap terjaga.
     */
    fun ensureDns(paths: RuntimePaths) {
        val resolv = File(paths.rootfsDir, "etc/resolv.conf")
        if (resolv.isFile && resolv.length() > 0L) return
        resolv.parentFile?.mkdirs()
        resolv.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
    }
}
