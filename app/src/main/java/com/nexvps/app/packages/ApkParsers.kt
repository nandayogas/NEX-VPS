package com.nexvps.app.packages

/**
 * Parser output apk dan penyusun perintah. Tidak bergantung pada Android, sehingga bisa diuji unit.
 *
 * Format yang dipakai (apk-tools 2.x, Alpine 3.21):
 * - `apk search -v -d` : `nginx-1.26.2-r0 - HTTP and reverse proxy server`
 * - `apk list -I`      : `busybox-1.37.0-r0 aarch64 {busybox} (GPL-2.0-only) [installed]`
 * - progres instalasi  : `(2/5) Installing nginx (1.26.2-r0)`
 */
object ApkParsers {

    private val NAME_VERSION = Regex("""^(.+)-(\d\S*-r\d+)$""")
    private val SEARCH_LINE = Regex("""^(\S+) - (.*)$""")
    private val STEP = Regex("""\((\d+)/(\d+)\)\s+(\S+)\s+(\S+)""")
    private val ORIGIN = Regex("""\{([^}]*)\}""")
    private val PACKAGE_NAME = Regex("""[A-Za-z0-9][A-Za-z0-9._+-]{0,127}""")

    private const val RAW_TAIL_CHARS = 1_500

    /**
     * Memisahkan `nama-versi` menjadi nama dan versi. Versi apk selalu diakhiri `-rN`, jadi pencocokan
     * greedy pada nama menghasilkan pemisahan yang benar bahkan untuk nama yang berisi angka, misalnya `py3-6-foo-1.0-r0`.
     */
    fun splitNameVersion(token: String): Pair<String, String>? {
        val m = NAME_VERSION.matchEntire(token) ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    fun parseSearch(output: String): List<SearchHit> = output.lineSequence().mapNotNull { raw ->
        val m = SEARCH_LINE.matchEntire(raw.trim()) ?: return@mapNotNull null
        val (name, version) = splitNameVersion(m.groupValues[1]) ?: return@mapNotNull null
        SearchHit(name = name, version = version, description = m.groupValues[2].trim())
    }.toList()

    fun parseInstalled(output: String): List<InstalledPackage> = output.lineSequence().mapNotNull { raw ->
        val line = raw.trim()
        val token = line.substringBefore(' ')
        val (name, version) = splitNameVersion(token) ?: return@mapNotNull null
        val origin = ORIGIN.find(line)?.groupValues?.get(1)?.ifEmpty { null }
        InstalledPackage(name = name, version = version, origin = origin)
    }.toList()

    fun parseStep(line: String): ApkStep? {
        val m = STEP.find(line) ?: return null
        val (index, total, verb, name) = m.destructured
        return ApkStep(index.toInt(), total.toInt(), verb, name)
    }

    /** Mengumpulkan langkah dari output pratinjau. Paket yang muncul dua kali hanya dihitung sekali. */
    fun parsePlan(output: String): ApkPlan {
        val steps = output.lineSequence()
            .mapNotNull { parseStep(it.trim()) }
            .distinctBy { it.name }
            .toList()
        return ApkPlan(steps = steps, rawTail = output.trimEnd().takeLast(RAW_TAIL_CHARS))
    }

    /** Nama paket dan kata kunci pencarian. Harus diawali huruf atau angka, sehingga tidak bisa dibaca sebagai opsi apk. */
    fun isValidName(value: String): Boolean = PACKAGE_NAME.matches(value)
}

object ApkCommands {

    const val UPDATE = "apk update"
    const val LIST_INSTALLED = "apk list -I"

    /**
     * Paket inti sistem. Menghapusnya membuat rootfs tidak bisa dipakai, jadi tombol Hapus dinonaktifkan.
     */
    val PROTECTED = setOf(
        "musl",
        "busybox",
        "apk-tools",
        "alpine-baselayout",
        "alpine-keys",
        "alpine-release"
    )

    fun search(query: String): String = "apk search -v -d ${quote(query)}"

    /**
     * Perintah untuk pasang, hapus, atau tingkatkan. Dengan [simulate] true, apk hanya menghitung perubahan
     * dan tidak mengubah sistem. Upgrade tidak menerima nama, sehingga semua paket yang terpasang diperiksa.
     */
    fun change(action: ApkAction, names: List<String>, simulate: Boolean): String {
        val sim = if (simulate) " --simulate" else ""
        val list = names.joinToString(" ") { quote(it) }
        return when (action) {
            ApkAction.INSTALL -> "apk add --no-cache$sim $list"
            ApkAction.REMOVE -> "apk del$sim $list"
            ApkAction.UPGRADE -> "apk upgrade$sim"
        }.trimEnd()
    }

    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
