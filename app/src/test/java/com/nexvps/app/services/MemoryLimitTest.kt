package com.nexvps.app.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLimitTest {

    @Test
    fun parseMb_menerimaNolDanRentang() {
        assertEquals(0, MemoryLimit.parseMb("0"))
        assertEquals(128, MemoryLimit.parseMb(" 128 "))
        assertNull(MemoryLimit.parseMb("8"))
        assertNull(MemoryLimit.parseMb("5000"))
        assertNull(MemoryLimit.parseMb("abc"))
    }

    @Test
    fun exceeds_hanyaSaatBatasAktifDanTerlewati() {
        assertFalse(MemoryLimit.exceeds(200_000, 0))
        assertFalse(MemoryLimit.exceeds(20 * 1024, 20))
        assertTrue(MemoryLimit.exceeds(20 * 1024 + 1, 20))
    }

    @Test
    fun isLowRam_di_bawah15persen() {
        assertTrue(MemoryLimit.isLowRam(1000, 149))
        assertFalse(MemoryLimit.isLowRam(1000, 150))
        assertFalse(MemoryLimit.isLowRam(null, 10))
    }

    @Test
    fun rssKbFromStatus_membacaVmRss() {
        val status = "Name:\tnginx\nVmRSS:\t  12345 kB\nThreads:\t1\n"
        assertEquals(12345L, MemoryLimit.rssKbFromStatus(status))
        assertNull(MemoryLimit.rssKbFromStatus("Name:\tnginx\n"))
    }
}
