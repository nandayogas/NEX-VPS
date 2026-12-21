package com.nexvps.app.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths

class GuestPathTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun normalizeCannotEscapeRoot() {
        val p = GuestPath(tmp.root)
        assertEquals("/etc", p.normalize("/../../etc/"))
        assertEquals("/a/b", p.normalize("/a//./c/../b"))
    }

    @Test
    fun parentAndNameOfRoot() {
        val p = GuestPath(tmp.root)
        assertEquals("/", p.parentOf("/"))
        assertEquals("/usr", p.parentOf("/usr/bin"))
        assertEquals("bin", p.nameOf("/usr/bin"))
    }

    @Test
    fun joinRejectsSlashAndDotNames() {
        val p = GuestPath(tmp.root)
        assertThrows(IllegalArgumentException::class.java) { p.join("/", "a/b") }
        assertThrows(IllegalArgumentException::class.java) { p.join("/", "..") }
    }

    @Test
    fun absoluteSymlinkStaysInsideRootfs() {
        val root = tmp.newFolder("rootfs")
        File(root, "etc").mkdirs()
        Files.createSymbolicLink(File(root, "etc/x").toPath(), Paths.get("/../../../etc/passwd"))
        val p = GuestPath(root)
        assertEquals(File(root, "etc/passwd"), p.toHost("/etc/x"))
    }

    @Test
    fun symlinkLoopIsDetected() {
        val root = tmp.newFolder("rootfs")
        Files.createSymbolicLink(File(root, "a").toPath(), Paths.get("b"))
        Files.createSymbolicLink(File(root, "b").toPath(), Paths.get("a"))
        val p = GuestPath(root)
        assertThrows(IOException::class.java) { p.toHost("/a") }
    }
}

class GuestFileSystemTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var fs: GuestFileSystem

    @Before
    fun setUp() {
        root = tmp.newFolder("rootfs")
        File(root, "bin").mkdirs()
        File(root, "bin/busybox").writeText("x")
        File(root, "etc").mkdirs()
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n")
        Files.createSymbolicLink(File(root, "bin/sh").toPath(), Paths.get("/bin/busybox"))
        fs = GuestFileSystem(root)
    }

    @Test
    fun listsDirectoriesFirstAndHidesDotFiles() {
        File(root, ".secret").writeText("a")
        val names = fs.listDir("/", false).getOrThrow().map { it.name }
        assertEquals(listOf("bin", "etc"), names)
        val withHidden = fs.listDir("/", true).getOrThrow().map { it.name }
        assertTrue(withHidden.contains(".secret"))
    }

    @Test
    fun symlinkShowsTargetAndResolvedKind() {
        val e = fs.listDir("/bin", false).getOrThrow().first { it.name == "sh" }
        assertEquals("/bin/busybox", e.linkTarget)
        assertEquals(GuestEntry.Kind.FILE, e.kind)
        assertFalse(e.brokenLink)
    }

    @Test
    fun readsThroughGuestSymlink() {
        assertEquals("x", fs.readText("/bin/sh").getOrThrow())
    }

    @Test
    fun createRenameAndDeleteTree() {
        fs.mkdir("/", "home").getOrThrow()
        fs.createFile("/home", "a.txt").getOrThrow()
        fs.rename("/home/a.txt", "b.txt").getOrThrow()
        assertTrue(File(root, "home/b.txt").exists())
        fs.delete("/home").getOrThrow()
        assertFalse(File(root, "home").exists())
    }

    @Test
    fun refusesToTouchRoot() {
        assertTrue(fs.delete("/").isFailure)
        assertTrue(fs.rename("/", "x").isFailure)
        assertTrue(fs.chmod("/", 0x1ED).isFailure)
    }

    @Test
    fun copyKeepsSymlinksAsSymlinks() {
        fs.mkdir("/", "dst").getOrThrow()
        fs.copy("/bin", "/dst").getOrThrow()
        val link = File(root, "dst/bin/sh").toPath()
        assertTrue(Files.isSymbolicLink(link))
        assertEquals("/bin/busybox", Files.readSymbolicLink(link).toString())
    }

    @Test
    fun refusesCopyIntoItself() {
        assertTrue(fs.copy("/bin", "/bin/sub").isFailure)
    }

    @Test
    fun refusesCreatingDuplicate() {
        assertTrue(fs.createFile("/etc", "hosts").isFailure)
    }

    @Test
    fun writeTextKeepsPermissions() {
        val f = File(root, "etc/hosts")
        Files.setPosixFilePermissions(f.toPath(), GuestFileSystem.permsOf(0x1A4)) // 0644
        fs.writeText("/etc/hosts", "new").getOrThrow()
        assertEquals("new", f.readText())
        assertEquals(0x1A4, GuestFileSystem.modeOf(Files.getPosixFilePermissions(f.toPath())))
    }

    @Test
    fun rejectsBinaryForEditor() {
        File(root, "bin/busybox").writeBytes(byteArrayOf(0x7f, 0, 1))
        assertTrue(fs.readText("/bin/busybox").isFailure)
    }

    @Test
    fun chmodRoundTrips() {
        fs.chmod("/etc/hosts", 0x1ED).getOrThrow() // 0755
        assertEquals(0x1ED, GuestFileSystem.modeOf(Files.getPosixFilePermissions(File(root, "etc/hosts").toPath())))
    }

    @Test
    fun symbolicFormat() {
        assertEquals("rwxr-xr-x", GuestFileSystem.symbolic(0x1ED))
        assertEquals("rw-r--r--", GuestFileSystem.symbolic(0x1A4))
    }
}
