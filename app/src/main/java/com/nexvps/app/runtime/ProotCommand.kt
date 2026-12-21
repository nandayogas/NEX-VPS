package com.nexvps.app.runtime

import java.io.File

/**
 * Susunan argumen PRoot dan environment, dipakai bersama oleh runner perintah dan sesi terminal.
 */
object ProotCommand {

    fun hostEnv(paths: RuntimePaths): List<String> = listOf(
        "PROOT_LOADER=${paths.prootLoader.absolutePath}",
        "PROOT_TMP_DIR=${paths.tmpDir.absolutePath}",
        "LD_LIBRARY_PATH=${paths.nativeLibDir.absolutePath}",
        "PATH=/system/bin:/system/xbin"
    )

    /**
     * [extraBinds] memetakan folder host ke path guest, misalnya folder PID layanan ke /run/nex.
     */
    fun guestArgs(
        paths: RuntimePaths,
        guestCommand: List<String>,
        extraBinds: List<Pair<File, String>> = emptyList()
    ): List<String> {
        val binds = extraBinds.flatMap { (host, guest) -> listOf("-b", "${host.absolutePath}:$guest") }
        return listOf(
            paths.prootBinary.absolutePath,
            "-0",
            "--link2symlink",
            "-r", paths.rootfsDir.absolutePath,
            "-b", "/dev",
            "-b", "/proc"
        ) + binds + listOf(
            "-w", "/root",
            "/usr/bin/env", "-i",
            "HOME=/root",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "PATH=${RuntimeConfig.GUEST_PATH}"
        ) + guestCommand
    }
}
