package com.nexvps.app.services

/**
 * Aturan konfigurasi layanan. Tidak bergantung pada Android, sehingga bisa diuji unit.
 */
object ServiceConfig {

    /** Di bawah 1024 kernel menolak bind dari uid aplikasi, jadi port default 22 dan 80 tidak dipakai. */
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535

    private val NGINX_LISTEN = Regex("""(?m)^(\s*listen\s+(?:\[::\]:)?)\d+""")
    private val SSHD_PORT = Regex("""(?m)^#?\s*Port\s+\d+""")

    fun parsePort(text: String): Int? =
        text.trim().toIntOrNull()?.takeIf { it in MIN_PORT..MAX_PORT }

    fun parsePid(text: String): Int? =
        text.trim().toIntOrNull()?.takeIf { it > 0 }

    /**
     * Mengganti port di setiap baris `listen`, termasuk bentuk IPv6 `[::]:80`.
     * Opsi lain pada baris, misalnya default_server, tetap dibiarkan.
     */
    fun rewriteNginxListen(conf: String, port: Int): String =
        NGINX_LISTEN.replace(conf) { m -> m.groupValues[1] + port }

    /**
     * Mengganti baris Port di sshd_config, termasuk yang masih dikomentari.
     * Bila tidak ada, baris Port ditambahkan di akhir berkas.
     */
    fun rewriteSshdPort(conf: String, port: Int): String =
        if (SSHD_PORT.containsMatchIn(conf)) {
            SSHD_PORT.replaceFirst(conf, "Port $port")
        } else {
            conf.trimEnd() + "\nPort $port\n"
        }
}
