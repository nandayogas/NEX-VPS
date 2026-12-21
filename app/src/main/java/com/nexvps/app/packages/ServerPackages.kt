package com.nexvps.app.packages

data class ServerPackage(val name: String, val title: String)

/**
 * Paket server Fase 7. Semuanya dipasang lewat apk yang sama dengan package manager,
 * sehingga pratinjau dan konfirmasi tetap berlaku.
 */
object ServerPackages {
    val ALL: List<ServerPackage> = listOf(
        ServerPackage("python3", "Python 3"),
        ServerPackage("py3-pip", "pip untuk Python 3"),
        ServerPackage("nodejs", "Node.js"),
        ServerPackage("npm", "npm"),
        ServerPackage("git", "Git"),
        ServerPackage("nginx", "Nginx"),
        ServerPackage("openssh-server", "OpenSSH server (sshd)")
    )

    val names: List<String> get() = ALL.map { it.name }
}
