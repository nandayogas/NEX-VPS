package com.nexvps.app.runtime

/**
 * Jembatan ke pty_jni.c. Library nexpty dibangun oleh CMake saat build APK.
 */
object NativePty {

    init {
        System.loadLibrary("nexpty")
    }

    @JvmStatic
    external fun start(
        exe: String,
        args: Array<String>,
        env: Array<String>,
        cwd: String,
        rows: Int,
        cols: Int,
        pidOut: IntArray
    ): Int

    @JvmStatic
    external fun resize(fd: Int, rows: Int, cols: Int)

    @JvmStatic
    external fun waitFor(pid: Int): Int

    @JvmStatic
    external fun kill(pid: Int, signal: Int)
}
