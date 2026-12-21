package com.nexvps.app.services

/**
 * Definisi satu layanan. [command] dijalankan di dalam guest. Skripnya menulis PID-nya sendiri
 * ke /run/nex/<id>.pid, lalu `exec` menggantikan shell dengan layanan, sehingga PID itu adalah PID layanan.
 */
data class ServiceSpec(
    val id: String,
    val title: String,
    val packageName: String,
    /** Lokasi binary relatif terhadap rootfs. Dipakai untuk menentukan apakah paket sudah terpasang. */
    val binaryPath: String,
    val defaultPort: Int,
    /** Teks yang harus ada di cmdline proses agar PID dianggap masih milik layanan ini. */
    val processMarker: String,
    val command: String
)

object Services {
    val NGINX = ServiceSpec(
        id = "nginx",
        title = "Nginx",
        packageName = "nginx",
        binaryPath = "usr/sbin/nginx",
        defaultPort = 8080,
        processMarker = "nginx",
        command = "echo \$\$ > /run/nex/nginx.pid && mkdir -p /run/nginx && exec nginx -g 'daemon off;'"
    )

    val SSHD = ServiceSpec(
        id = "sshd",
        title = "SSH server",
        packageName = "openssh-server",
        binaryPath = "usr/sbin/sshd",
        defaultPort = 2222,
        processMarker = "sshd",
        command = "echo \$\$ > /run/nex/sshd.pid && mkdir -p /run/sshd && exec /usr/sbin/sshd -D -e"
    )

    val ALL: List<ServiceSpec> = listOf(NGINX, SSHD)
}
