package com.nexvps.app.runtime

import android.content.Context
import java.io.File

/**
 * Lokasi file runtime. Binary PRoot dan loader diambil dari nativeLibraryDir (jniLibs yang dipasang saat install APK).
 */
class RuntimePaths(context: Context) {
    val runtimeDir: File = File(context.filesDir, "runtime")
    val rootfsDir: File = File(runtimeDir, "rootfs")
    val downloadsDir: File = File(runtimeDir, "downloads")
    val tmpDir: File = File(runtimeDir, "tmp")
    val rootfsArchive: File = File(downloadsDir, RuntimeConfig.ROOTFS_FILE)

    val nativeLibDir: File = File(context.applicationInfo.nativeLibraryDir)
    val prootBinary: File = File(nativeLibDir, "libproot.so")
    val prootLoader: File = File(nativeLibDir, "libproot-loader.so")

    fun ensureDirs() {
        listOf(runtimeDir, downloadsDir, tmpDir).forEach { it.mkdirs() }
    }

    fun isRootfsInstalled(): Boolean = File(rootfsDir, "etc/alpine-release").isFile
}
