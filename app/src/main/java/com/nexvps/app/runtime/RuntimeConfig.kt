package com.nexvps.app.runtime

object RuntimeConfig {
    // Ganti ke versi terbaru dari https://alpinelinux.org/downloads/ bila perlu.
    // Cek juga file .sha256 di mirror yang sama.
    const val ALPINE_BRANCH = "v3.21"
    const val ALPINE_VERSION = "3.21.0"

    private const val BASE_URL = "https://dl-cdn.alpinelinux.org/alpine/$ALPINE_BRANCH/releases/aarch64"
    const val ROOTFS_FILE = "alpine-minirootfs-$ALPINE_VERSION-aarch64.tar.gz"
    const val ROOTFS_URL = "$BASE_URL/$ROOTFS_FILE"
    const val ROOTFS_SHA256_URL = "$ROOTFS_URL.sha256"

    const val GUEST_PATH = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
}
