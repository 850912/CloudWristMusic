package com.cloudwrist.music.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricSharePosterQuoteTest {

    @Test
    fun stripsRedundantLeadingAndTrailingQuotes() {
        assertEquals("听完这首歌想起了夏天", sanitizePosterQuoteBody("“听完这首歌想起了夏天”"))
        assertEquals("听完这首歌想起了夏天", sanitizePosterQuoteBody("““听完这首歌想起了夏天””"))
        assertEquals("晚风吹过耳畔", sanitizePosterQuoteBody(" 「晚风吹过耳畔」 "))
        assertEquals("Hello World", sanitizePosterQuoteBody("\"Hello World\""))
        assertEquals("他说“再见”那天", sanitizePosterQuoteBody("“他说“再见”那天”"))
        assertEquals("", sanitizePosterQuoteBody("“”  \"\""))
    }
}
