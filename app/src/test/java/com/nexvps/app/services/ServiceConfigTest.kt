package com.nexvps.app.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServiceConfigTest {

    @Test
    fun parsePort_menerimaRentangYangDiizinkan() {
        assertEquals(8080, ServiceConfig.parsePort("8080"))
        assertEquals(ServiceConfig.MIN_PORT, ServiceConfig.parsePort("1024"))
        assertEquals(ServiceConfig.MAX_PORT, ServiceConfig.parsePort(" 65535 "))
    }

    @Test
    fun parsePort_menolakPortDiBawah1024AtauKosong() {
        assertNull(ServiceConfig.parsePort("80"))
        assertNull(ServiceConfig.parsePort("22"))
        assertNull(ServiceConfig.parsePort("70000"))
        assertNull(ServiceConfig.parsePort(""))
        assertNull(ServiceConfig.parsePort("abc"))
    }

    @Test
    fun parsePid_menolakNilaiNonPositif() {
        assertEquals(1234, ServiceConfig.parsePid("1234\n"))
        assertNull(ServiceConfig.parsePid("0"))
        assertNull(ServiceConfig.parsePid("-5"))
        assertNull(ServiceConfig.parsePid(""))
    }

    @Test
    fun rewriteNginxListen_menggantiSemuaBarisListenDanMempertahankanOpsi() {
        val input = """
            server {
                listen 80 default_server;
                listen [::]:80 default_server;
                server_name _;
            }
        """.trimIndent()

        val out = ServiceConfig.rewriteNginxListen(input, 8080)

        assertEquals(
            """
            server {
                listen 8080 default_server;
                listen [::]:8080 default_server;
                server_name _;
            }
            """.trimIndent(),
            out
        )
    }

    @Test
    fun rewriteSshdPort_menggantiBarisYangDikomentari() {
        val input = "#Port 22\nPermitRootLogin prohibit-password\n"

        val out = ServiceConfig.rewriteSshdPort(input, 2222)

        assertEquals("Port 2222\nPermitRootLogin prohibit-password\n", out)
    }

    @Test
    fun rewriteSshdPort_menambahkanBarisBilaTidakAda() {
        val input = "PermitRootLogin prohibit-password\n"

        val out = ServiceConfig.rewriteSshdPort(input, 2222)

        assertEquals("PermitRootLogin prohibit-password\nPort 2222\n", out)
    }
}
