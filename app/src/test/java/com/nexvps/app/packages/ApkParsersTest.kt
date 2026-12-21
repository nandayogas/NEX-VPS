package com.nexvps.app.packages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkParsersTest {

    @Test
    fun splitsNameAndVersionWithRevision() {
        assertEquals("python3" to "3.12.7-r0", ApkParsers.splitNameVersion("python3-3.12.7-r0"))
        assertEquals("libstdc++" to "14.2.0-r4", ApkParsers.splitNameVersion("libstdc++-14.2.0-r4"))
    }

    @Test
    fun nameWithDigitSegmentKeepsFullName() {
        assertEquals("py3-6-foo" to "1.0-r0", ApkParsers.splitNameVersion("py3-6-foo-1.0-r0"))
    }

    @Test
    fun tokenWithoutRevisionIsRejected() {
        assertNull(ApkParsers.splitNameVersion("nginx"))
        assertNull(ApkParsers.splitNameVersion("[installed]"))
    }

    @Test
    fun parsesSearchOutputWithDescriptions() {
        val out = """
            nginx-1.26.2-r0 - HTTP and reverse proxy server
            nginx-mod-http-image-filter-1.26.2-r0 - Image filter module - with a dash - inside
            garbage line without separator
        """.trimIndent()
        val hits = ApkParsers.parseSearch(out)
        assertEquals(2, hits.size)
        assertEquals(SearchHit("nginx", "1.26.2-r0", "HTTP and reverse proxy server"), hits[0])
        assertEquals("nginx-mod-http-image-filter", hits[1].name)
        assertEquals("Image filter module - with a dash - inside", hits[1].description)
    }

    @Test
    fun parsesInstalledListWithOrigin() {
        val out = """
            busybox-1.37.0-r0 aarch64 {busybox} (GPL-2.0-only) [installed]
            alpine-baselayout-3.6.5-r0 aarch64 {alpine-baselayout} (GPL-2.0-only) [installed]
            musl-1.2.5-r8 aarch64 {musl} (MIT) [installed]
        """.trimIndent()
        val list = ApkParsers.parseInstalled(out)
        assertEquals(3, list.size)
        assertEquals(InstalledPackage("busybox", "1.37.0-r0", "busybox"), list[0])
        assertEquals("musl", list[2].name)
    }

    @Test
    fun parsesProgressStepsFromInstallOutput() {
        val step = ApkParsers.parseStep("(2/5) Installing nginx (1.26.2-r0)")
        assertEquals(ApkStep(2, 5, "Installing", "nginx"), step)
    }

    @Test
    fun parsesUpgradeStepWithArrow() {
        val step = ApkParsers.parseStep("(1/3) Upgrading busybox (1.37.0-r0 -> 1.37.0-r1)")
        assertEquals(ApkStep(1, 3, "Upgrading", "busybox"), step)
    }

    @Test
    fun ignoresNonProgressLines() {
        assertNull(ApkParsers.parseStep("fetch https://dl-cdn.alpinelinux.org/alpine/v3.21/main/aarch64/APKINDEX.tar.gz"))
        assertNull(ApkParsers.parseStep("OK: 12 MiB in 20 packages"))
    }

    @Test
    fun planDeduplicatesByName() {
        val out = """
            (1/3) Installing libgcc (14.2.0-r4)
            (2/3) Installing nginx (1.26.2-r0)
            (3/3) Installing nginx (1.26.2-r0)
        """.trimIndent()
        val plan = ApkParsers.parsePlan(out)
        assertEquals(listOf("libgcc", "nginx"), plan.steps.map { it.name })
    }

    @Test
    fun validNamesAreAccepted() {
        assertTrue(ApkParsers.isValidName("nginx"))
        assertTrue(ApkParsers.isValidName("libstdc++"))
        assertTrue(ApkParsers.isValidName("py3-pip"))
        assertTrue(ApkParsers.isValidName("node.js"))
    }

    @Test
    fun invalidNamesAreRejected() {
        assertFalse(ApkParsers.isValidName(""))
        assertFalse(ApkParsers.isValidName("-d"))
        assertFalse(ApkParsers.isValidName("a b"))
        assertFalse(ApkParsers.isValidName("x'; rm -rf /"))
        assertFalse(ApkParsers.isValidName("nginx=1.0"))
    }

    @Test
    fun installCommandIncludesSimulateFlagOnlyWhenAsked() {
        assertEquals(
            "apk add --no-cache --simulate 'nginx'",
            ApkCommands.change(ApkAction.INSTALL, listOf("nginx"), simulate = true)
        )
        assertEquals(
            "apk add --no-cache 'nginx' 'curl'",
            ApkCommands.change(ApkAction.INSTALL, listOf("nginx", "curl"), simulate = false)
        )
    }

    @Test
    fun removeAndUpgradeCommands() {
        assertEquals("apk del --simulate 'nginx'", ApkCommands.change(ApkAction.REMOVE, listOf("nginx"), simulate = true))
        assertEquals("apk upgrade", ApkCommands.change(ApkAction.UPGRADE, emptyList(), simulate = false))
        assertEquals("apk upgrade --simulate", ApkCommands.change(ApkAction.UPGRADE, emptyList(), simulate = true))
    }

    @Test
    fun searchQuoteEscapesSingleQuote() {
        assertEquals("'it'\\''s'", ApkCommands.quote("it's"))
    }

    @Test
    fun protectedPackagesIncludeBaseSystem() {
        assertTrue("busybox" in ApkCommands.PROTECTED)
        assertTrue("musl" in ApkCommands.PROTECTED)
        assertTrue("apk-tools" in ApkCommands.PROTECTED)
    }
}
