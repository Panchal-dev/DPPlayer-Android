package org.dpplayer.android.core.network

import org.dpplayer.android.core.network.util.MediaFileFilter
import org.dpplayer.android.core.network.subtitles.OnlineSubtitleClient
import org.dpplayer.android.core.network.youtube.YouTubeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkCoreUnitTest {

    @Test
    fun youTubeUrlDetectionAndNormalizationHandlesAllVariants() {
        assertTrue(YouTubeExtractor.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YouTubeExtractor.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ?t=42"))
        assertTrue(YouTubeExtractor.isYouTubeUrl("https://youtube.com/shorts/dQw4w9WgXcQ"))
        assertTrue(YouTubeExtractor.isYouTubeUrl("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(YouTubeExtractor.isYouTubeUrl("https://example.com/movie.mp4"))

        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeExtractor.normalizeUrl("https://youtu.be/dQw4w9WgXcQ?si=abc"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeExtractor.normalizeUrl("https://www.youtube.com/shorts/dQw4w9WgXcQ"),
        )
    }

    @Test
    fun httpRangeHeaderParserHandlesOpenEndedAndBoundedRanges() {
        val full = MediaFileFilter.parseRangeHeader(null, 1000L)
        assertFalse(full.isPartial)
        assertEquals(0L, full.start)
        assertEquals(999L, full.endInclusive)

        val openEnd = MediaFileFilter.parseRangeHeader("bytes=250-", 1000L)
        assertTrue(openEnd.isPartial)
        assertEquals(250L, openEnd.start)
        assertEquals(999L, openEnd.endInclusive)

        val bounded = MediaFileFilter.parseRangeHeader("bytes=100-199", 1000L)
        assertTrue(bounded.isPartial)
        assertEquals(100L, bounded.start)
        assertEquals(199L, bounded.endInclusive)
    }

    @Test
    fun mediaFilterRecognizesVideosAndAudioCorrectly() {
        assertTrue(MediaFileFilter.isPlayableMedia("Movie.1080p.mkv"))
        assertTrue(MediaFileFilter.isPlayableMedia("Track.flac"))
        assertTrue(MediaFileFilter.isAudioFile("Song.opus"))
        assertFalse(MediaFileFilter.isPlayableMedia("Notes.pdf"))
        assertEquals("video/x-matroska", MediaFileFilter.guessMimeType("clip.mkv"))
    }

    @Test
    fun onlineSubtitleCleanerStripsNoiseTags() {
        assertEquals(
            "Inception 2010",
            OnlineSubtitleClient.cleanQueryTitle("[www.site.com] Inception.2010.1080p.BluRay.x264.Dual Audio.mkv"),
        )
    }
}
