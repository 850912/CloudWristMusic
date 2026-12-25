package com.cloudwrist.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FestivalPosterEngineTest {

    @Test
    fun lunarCalendarAndZodiacMatchKnownFestivalDates() {
        // 2026-02-17 is 丙午马年 正月初一
        val cny2026 = FestivalPosterEngine.gregorianToLunar(2026, 2, 17)
        assertEquals(2026, cny2026.lunarYear)
        assertEquals(1, cny2026.lunarMonth)
        assertEquals(1, cny2026.lunarDay)
        val z2026 = FestivalPosterEngine.zodiacForLunarYear(2026)
        assertEquals("丙午", z2026.stemBranch)
        assertEquals("马", z2026.animal)

        // 2027-02-05 is 除夕, 2027-02-06 is 丁未羊年 正月初一
        val eve2027 = FestivalPosterEngine.gregorianToLunar(2027, 2, 5)
        assertTrue(eve2027.isLunarYearEve)
        val cny2027 = FestivalPosterEngine.gregorianToLunar(2027, 2, 6)
        assertEquals(2027, cny2027.lunarYear)
        assertEquals(1, cny2027.lunarMonth)
        assertEquals(1, cny2027.lunarDay)
        val z2027 = FestivalPosterEngine.zodiacForLunarYear(2027)
        assertEquals("丁未", z2027.stemBranch)
        assertEquals("羊", z2027.animal)
    }

    @Test
    fun activeFestivalDetectsChristmasAndSpringPreviewUsesIncomingZodiac() {
        val themes = FestivalPosterEngine.builtInThemes()
        val christmas = FestivalPosterEngine.resolveActiveFestival(themes, 2026, 12, 25)
        assertNotNull(christmas)
        assertEquals("christmas", christmas!!.id)

        val spring = themes.first { it.id == "spring_festival" }
        val previewZodiac = FestivalPosterEngine.resolveDisplayZodiac(spring, 2026, 12, 25)
        assertEquals(2027, previewZodiac.lunarYear)
        assertEquals("羊", previewZodiac.animal)
    }

    @Test
    fun hotUpdateJsonParserMergesRemoteThemesAndYearlyOverrides() {
        val sample = """
            {
              "schemaVersion": 1,
              "bundleVersion": "2027.01.10",
              "yearlyZodiacs": [
                {
                  "lunarYear": 2027,
                  "stemBranch": "丁未",
                  "animal": "羊",
                  "auspiciousPhrase": "喜气洋洋 · 岁暖声清",
                  "accentHex": "#D4AF37"
                }
              ],
              "themes": [
                {
                  "id": "laba",
                  "name": "腊八 · 暖粥岁寒",
                  "shortLabel": "腊八",
                  "calendarType": "lunar",
                  "month": 12,
                  "day": 8,
                  "isLight": false,
                  "bgTopHex": "#3A1F18",
                  "bgMidHex": "#2C1611",
                  "bgBottomHex": "#1B0D0A",
                  "accentHex": "#E3B66E",
                  "secondaryAccentHex": "#B84A39",
                  "primaryTextHex": "#FCF6EB",
                  "secondaryTextHex": "#DECAB2",
                  "sealBgHex": "#B83B32",
                  "sealTextHex": "#FAF4E8",
                  "motif": "LANTERN_PALACE",
                  "sealChars": "腊八",
                  "poeticTag": "岁寒暖粥 · 静待春来",
                  "includeZodiacBadge": true
                }
              ]
            }
        """.trimIndent()

        val parsed = FestivalPosterEngine.parseHotUpdateJson(sample)
        assertNotNull(parsed)
        assertEquals("2027.01.10", parsed!!.bundleVersion)
        assertEquals("喜气洋洋 · 岁暖声清", parsed.yearlyOverrides[2027]?.auspiciousPhrase)
        assertTrue(parsed.themes.any { it.id == "laba" && it.shortLabel == "腊八" })
        assertTrue(parsed.themes.any { it.id == "spring_festival" })
    }
}
