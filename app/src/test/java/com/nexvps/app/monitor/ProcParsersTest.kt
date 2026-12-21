package com.nexvps.app.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProcParsersTest {

    @Test
    fun meminfoReadsTotalAndAvailable() {
        val m = ProcParsers.parseMemInfo("MemTotal:        3906808 kB\nMemAvailable:    1234567 kB\n")
        assertEquals(3906808L, m["MemTotal"])
        assertEquals(1234567L, m["MemAvailable"])
    }

    @Test
    fun cpuTicksSumsAndIdle() {
        val c = ProcParsers.parseCpuTicks("cpu  100 20 30 400 50 0 5 0 0 0\ncpu0 1 2 3 4\n")!!
        assertEquals(605L, c.total)
        assertEquals(450L, c.idle)
    }

    @Test
    fun cpuTicksMissingLineReturnsNull() {
        assertNull(ProcParsers.parseCpuTicks("intr 1 2 3\n"))
    }

    @Test
    fun uptimeTakesFirstValue() {
        assertEquals(12345.67, ProcParsers.parseUptimeSeconds("12345.67 98765.43\n")!!, 0.001)
    }

    @Test
    fun statusParsesNameStateUidAndRss() {
        val s = ProcParsers.parseStatus(
            "Name:\tsh\nState:\tS (sleeping)\nUid:\t10232\t10232\t10232\t10232\nVmRSS:\t   2048 kB\nThreads:\t1\n"
        )!!
        assertEquals("sh", s.name)
        assertEquals("S", s.state)
        assertEquals(10232, s.effectiveUid)
        assertEquals(2048L, s.rssKb)
        assertEquals(1, s.threads)
    }

    @Test
    fun statHandlesParenthesesInName() {
        val st = ProcParsers.parseStat(
            "1234 (my (app)) S 1 1234 1234 0 -1 4194560 100 0 0 0 55 45 0 0 20 0 3 0 9876 1000 200"
        )!!
        assertEquals('S', st.state)
        assertEquals(55L, st.utime)
        assertEquals(45L, st.stime)
        assertEquals(9876L, st.startTicks)
    }

    @Test
    fun statTooShortReturnsNull() {
        assertNull(ProcParsers.parseStat("1 (x) S 1 2"))
    }
}
