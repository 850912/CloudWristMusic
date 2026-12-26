package com.cloudwrist.music

import com.cloudwrist.music.remote.RemotePosterRequest
import com.cloudwrist.music.ui.PosterFontStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePosterRequestTest {
    @Test
    fun wearPosterFontShortLabelsAreCompactAndUnique() {
        val entries = PosterFontStyle.entries
        assertEquals(3, entries.size)
        val shortLabels = entries.map { it.shortLabel }
        assertEquals(entries.size, shortLabels.toSet().size)
        shortLabels.forEach { label ->
            assertTrue("Wear OS font shortLabel should be <= 3 chars: $label", label.length in 2..3)
        }
    }

    @Test
    fun remotePosterRequestPreservesWatchSelectionFields() {
        val req = RemotePosterRequest(
            requestId = "req-test-001",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            cloudSongId = 186016L,
            positionMs = 42_500L,
            selectedLineTexts = listOf("故事的小黄花", "从出生那年就飘着"),
            selectedLineTimesMs = listOf(28_000L, 32_000L),
            bgStyle = "FESTIVAL",
            festivalId = "spring_festival",
            fontStyle = PosterFontStyle.EASTERN_SERIF.name,
            aspectRatio = "PORTRAIT_3_4",
            exportMode = "STATIC_IMAGE",
            includeTranslation = false,
            includeRomanization = true,
            includeQr = true,
            cardShadow = true,
            autoSave = true,
        )
        assertEquals("晴天", req.title)
        assertEquals("周杰伦", req.artist)
        assertEquals(2, req.selectedLineTexts.size)
        assertEquals(PosterFontStyle.EASTERN_SERIF.name, req.fontStyle)
        assertTrue(req.autoSave)
    }
}
