package com.ytm.cmdwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAndRoutingTest {

    @Test
    fun webSearchUrlFor_buildsCorrectUrlForAllSixStreamingServices() {
        val title = "Master of Puppets"
        val artist = "Metallica"

        assertEquals(
            "https://open.spotify.com/search/Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor("com.spotify.music", title, artist, "dzr_abc123")
        )
        assertEquals(
            "https://www.deezer.com/search/Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor("deezer.android.app", title, artist, "dzr_abc123")
        )
        assertFalse(
            YtmPlaybackController.webSearchUrlFor("deezer.android.app", title, artist, "dzr_abc123")
                .contains("dzr_")
        )
        assertEquals(
            "https://listen.tidal.com/search?q=Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor("com.aspiro.tidal", title, artist, "dzr_abc123")
        )
        assertEquals(
            "https://play.qobuz.com/search?q=Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor("com.qobuz.music", title, artist, "dzr_abc123")
        )
        assertEquals(
            "https://music.apple.com/search?term=Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor("com.apple.android.music", title, artist, "dzr_abc123")
        )
        assertEquals(
            "https://music.youtube.com/watch?v=E0ozmU9cJDg",
            YtmPlaybackController.webSearchUrlFor(TrackConstants.YTM_PACKAGE, title, artist, "E0ozmU9cJDg")
        )
        assertEquals(
            "https://music.youtube.com/search?q=Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor(TrackConstants.YTM_PACKAGE, title, artist, "dzr_abc123")
        )
        assertEquals(
            "https://music.youtube.com/search?q=Metallica+Master+of+Puppets",
            YtmPlaybackController.webSearchUrlFor(TrackConstants.YTM_PACKAGE, title, artist, "evil&list=1")
        )
    }

    @Test
    fun deezerSyntheticTrackId_isDeterministicPrefixedAndExternal() {
        val id1 = DeezerRecommendationEngine.syntheticTrackId("Take Five", "Dave Brubeck")
        val id2 = DeezerRecommendationEngine.syntheticTrackId("Take Five", "Dave Brubeck")
        val idOther = DeezerRecommendationEngine.syntheticTrackId("Blue Rondo", "Dave Brubeck")

        assertEquals(id1, id2)
        assertNotEquals(id1, idOther)
        assertTrue(id1.startsWith(DeezerRecommendationEngine.ID_PREFIX))
        assertEquals(DeezerRecommendationEngine.ID_PREFIX.length + 12, id1.length)
        assertTrue(DeezerRecommendationEngine.isExternalRecId(id1))
        assertFalse(DeezerRecommendationEngine.isExternalRecId("E0ozmU9cJDg"))
    }

    @Test
    fun backupFolderStatus_formatsNeverAndLocalizedTimestamps() {
        val empty = BackupFolderStatus()
        assertEquals("Jamais synchronisé", empty.formattedLastSync())
        assertEquals(AppI18n.strings(AppLanguage.EN).neverSynced, empty.formattedLastSync(AppI18n.strings(AppLanguage.EN)))
        assertEquals(AppI18n.strings(AppLanguage.ZH).neverSynced, empty.formattedLastSync(AppI18n.strings(AppLanguage.ZH)))

        val synced = BackupFolderStatus(lastSyncedAtMs = 1_700_000_000_000L)
        val frText = synced.formattedLastSync(AppI18n.strings(AppLanguage.FR))
        val enText = synced.formattedLastSync(AppI18n.strings(AppLanguage.EN))
        assertTrue(frText.startsWith("Sauvegardé le "))
        assertTrue(enText.startsWith("Saved on "))
    }
}
