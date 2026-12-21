package com.nexvps.app.services

/**
 * Aturan batas memori. Tidak bergantung pada Android, sehingga bisa diuji unit.
 */
object MemoryLimit {

    const val MIN_MB = 16
    const val MAX_MB = 4096

    /** 0 berarti tanpa batas. */
    fun parseMb(text: String): Int? {
        val value = text.trim().toIntOrNull() ?: return null
        return if (value == 0 || value in MIN_MB..MAX_MB) value else null
    }

    /** Ketersediaan RAM di bawah 15% dari total dianggap rendah. */
    fun isLowRam(totalKb: Long?, availableKb: Long?): Boolean =
        totalKb != null && availableKb != null && totalKb > 0 && availableKb * 100 < totalKb * 15

    fun rssKbFromStatus(text: String): Long? =
        Regex("""(?m)^VmRSS:\s+(\d+)""").find(text)?.groupValues?.get(1)?.toLongOrNull()

    fun exceeds(rssKb: Long, limitMb: Int): Boolean = limitMb > 0 && rssKb > limitMb * 1024L
}
