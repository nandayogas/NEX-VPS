package com.nexvps.app.monitor

/**
 * Parser murni untuk isi berkas /proc. Tidak menyentuh filesystem sehingga bisa diuji unit tanpa perangkat.
 */
object ProcParsers {

    /** USER_HZ. Nilai 100 adalah standar Linux dan Android ARM64. */
    const val TICKS_PER_SEC = 100.0

    private val whitespace = Regex("\\s+")

    data class CpuTicks(val total: Long, val idle: Long)

    data class ProcStat(val state: Char, val utime: Long, val stime: Long, val startTicks: Long)

    data class ProcStatus(
        val name: String,
        val state: String,
        val effectiveUid: Int,
        val rssKb: Long,
        val threads: Int
    )

    /** Mengembalikan nilai dalam kB, misalnya "MemTotal" -> 3906808. */
    fun parseMemInfo(text: String): Map<String, Long> {
        val result = HashMap<String, Long>()
        for (line in text.lineSequence()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val value = line.substring(colon + 1).trim().split(whitespace).firstOrNull()?.toLongOrNull() ?: continue
            result[line.substring(0, colon).trim()] = value
        }
        return result
    }

    /** Baris pertama /proc/stat: cpu user nice system idle iowait irq softirq steal ... */
    fun parseCpuTicks(text: String): CpuTicks? {
        val line = text.lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return null
        val values = line.trim().split(whitespace).drop(1).mapNotNull { it.toLongOrNull() }
        if (values.size < 4) return null
        val total = values.take(8).sum()
        val idle = values[3] + (values.getOrNull(4) ?: 0L)
        return CpuTicks(total, idle)
    }

    fun parseUptimeSeconds(text: String): Double? =
        text.trim().split(whitespace).firstOrNull()?.toDoubleOrNull()

    fun parseStatus(text: String): ProcStatus? {
        var name: String? = null
        var state: String? = null
        var uid: Int? = null
        var rss = 0L
        var threads = 0
        for (line in text.lineSequence()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon)
            val value = line.substring(colon + 1).trim()
            when (key) {
                "Name" -> name = value
                "State" -> state = value.substringBefore(' ')
                "Uid" -> uid = value.split(whitespace).getOrNull(1)?.toIntOrNull()
                "VmRSS" -> rss = value.split(whitespace).firstOrNull()?.toLongOrNull() ?: 0L
                "Threads" -> threads = value.toIntOrNull() ?: 0
            }
        }
        if (name == null || state == null || uid == null) return null
        return ProcStatus(name, state, uid, rss, threads)
    }

    /**
     * Format /proc/[pid]/stat: nama proses dalam kurung bisa mengandung spasi atau ')',
     * jadi field dihitung setelah ')' terakhir.
     */
    fun parseStat(text: String): ProcStat? {
        val close = text.lastIndexOf(')')
        if (close < 0 || close + 2 > text.length) return null
        val f = text.substring(close + 2).trim().split(whitespace)
        if (f.size < 20) return null
        val state = f[0].firstOrNull() ?: return null
        val utime = f[11].toLongOrNull() ?: return null
        val stime = f[12].toLongOrNull() ?: return null
        val start = f[19].toLongOrNull() ?: return null
        return ProcStat(state, utime, stime, start)
    }
}
