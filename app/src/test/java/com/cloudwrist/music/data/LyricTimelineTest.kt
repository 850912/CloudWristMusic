package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

class LyricTimelineTest {
    @Test
    fun enhancedLrcSeparatesAngleTimestampsFromWordsAndPreservesTranslation() {
        val result = LyricsResult(
            text = "[02:04.368]<02:04.368>细<02:04.612>腻<02:04.887>犹<02:05.135>如<02:05.420>绣<02:05.740>花<02:06.028>针<02:06.292><02:06.492>落<02:06.849>地<02:08.164>",
            synced = true,
            translatedText = "[02:04.368]translation",
        )
        val line = LyricTimeline.parse(result).single()
        assertEquals("细腻犹如绣花针落地", line.text)
        assertEquals("translation", line.translation)
        assertEquals(124368L, line.timeMs)
        assertEquals(244L, line.words.first().durationMs)
        assertEquals(1315L, line.words.last().durationMs)
        assertEquals(line.text, line.words.joinToString("") { it.text })
    }

    @Test
    fun angleOnlyAndMislabelledWordLyricsCanStillBeParsed() {
        val result = LyricsResult("", false, wordSyncedText = "<00:01.000>hello <00:01.500>world<00:02.000>")
        val line = LyricTimeline.parse(result).single()
        assertEquals("hello world", line.text)
        assertEquals(listOf(1000L, 1500L), line.words.map { it.startMs })
        assertEquals("hello world", LyricTimeline.plainText("<00:01.000>hello <00:01.500>world<00:02.000>"))
    }

    @Test
    fun enhancedRepeatsAndOffsetsShiftWordTimesTogether() {
        val lines = LyricTimeline.parse("[offset:-100]\n[00:01.000][00:03.000]<00:01.000>first<00:01.500> second<00:02.000>")
        assertEquals(listOf(900L, 2900L), lines.map { it.timeMs })
        assertEquals(listOf(2900L, 3400L), lines.last().words.map { it.startMs })
        assertEquals("first second", lines.last().text)
    }

    @Test
    fun fastWordSyncedLyricsKeepTheirTranslationAndBoundaryOrder() {
        val result = LyricsResult(
            text = "[00:01.000]one two\n[00:01.200]three",
            synced = true,
            translatedText = "[00:01.000]translation one\n[00:01.200]translation two",
            wordSyncedText = "[1000,200](1000,100,0)one (1100,100,0)two\n[1200,100](1200,100,0)three",
        )
        val lines = LyricTimeline.parse(result)
        assertEquals(listOf("translation one", "translation two"), lines.map { it.translation })
        assertEquals(listOf(1000L, 1100L), lines.first().words.map { it.startMs })
        assertEquals(-1, LyricTimeline.activeIndex(lines, 999))
        assertEquals(0, LyricTimeline.activeIndex(lines, 1000))
        assertEquals(0, LyricTimeline.activeIndex(lines, 1199))
        assertEquals(1, LyricTimeline.activeIndex(lines, 1200))
    }

    @Test
    fun lineLyricsPreserveOffsetAndSkipInvalidTimestamps() {
        val lines = LyricTimeline.parse("[offset:-100]\n[00:01.2][00:03.450]same\n[00:04.00]next\n[00:80.00]bad")
        assertEquals(listOf(1100L, 3350L, 3900L), lines.map { it.timeMs })
        assertEquals(1, LyricTimeline.activeIndex(lines, 3350))
    }

    @Test
    fun yrcWordsContainingParenthesesRemainIntact() {
        val result = LyricsResult(
            text = "[00:05.000]Hello (yeah) world",
            synced = true,
            wordSyncedText = "[5000,1500](5000,500,0)Hello (5500,500,0)(yeah) (6000,500,0)world",
        )
        val line = LyricTimeline.parse(result).single()
        assertEquals("Hello (yeah) world", line.text)
        assertEquals(listOf("Hello ", "(yeah) ", "world"), line.words.map { it.text })
    }

    @Test
    fun ytlrcAndSlashPlaceholdersAndSimplificationWorkProperly() {
        val result = LyricsResult(
            text = "[00:01.000]愛你\n[00:05.000]音樂",
            synced = true,
            translatedText = "[1000,2000](1000,1000,0)熱愛\n[5000,1000]//",
            wordSyncedText = "[1000,2000](1000,1000,0)愛(2000,1000,0)你\n[5000,1000](5000,500,0)音(5500,500,0)樂",
        )
        val parsed = LyricTimeline.parse(result)
        assertEquals(listOf("熱愛", ""), parsed.map { it.translation })
        val simplified = LyricTimeline.simplifyForDisplay(parsed)
        assertEquals(listOf("爱你", "音乐"), simplified.map { it.text })
        assertEquals(listOf("热爱", ""), simplified.map { it.translation })
        assertEquals("爱你", simplified.first().words.joinToString("") { it.text })

        val japanese = listOf(LyricLine(1000L, "愛してるよ", "我愛你"))
        val simplifiedJa = LyricTimeline.simplifyForDisplay(japanese)
        assertEquals("愛してるよ", simplifiedJa.single().text)
        assertEquals("我爱你", simplifiedJa.single().translation)
    }

    @Test
    fun kugouKrcRelativeWordOffsetsAndDecoderRoundTripWork() {
        val krcPlain = "[10000,2400]<0,400,0>风<400,600,0>轻<1000,1400,0>轻\n"
        val key = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
        val deflater = Deflater()
        deflater.setInput(krcPlain.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val compressedOut = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) compressedOut.write(buf, 0, n)
        }
        deflater.end()
        val compressed = compressedOut.toByteArray()
        val encoded = ByteArray(4 + compressed.size)
        encoded[0] = 'k'.code.toByte()
        encoded[1] = 'r'.code.toByte()
        encoded[2] = 'c'.code.toByte()
        encoded[3] = '1'.code.toByte()
        for (i in compressed.indices) {
            encoded[4 + i] = (compressed[i].toInt() xor key[i % key.size]).toByte()
        }

        val decoded = KrcDecoder.decodeBytes(encoded)
        assertEquals(krcPlain.trim(), decoded)

        val lines = LyricTimeline.parse(LyricsResult("", true, wordSyncedText = decoded!!), preferWordSynced = true)
        val line = lines.single()
        assertEquals("风轻轻", line.text)
        assertEquals(listOf(10000L, 10400L, 11000L), line.words.map { it.startMs })
        assertEquals(listOf(400L, 600L, 1400L), line.words.map { it.durationMs })
    }

    @Test
    fun preferWordSyncedFalseUsesLineLyricsWithoutWords() {
        val result = LyricsResult(
            text = "[00:01.000]Hello world",
            synced = true,
            wordSyncedText = "[1000,1500](1000,500,0)Hello (1500,1000,0)world",
        )
        val verbatim = LyricTimeline.parse(result, preferWordSynced = true)
        val lineOnly = LyricTimeline.parse(result, preferWordSynced = false)
        assertEquals(2, verbatim.single().words.size)
        assertTrue(lineOnly.single().words.isEmpty())
        assertEquals("Hello world", lineOnly.single().text)
    }

    @Test
    fun preStartOffsetGuardAndLongSyllableThresholdsWork() {
        assertEquals(0L, LyricTimeline.effectiveLyricPosition(0L, 120, playing = false))
        assertEquals(120L, LyricTimeline.effectiveLyricPosition(0L, 120, playing = true))
        assertEquals(1120L, LyricTimeline.effectiveLyricPosition(1000L, 120, playing = false))

        assertFalse(LyricTimeline.isLongSyllable(600L, isLastInLine = false))
        assertFalse(LyricTimeline.isLongSyllable(750L, isLastInLine = true))
        assertTrue(LyricTimeline.isLongSyllable(850L, isLastInLine = true))
        assertFalse(LyricTimeline.isLongSyllable(900L, isLastInLine = false))
        assertTrue(LyricTimeline.isLongSyllable(1050L, isLastInLine = false))
    }

    @Test
    fun stripsCreditsAnywhereWithVariousSeparatorsButPreservesTtmlBg() {
        val raw = """
            [00:00.00]测试歌曲 - 测试歌手
            [00:00.50]特别鸣谢：工作室
            [00:01.00]「飓风计划」
            [00:01.50]和音：张三
            [00:02.00]混音 - 李四
            [00:02.50]吉他 王五
            [00:03.00]监制：赵六
            [00:03.50]发行：某唱片公司
            [00:04.00]OP：某版权方
            [00:04.50]SP：某代理方
            [00:15.00]第一句真歌词
            [00:20.00]吉他在风中轻轻唱
            [00:25.00]第二句真歌词
            [03:30.00]混音/母带：李四
            [03:31.00]OP/SP：某版权
        """.trimIndent()
        val parsed = LyricTimeline.parse(LyricsResult(raw, true))
        assertEquals(listOf("第一句真歌词", "吉他在风中轻轻唱", "第二句真歌词"), parsed.map { it.text })
    }

    @Test
    fun stripsCompoundPrefixedCreditsAndInstrumentalPlaceholdersWithoutFalsePositives() {
        val raw = """
            [00:00.00]前奏编曲：张三
            [00:00.50]前奏编曲 李四
            [00:01.00]间奏编曲：王五
            [00:01.50]尾奏编曲 - 赵六
            [00:02.00]弦乐编写：钱七
            [00:02.50]吉他Solo：孙八
            [00:03.00]人声录制：周九
            [00:03.50]（前奏）
            [00:10.00]前奏响起的那一刻
            [00:15.00]编曲里的故事还在唱
            [01:30.00]——间奏——
            [01:45.00]副歌继续响起
            [03:10.00]尾奏编曲：张三
        """.trimIndent()
        val parsed = LyricTimeline.parse(LyricsResult(raw, true))
        assertEquals(
            listOf("前奏响起的那一刻", "编曲里的故事还在唱", "副歌继续响起"),
            parsed.map { it.text },
        )
    }

    @Test
    fun stripsLeadingCreditsButPreservesRealLyrics() {
        val raw = """
            [00:00.00]晴天 - 周杰伦
            [00:00.50]作词 : 周杰伦
            [00:01.00]作曲 : 周杰伦
            [00:01.50]编曲：周杰伦
            [00:02.00]制作人：周杰伦
            [00:28.50]故事的小黄花
            [00:32.00]从出生那年就飘着
        """.trimIndent()
        val parsed = LyricTimeline.parse(LyricsResult(raw, true))
        assertEquals(2, parsed.size)
        assertEquals("故事的小黄花", parsed[0].text)
        assertEquals("从出生那年就飘着", parsed[1].text)
    }

    @Test
    fun parsesAmllTtmlWordSyncedLyrics() {
        val sampleTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="00:12.500" end="00:15.200">
                  <span begin="00:12.500" end="00:13.400">夜空中</span>
                  <span begin="00:13.400" end="00:15.200">最亮的星</span>
                  <span ttm:role="x-translation">Brightest star in the night sky</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val res = TtmlParser.toLyricsResult(sampleTtml)
        assertTrue(res != null)
        val parsed = LyricTimeline.parse(res!!, preferWordSynced = true)
        assertEquals(1, parsed.size)
        assertEquals("夜空中最亮的星", parsed[0].text)
        assertEquals(2, parsed[0].words.size)
        assertEquals(12_500L, parsed[0].words[0].startMs)
        assertEquals("Brightest star in the night sky", parsed[0].translation)
    }

    @Test
    fun parsesAmllTtmlDuetBackgroundVocalsAndWordSyncCheck() {
        val sampleTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="00:10.000" end="00:13.000" ttm:agent="v1">
                  <span begin="00:10.000" end="00:11.000">主唱</span>
                  <span begin="00:11.000" end="00:12.500">旋律</span>
                  <span ttm:role="x-bg" begin="00:12.000" end="00:13.000"><span begin="00:12.000" end="00:13.000">(和声)</span></span>
                  <span ttm:role="x-translation">Lead melody</span>
                </p>
                <p begin="00:14.000" end="00:16.500" ttm:agent="v2">
                  <span begin="00:14.000" end="00:15.000">对唱</span>
                  <span begin="00:15.000" end="00:16.500">回应</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val res = TtmlParser.toLyricsResult(sampleTtml)
        assertTrue(res != null)
        assertEquals(LyricsSource.AMLL, res!!.source)
        assertTrue(LyricTimeline.hasWordSyncedContent(res))

        val parsed = LyricTimeline.parse(res, preferWordSynced = true)
        assertEquals(3, parsed.size)
        assertFalse(parsed[0].isDuet)
        assertFalse(parsed[0].isBg)
        assertEquals(13_000L, parsed[0].endTimeMs)
        assertTrue(parsed[1].isBg)
        assertEquals("(和声)", parsed[1].text)
        assertTrue(parsed[2].isDuet)
        assertEquals("对唱回应", parsed[2].text)

        val plainOnly = LyricsResult("[00:01.00]普通逐行歌词", true)
        assertFalse(LyricTimeline.hasWordSyncedContent(plainOnly))
    }

    @Test
    fun localLyricsReaderExtractsSidecarLrcAndEmbeddedFlacLyrics() {
        val lrcRes = LocalLyricsReader.buildLocalResult("[00:01.00]本地歌词第一句\n[00:05.00]第二句", "lrc")
        assertTrue(lrcRes != null)
        assertEquals(LyricsSource.LOCAL, lrcRes!!.source)
        assertTrue(lrcRes.synced)
        assertFalse(LyricTimeline.hasWordSyncedContent(lrcRes))

        // Build minimal FLAC header with VORBIS_COMMENT containing LYRICS=...
        val comment = "LYRICS=[00:02.00]FLAC内嵌歌词".toByteArray(Charsets.UTF_8)
        val vendor = "ref".toByteArray(Charsets.UTF_8)
        val body = java.nio.ByteBuffer.allocate(4 + vendor.size + 4 + 4 + comment.size)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(vendor.size).put(vendor)
            .putInt(1)
            .putInt(comment.size).put(comment)
            .array()
        val flac = ByteArray(4 + 4 + body.size)
        flac[0] = 'f'.code.toByte(); flac[1] = 'L'.code.toByte(); flac[2] = 'a'.code.toByte(); flac[3] = 'C'.code.toByte()
        flac[4] = (0x80 or 4).toByte() // last metadata block + VORBIS_COMMENT (4)
        flac[5] = ((body.size shr 16) and 0xFF).toByte()
        flac[6] = ((body.size shr 8) and 0xFF).toByte()
        flac[7] = (body.size and 0xFF).toByte()
        System.arraycopy(body, 0, flac, 8, body.size)
        val extracted = LocalLyricsReader.extractFlacVorbisLyrics(flac)
        assertEquals("[00:02.00]FLAC内嵌歌词", extracted)
    }

    @Test
    fun stripsPostProductionPlanAndNoCoverDisclaimers() {
        val raw = """
            [00:00.00]作词：张三
            [00:01.00]后期：李四
            [00:02.00]「飓风计划」
            [00:03.00]青云计划
            [00:04.00]未经著作权人书面许可，禁止翻唱
            [00:05.00]混音/后期：王五
            [00:12.00]第一句真正歌词
            [00:18.00]第二句真正歌词
            [03:40.00]未经许可不得翻唱或商用
            [03:42.00]本歌曲商业授权请联系官方
            [03:44.00]OP：某唱片公司
        """.trimIndent()
        val parsed = LyricTimeline.parse(LyricsResult(raw, synced = true), preferWordSynced = false)
        assertEquals(listOf("第一句真正歌词", "第二句真正歌词"), parsed.map { it.text })
    }

    @Test
    fun activeIndices_supportsOverlappingTailAndSimultaneousDuet() {
        val lines = listOf(
            LyricLine(
                timeMs = 10_000L,
                endTimeMs = 15_000L,
                text = "上一句尾音还在持续",
            ),
            LyricLine(
                timeMs = 13_500L,
                endTimeMs = 17_000L,
                text = "下一句已经提前进来",
                isDuet = true,
            ),
            LyricLine(
                timeMs = 20_000L,
                text = "男：同时合唱第一行",
            ),
            LyricLine(
                timeMs = 20_000L,
                text = "女：同时合唱第二行",
                isDuet = true,
            ),
        )
        // During tail overlap (14_000ms), BOTH line 0 and line 1 must be active
        val overlap = LyricTimeline.activeIndices(lines, 14_000L)
        org.junit.Assert.assertEquals(setOf(0, 1), overlap)

        // After line 0 ends (15_500ms), only line 1 stays active
        val afterTail = LyricTimeline.activeIndices(lines, 15_500L)
        org.junit.Assert.assertEquals(setOf(1), afterTail)

        // Simultaneous plain-LRC duet at 20_000ms keeps BOTH lines active
        val simul = LyricTimeline.activeIndices(lines, 20_500L)
        org.junit.Assert.assertEquals(setOf(2, 3), simul)
    }

    @Test
    fun annotateDuetSpeakers_detectsChineseSpeakerPrefixes() {
        val raw = listOf(
            LyricLine(1_000L, "男：你好"),
            LyricLine(3_000L, "女：世界"),
            LyricLine(5_000L, "合：一起唱"),
        )
        val annotated = LyricTimeline.annotateDuetSpeakers(raw)
        org.junit.Assert.assertFalse(annotated[0].isDuet)
        org.junit.Assert.assertTrue(annotated[1].isDuet)
        org.junit.Assert.assertFalse(annotated[2].isDuet)
    }

    @Test
    fun annotateDuetSpeakers_stripsSingerNamesAndAssignsLeftRightDuet() {
        val raw = listOf(
            LyricLine(
                timeMs = 1000L,
                text = "周杰伦：天青色等烟雨",
                words = listOf(
                    LyricWord(1000L, 200L, "周杰伦："),
                    LyricWord(1200L, 400L, "天青色"),
                    LyricWord(1600L, 500L, "等烟雨"),
                ),
            ),
            LyricLine(
                timeMs = 3000L,
                text = "费玉清：而我在等你",
                words = listOf(
                    LyricWord(3000L, 200L, "费玉清："),
                    LyricWord(3200L, 600L, "而我在等你"),
                ),
            ),
            LyricLine(
                timeMs = 5000L,
                text = "合：月色被打捞起",
            ),
        )
        val annotated = LyricTimeline.annotateDuetSpeakers(raw)
        assertEquals("天青色等烟雨", annotated[0].text)
        assertEquals(false, annotated[0].isDuet)
        assertEquals("天青色等烟雨", annotated[0].words.joinToString("") { it.text })
        assertEquals("而我在等你", annotated[1].text)
        assertEquals(true, annotated[1].isDuet)
        assertEquals("而我在等你", annotated[1].words.joinToString("") { it.text })
        assertEquals("月色被打捞起", annotated[2].text)
        assertEquals(false, annotated[2].isDuet)
    }
    @Test
    fun activePairPacked_ignoresMinorTailOverlapAndKeepsAnchorDuringGenuineOverlap() {
        val lines = listOf(
            // Minor 120ms YRC tail rounding: should NOT trigger coActive
            LyricLine(timeMs = 1_000L, endTimeMs = 3_120L, text = "普通第一句"),
            LyricLine(timeMs = 3_000L, endTimeMs = 5_000L, text = "普通第二句"),
            // Genuine 1500ms overlap: line 2 stays anchor while line 3 becomes coActive
            LyricLine(timeMs = 10_000L, endTimeMs = 15_000L, text = "上一句尾音较长"),
            LyricLine(timeMs = 13_500L, endTimeMs = 17_000L, text = "下一句提前进入", isDuet = true),
            // Simultaneous duet start within 200ms
            LyricLine(timeMs = 20_000L, endTimeMs = 23_000L, text = "合唱左"),
            LyricLine(timeMs = 20_100L, endTimeMs = 23_100L, text = "合唱右", isDuet = true),
        )

        // At 3_050ms, minor 120ms tail overlap is ignored -> anchor=1, coActive=-1
        val minor = LyricTimeline.activePairPacked(lines, 3_050L)
        assertEquals(1, LyricTimeline.unpackAnchor(minor))
        assertEquals(-1, LyricTimeline.unpackCoActive(minor))

        // At 14_000ms, genuine overlap -> anchor stays 2, coActive is 3
        val genuine = LyricTimeline.activePairPacked(lines, 14_000L)
        assertEquals(2, LyricTimeline.unpackAnchor(genuine))
        assertEquals(3, LyricTimeline.unpackCoActive(genuine))

        // At 15_200ms, line 2 has ended -> anchor moves to 3, coActive is -1
        val afterEnd = LyricTimeline.activePairPacked(lines, 15_200L)
        assertEquals(3, LyricTimeline.unpackAnchor(afterEnd))
        assertEquals(-1, LyricTimeline.unpackCoActive(afterEnd))

        // At 20_500ms, simultaneous duet -> anchor=4, coActive=5
        val simul = LyricTimeline.activePairPacked(lines, 20_500L)
        assertEquals(4, LyricTimeline.unpackAnchor(simul))
        assertEquals(5, LyricTimeline.unpackCoActive(simul))
    }
    @Test
    fun activePairPacked_ignoresPaddedYrcLineDurationPastLastWord() {
        val lines = listOf(
            // YRC container endTimeMs is 4500ms, but actual last sung word finishes at 3900ms!
            LyricLine(
                timeMs = 1_000L,
                endTimeMs = 4_500L,
                text = "第一句",
                words = listOf(
                    LyricWord(1_000L, 1_500L, "第一"),
                    LyricWord(2_500L, 1_400L, "句"),
                ),
            ),
            LyricLine(
                timeMs = 4_000L,
                endTimeMs = 7_000L,
                text = "第二句",
                words = listOf(LyricWord(4_000L, 2_000L, "第二句")),
            ),
        )
        // At 4_050ms, line 0's last word ended at 3_900ms, so scrollAnchor MUST move immediately to 1 with no pause
        val packed = LyricTimeline.activePairPacked(lines, 4_050L)
        assertEquals(1, LyricTimeline.unpackAnchor(packed))
        assertEquals(-1, LyricTimeline.unpackCoActive(packed))
    }

    @Test
    fun stripsCompoundMixMasterTraditionalAndEnglishByCredits() {
        val raw = """
            [00:00.00]两难 - 加木
            [00:00.50]作词：加木
            [00:01.00]作曲：加木
            [00:01.50]混音母带：谭玉堂
            [00:02.00]混音母帶: 譚玉堂
            [00:02.50]混音与母带：张三
            [00:03.00]母带后期处理：李四
            [00:03.50]缩混/母带：王五
            [00:04.00]【混音母带】谭玉堂
            [00:04.50]混音母带 谭玉堂@鸣声在野
            [00:05.00]Mixed & Mastered by John Doe
            [00:05.50]Mastered by Sterling Sound
            [00:12.00]你到底在为谁等待，
            [00:16.00]无人内心潮澎湃。
        """.trimIndent()
        val parsed = LyricTimeline.parse(LyricsResult(raw, synced = true), preferWordSynced = false)
        assertEquals(listOf("你到底在为谁等待", "无人内心潮澎湃"), parsed.map { it.text })
    }

    @Test
    fun stripsTrailingProsePunctuationOnLinesAndWordsWhilePreservingExpressiveEndings() {
        val result = LyricsResult(
            text = "[00:01.00]你到底在为谁等待，\n[00:04.00]无人内心潮澎湃。\n[00:07.00]期不期待？\n[00:10.00]慢慢来...\n[00:13.00]Keep runnin'\n[00:16.00]I miss you.",
            synced = true,
            wordSyncedText = "[1000,2000](1000,1000,0)你到底在为谁(2000,800,0)等待(2800,200,0)，\n[4000,2000](4000,1000,0)无人内心(5000,1000,0)潮澎湃。\n[7000,1500](7000,1500,0)期不期待？\n[10000,1500](10000,1500,0)慢慢来...\n[13000,1500](13000,1500,0)Keep runnin'\n[16000,1500](16000,1500,0)I miss you.",
        )
        val parsed = LyricTimeline.parse(result, preferWordSynced = true)
        assertEquals(
            listOf("你到底在为谁等待", "无人内心潮澎湃", "期不期待？", "慢慢来...", "Keep runnin'", "I miss you"),
            parsed.map { it.text },
        )
        assertEquals("你到底在为谁等待", parsed[0].words.joinToString("") { it.text })
        assertEquals(2, parsed[0].words.size) // standalone trailing "，" word removed cleanly
        assertEquals("无人内心潮澎湃", parsed[1].words.joinToString("") { it.text })
        assertEquals("期不期待？", parsed[2].words.joinToString("") { it.text })
        assertEquals("慢慢来...", parsed[3].words.joinToString("") { it.text })
    }

    @Test
    fun stripsPhotographyAudioEditAgentCreditsAndNeverFlipsSoloSongToDuet() {
        val raw = """
            [00:00.00]遐想 - 郑润泽
            [00:00.50]作词：郑润泽
            [00:01.00]作曲：郑润泽
            [00:01.50]封面拍摄制作：阳棽
            [00:02.00]音编修音：谭玉堂
            [00:02.50]艺人经纪：青小桔@青桔娱乐
            [00:03.00]出品：武汉青桔音乐文化传媒有限公司
            [00:15.00]想起我们初次紧张
            [00:19.00]别迷茫
            [00:23.00]是那些回忆不知不觉被遗忘
        """.trimIndent()
        val parsed = LyricTimeline.parse(LyricsResult(raw, synced = true), preferWordSynced = false)
        assertEquals(
            listOf("想起我们初次紧张", "别迷茫", "是那些回忆不知不觉被遗忘"),
            parsed.map { it.text },
        )
        assertTrue(parsed.none { it.isDuet })
    }

    @Test
    fun stripsAdaptedLyricsAndCommunityNoiseLines() {
        val raw = listOf(
            LyricLine(0L, "11 - G.E.M.邓紫棋"),
            LyricLine(1000L, "改编词曲： G.E.M.邓紫棋"),
            LyricLine(1500L, "原词曲：Captain / 队长"),
            LyricLine(2000L, "本字幕由TME AI技术生成"),
            LyricLine(2500L, "酷狗音乐『万物皆可dj』企划"),
            LyricLine(3000L, "OP/SP：腾讯音乐娱乐集团"),
            LyricLine(3500L, "Written By: Jane Doe"),
            LyricLine(4000L, "Vocal Arrangement: John Smith"),
            LyricLine(4500L, "作詞：米津玄師"),
            LyricLine(5000L, "就把我爱意都掩埋"),
            LyricLine(9000L, "但你能清楚的明白"),
            LyricLine(13000L, "靠近我然后别离开"),
            LyricLine(200000L, "本歌曲来自〖飓风计划〗"),
            LyricLine(205000L, "想听的歌在评论区"),
        )
        val cleaned = LyricTimeline.stripLeadingMetadata(raw, songTitle = "11", songArtist = "G.E.M.邓紫棋")
        assertEquals(
            listOf("就把我爱意都掩埋", "但你能清楚的明白", "靠近我然后别离开"),
            cleaned.map { it.text },
        )
    }
}
