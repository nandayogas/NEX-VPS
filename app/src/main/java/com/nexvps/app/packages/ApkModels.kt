package com.nexvps.app.packages

enum class ApkAction(val label: String) {
    INSTALL("Pemasangan"),
    REMOVE("Penghapusan"),
    UPGRADE("Peningkatan")
}

data class InstalledPackage(
    val name: String,
    val version: String,
    val origin: String?
)

data class SearchHit(
    val name: String,
    val version: String,
    val description: String,
    val installed: Boolean = false
)

/** Satu baris progres dari apk, misalnya `(2/5) Installing nginx (1.26.2-r0)`. */
data class ApkStep(
    val index: Int,
    val total: Int,
    val verb: String,
    val name: String
)

/** Hasil pratinjau `apk ... --simulate`. [rawTail] adalah ekor output asli, ditampilkan apa adanya. */
data class ApkPlan(
    val steps: List<ApkStep>,
    val rawTail: String
)

/** Operasi yang menunggu konfirmasi pengguna. [plan] null berarti pratinjau masih berjalan. */
data class PendingAction(
    val action: ApkAction,
    val names: List<String>,
    val plan: ApkPlan? = null,
    val error: String? = null
)
