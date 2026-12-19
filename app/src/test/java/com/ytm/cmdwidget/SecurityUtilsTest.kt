package com.ytm.cmdwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SecurityUtilsTest {

    @Test
    fun isValidYoutubeVideoId_acceptsOnlyStandard11CharIds() {
        assertTrue(SecurityUtils.isValidYoutubeVideoId("E0ozmU9cJDg"))
        assertTrue(SecurityUtils.isValidYoutubeVideoId("u9Dg-g7t2l4"))
        assertFalse(SecurityUtils.isValidYoutubeVideoId(null))
        assertFalse(SecurityUtils.isValidYoutubeVideoId(""))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("abc&list=evil"))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("../../etc/passwd"))
        assertFalse(SecurityUtils.isValidYoutubeVideoId("too_short"))
    }

    @Test
    fun isSafeHttpsUrlSyntax_blocksCleartextAndPrivateHosts() {
        assertTrue(SecurityUtils.isSafeHttpsUrlSyntax("https://api.deezer.com/genre"))
        assertTrue(SecurityUtils.isSafeHttpsUrlSyntax("https://i.ytimg.com/vi/E0ozmU9cJDg/mqdefault.jpg"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("http://api.deezer.com/genre"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("file:///etc/passwd"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://localhost/admin"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://127.0.0.1/secret"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://169.254.169.254/latest/meta-data/"))
        assertFalse(SecurityUtils.isSafeHttpsUrlSyntax("https://192.168.1.1/router"))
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
        } finally {
            baseDir.deleteRecursively()
        }
    }
}
