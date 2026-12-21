package com.nexvps.app.runtime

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

    fun guestArgs(paths: RuntimePaths, guestCommand: List<String>): List<String> = listOf(
        paths.prootBinary.absolutePath,
        "-0",
        "--link2symlink",
        "-r", paths.rootfsDir.absolutePath,
        "-b", "/dev",
        "-b", "/proc",
        "-w", "/root",
        "/usr/bin/env", "-i",
        "HOME=/root",
        "TERM=xterm-256color",
        "LANG=C.UTF-8",
        "PATH=${RuntimeConfig.GUEST_PATH}"
    ) + guestCommand
}
