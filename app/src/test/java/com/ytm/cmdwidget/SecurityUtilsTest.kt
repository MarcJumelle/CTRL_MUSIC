package com.ytm.cmdwidget

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class SecurityUtilsTest {

    @Test
    fun isValidYoutubeVideoId_acceptsOnlyStandard11CharIds() {
        assertTrue(SecurityUtils.isValidYoutubeVideoId("E0ozmU9cJDg"))
        assertTrue(SecurityUtils.isValidYoutubeVideoId("u9Dg-g7t2l4"))
        assertTrue(SecurityUtils.isValidYoutubeVideoId("  E0ozmU9cJDg  "))
        assertFalse(SecurityUtils.isValidYoutubeVideoId(null))
        assertFalse(SecurityUtils.isValidYoutubeVideoId(""))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("abc&list=evil"))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("../../etc/passwd"))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("too_short"))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("way_too_long_video_id"))
    }

    @Test
    fun isSafeHttpsUrlSyntax_blocksCleartextAndPrivateHosts() {
        assertTrue(SecurityUtils.isSafeHttpsUrlSyntax("https://api.deezer.com/genre"))
        assertTrue(SecurityUtils.isSafeHttpsUrlSyntax("https://i.ytimg.com/vi/E0ozmU9cJDg/mqdefault.jpg"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax(null))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax(""))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("not a url at all"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("http://api.deezer.com/genre"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("file:///etc/passwd"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("javascript:alert(1)"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://localhost/admin"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://metadata.google.internal/computeMetadata/v1/"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://printer.local/status"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://127.0.0.1/secret"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://0.0.0.0/secret"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://[::1]/secret"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://169.254.169.254/latest/meta-data/"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://192.168.1.1/router"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://172.16.0.10/internal"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://172.31.255.254/internal"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://10.0.0.1/internal"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://user:pass@api.deezer.com/genre"))
    }

    @Test
    fun safeCacheFile_confinesPathInsideBaseDirectory() {
        val baseDir = File(System.getProperty("java.io.tmpdir"), "ctrl_music_test_cache").apply { mkdirs() }
        try {
            val safe = SecurityUtils.safeCacheFile(baseDir, "art_", "../../evil/path", ".jpg")
            assertTrue(safe.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
            assertEquals("art_______evil_path.jpg", safe.name)

            val blankKey = SecurityUtils.safeCacheFile(baseDir, "art_", "   ", ".jpg")
            assertTrue(blankKey.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
            assertEquals("art____.jpg", blankKey.name)

            val emptyKey = SecurityUtils.safeCacheFile(baseDir, "art_", "", ".jpg")
            assertTrue(emptyKey.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
            assertEquals("art_unknown.jpg", emptyKey.name)
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun readBytesWithLimit_readsWithinCapAndRejectsOverflow() {
        val payload = "CTRL_MUSIC_OK".toByteArray(Charsets.UTF_8)
        assertArrayEquals(payload, SecurityUtils.readBytesWithLimit(ByteArrayInputStream(payload), payload.size))
        assertArrayEquals(payload, SecurityUtils.readBytesWithLimit(ByteArrayInputStream(payload), payload.size + 10))
        assertNull(SecurityUtils.readBytesWithLimit(ByteArrayInputStream(payload), payload.size - 1))
    }
}
