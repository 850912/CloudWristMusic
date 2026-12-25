package com.cloudwrist.music.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar

data class LunarDateInfo(
    val lunarYear: Int,
    val lunarMonth: Int,
    val lunarDay: Int,
    val isLeapMonth: Boolean,
    val isLunarYearEve: Boolean,
)

data class ZodiacYearTheme(
    val lunarYear: Int,
    val stemBranch: String,
    val animal: String,
    val auspiciousPhrase: String,
    val accentHex: String,
)

data class FestivalThemeSpec(
    val id: String,
    val name: String,
    val shortLabel: String,
    val calendarType: String, // "lunar" or "solar"
    val month: Int,
    val day: Int, // For Chuxi (除夕), day = 0 means last day of 12th lunar month
    val windowBeforeDays: Int = 2,
    val windowAfterDays: Int = 2,
    val isLight: Boolean = true,
    val bgTopHex: String,
    val bgMidHex: String,
    val bgBottomHex: String,
    val accentHex: String,
    val secondaryAccentHex: String,
    val primaryTextHex: String,
    val secondaryTextHex: String,
    val sealBgHex: String,
    val sealTextHex: String,
    val motif: String,
    val sealChars: String,
    val poeticTag: String,
    val includeZodiacBadge: Boolean = false,
)

data class FestivalCatalogState(
    val bundleVersion: String = "内置-2026.12",
    val themes: List<FestivalThemeSpec> = FestivalPosterEngine.builtInThemes(),
    val yearlyOverrides: Map<Int, ZodiacYearTheme> = emptyMap(),
    val syncing: Boolean = false,
    val lastSyncHint: String = "",
)

/**
 * Chinese Lunar Calendar (2024–2036), 12-Zodiac Sexagenary Stem-Branch engine,
 * and remote JSON hot-update manager for Festival Limited lyric poster themes.
 */
object FestivalPosterEngine {

    private val STEMS = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val BRANCHES = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    private val ZODIACS = arrayOf("鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪")

    private val ZODIAC_PHRASES = mapOf(
        "鼠" to "子鼠开天 · 丰年纳吉",
        "牛" to "瑞牛耕春 · 敦厚致远",
        "虎" to "寅虎生风 · 瑞气盈门",
        "兔" to "玉兔呈祥 · 清辉满庭",
        "龙" to "青龙行云 · 泽润山河",
        "蛇" to "灵蛇衔珠 · 岁和年丰",
        "马" to "骏影踏春 · 骥步生风",
        "羊" to "三阳开泰 · 温润呈祥",
        "猴" to "金猴献瑞 · 灵动安康",
        "鸡" to "金鸡报晓 · 锦绣华年",
        "狗" to "瑞犬迎春 · 岁守平安",
        "猪" to "瑞豕纳福 · 诸事顺遂",
    )

    private val ZODIAC_ACCENTS = mapOf(
        "鼠" to "#7B8FA6",
        "牛" to "#A67C52",
        "虎" to "#C96A32",
        "兔" to "#C48A8A",
        "龙" to "#2E7D6B",
        "蛇" to "#4C7A68",
        "马" to "#C84B31",
        "羊" to "#C9A461",
        "猴" to "#D49A3A",
        "鸡" to "#C75B44",
        "狗" to "#9C7552",
        "猪" to "#B86B77",
    )

    // Compressed lunar year data (2024..2036):
    // bit 0..3: leap month (0 if none)
    // bit 4..15: months 1..12 length (1 = 30 days, 0 = 29 days, bit 15 = month 1)
    // bit 16: leap month length (1 = 30 days, 0 = 29 days)
    // Coupled with exact Gregorian New Year (year, month 1-based, day)
    private data class LunarYearMeta(
        val lunarYear: Int,
        val cnyMonth: Int,
        val cnyDay: Int,
        val monthMask: Int,
        val leapMonth: Int,
        val leap30: Boolean,
    )

    private val LUNAR_TABLE = listOf(
        LunarYearMeta(2024, 2, 10, 0b101001010110, 0, false),
        LunarYearMeta(2025, 1, 29, 0b101100101010, 6, false),
        LunarYearMeta(2026, 2, 17, 0b110101001010, 0, false),
        LunarYearMeta(2027, 2, 6,  0b110110100101, 0, false),
        LunarYearMeta(2028, 1, 26, 0b010110101010, 5, false),
        LunarYearMeta(2029, 2, 13, 0b010101101011, 0, false),
        LunarYearMeta(2030, 2, 3,  0b010010110111, 0, false),
        LunarYearMeta(2031, 1, 23, 0b010010101110, 3, false),
        LunarYearMeta(2032, 2, 11, 0b101001001110, 0, false),
        LunarYearMeta(2033, 1, 31, 0b110100100110, 11, false),
        LunarYearMeta(2034, 2, 19, 0b110101001010, 0, false),
        LunarYearMeta(2035, 2, 8,  0b011010101010, 0, false),
        LunarYearMeta(2036, 1, 28, 0b010110101010, 6, true),
    )

    private fun toEpochDay(year: Int, month1Based: Int, day: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis / 86_400_000L
    }

    fun gregorianToLunar(year: Int, month1Based: Int, day: Int): LunarDateInfo {
        val targetDay = toEpochDay(year, month1Based, day)
        var chosen: LunarYearMeta? = null
        var chosenCny = 0L
        for (meta in LUNAR_TABLE) {
            val cnyDay = toEpochDay(meta.lunarYear, meta.cnyMonth, meta.cnyDay)
            if (targetDay >= cnyDay) {
                chosen = meta
                chosenCny = cnyDay
            } else {
                break
            }
        }
        if (chosen == null) {
            return LunarDateInfo(year, month1Based, day, isLeapMonth = false, isLunarYearEve = false)
        }
        var offset = (targetDay - chosenCny).toInt().coerceAtLeast(0)
        var lunarMonth = 1
        var isLeap = false
        var monthDays = 30
        var m = 1
        while (m <= 12) {
            val regularDays = if (((chosen.monthMask shr (12 - m)) and 1) == 1) 30 else 29
            if (offset < regularDays) {
                lunarMonth = m
                isLeap = false
                monthDays = regularDays
                break
            }
            offset -= regularDays
            if (chosen.leapMonth == m) {
                val leapDays = if (chosen.leap30) 30 else 29
                if (offset < leapDays) {
                    lunarMonth = m
                    isLeap = true
                    monthDays = leapDays
                    break
                }
                offset -= leapDays
            }
            m++
        }
        val lunarDay = (offset + 1).coerceIn(1, monthDays)
        val isEve = lunarMonth == 12 && !isLeap && lunarDay == monthDays
        return LunarDateInfo(
            lunarYear = chosen.lunarYear,
            lunarMonth = lunarMonth,
            lunarDay = lunarDay,
            isLeapMonth = isLeap,
            isLunarYearEve = isEve,
        )
    }

    fun zodiacForLunarYear(
        lunarYear: Int,
        overrides: Map<Int, ZodiacYearTheme> = emptyMap(),
    ): ZodiacYearTheme {
        overrides[lunarYear]?.let { return it }
        val idx = ((lunarYear - 4) % 60 + 60) % 60
        val stem = STEMS[idx % 10]
        val branch = BRANCHES[idx % 12]
        val animal = ZODIACS[idx % 12]
        return ZodiacYearTheme(
            lunarYear = lunarYear,
            stemBranch = "$stem$branch",
            animal = animal,
            auspiciousPhrase = ZODIAC_PHRASES[animal] ?: "岁序更新 · 万象呈祥",
            accentHex = ZODIAC_ACCENTS[animal] ?: "#C9A461",
        )
    }

    /**
     * Resolves the zodiac year to showcase on a festival poster:
     * When previewing Chuxi (除夕) or Spring Festival (春节) late in a lunar year (month >= 11),
     * automatically showcases the incoming New Year's zodiac (e.g. Dec 2026 -> 2027 丁未羊年).
     */
    fun resolveDisplayZodiac(
        theme: FestivalThemeSpec,
        year: Int,
        month1Based: Int,
        day: Int,
        overrides: Map<Int, ZodiacYearTheme> = emptyMap(),
    ): ZodiacYearTheme {
        val lunar = gregorianToLunar(year, month1Based, day)
        val displayLunarYear = when {
            (theme.id == "chuxi" || theme.id == "spring_festival" || theme.id == "new_year") &&
                lunar.lunarMonth >= 11 -> lunar.lunarYear + 1
            else -> lunar.lunarYear
        }
        return zodiacForLunarYear(displayLunarYear, overrides)
    }

    fun resolveActiveFestival(
        themes: List<FestivalThemeSpec>,
        year: Int,
        month1Based: Int,
        day: Int,
    ): FestivalThemeSpec? {
        val lunar = gregorianToLunar(year, month1Based, day)
        for (t in themes) {
            if (t.calendarType == "solar") {
                val targetDay = toEpochDay(year, t.month, t.day)
                val today = toEpochDay(year, month1Based, day)
                val diff = (today - targetDay).toInt()
                if (diff in -t.windowBeforeDays..t.windowAfterDays) return t
            } else {
                if (t.day == 0 && lunar.isLunarYearEve) return t
                if (!lunar.isLeapMonth && t.month == lunar.lunarMonth && t.day > 0) {
                    val diff = lunar.lunarDay - t.day
                    if (diff in -t.windowBeforeDays..t.windowAfterDays) return t
                }
            }
        }
        return null
    }

    fun builtInThemes(): List<FestivalThemeSpec> = listOf(
        FestivalThemeSpec(
            id = "chuxi",
            name = "除夕 · 守岁华灯",
            shortLabel = "除夕",
            calendarType = "lunar",
            month = 12,
            day = 0,
            windowBeforeDays = 5,
            windowAfterDays = 0,
            isLight = false,
            bgTopHex = "#5A1215",
            bgMidHex = "#3E0D11",
            bgBottomHex = "#25080B",
            accentHex = "#E4B96E",
            secondaryAccentHex = "#C94A38",
            primaryTextHex = "#FCF6EA",
            secondaryTextHex = "#E8D5B5",
            sealBgHex = "#C43C2E",
            sealTextHex = "#FAF4E6",
            motif = "LANTERN_PALACE",
            sealChars = "守岁",
            poeticTag = "岁除守灯火 · 旧岁辞千山",
            includeZodiacBadge = true,
        ),
        FestivalThemeSpec(
            id = "spring_festival",
            name = "春节 · 岁朝迎春",
            shortLabel = "春节",
            calendarType = "lunar",
            month = 1,
            day = 1,
            windowBeforeDays = 5,
            windowAfterDays = 7,
            isLight = false,
            bgTopHex = "#8E1E20",
            bgMidHex = "#6E1518",
            bgBottomHex = "#4B0E12",
            accentHex = "#ECC678",
            secondaryAccentHex = "#D9664A",
            primaryTextHex = "#FFF8EC",
            secondaryTextHex = "#F0DCBA",
            sealBgHex = "#D8A64A",
            sealTextHex = "#5C1214",
            motif = "SPRING_CLOUD_ZODIAC",
            sealChars = "岁朝",
            poeticTag = "屠苏迎暖岁 · 声落万家春",
            includeZodiacBadge = true,
        ),
        FestivalThemeSpec(
            id = "lantern_festival",
            name = "元宵 · 上元花灯",
            shortLabel = "元宵",
            calendarType = "lunar",
            month = 1,
            day = 15,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = false,
            bgTopHex = "#162138",
            bgMidHex = "#1C2944",
            bgBottomHex = "#101726",
            accentHex = "#F3C776",
            secondaryAccentHex = "#D97B48",
            primaryTextHex = "#FAF5E8",
            secondaryTextHex = "#D7CCB8",
            sealBgHex = "#B83B32",
            sealTextHex = "#FAF4E8",
            motif = "UPPER_LANTERN_MOON",
            sealChars = "上元",
            poeticTag = "东风夜放花千树 · 灯火照清音",
            includeZodiacBadge = true,
        ),
        FestivalThemeSpec(
            id = "qingming",
            name = "清明 · 烟雨杏花",
            shortLabel = "清明",
            calendarType = "solar",
            month = 4,
            day = 5,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = true,
            bgTopHex = "#EEF3F0",
            bgMidHex = "#E4ECE7",
            bgBottomHex = "#D9E4DE",
            accentHex = "#5E8B7E",
            secondaryAccentHex = "#C2877B",
            primaryTextHex = "#202A26",
            secondaryTextHex = "#4B5D55",
            sealBgHex = "#5A8476",
            sealTextHex = "#F6FAF8",
            motif = "WILLOW_RAIN",
            sealChars = "清明",
            poeticTag = "细雨润新柳 · 春山听清词",
            includeZodiacBadge = false,
        ),
        FestivalThemeSpec(
            id = "dragon_boat",
            name = "端午 · 青艾江波",
            shortLabel = "端午",
            calendarType = "lunar",
            month = 5,
            day = 5,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = true,
            bgTopHex = "#F1F4EC",
            bgMidHex = "#E6EDE0",
            bgBottomHex = "#DBE5D4",
            accentHex = "#3E6B53",
            secondaryAccentHex = "#B68D4C",
            primaryTextHex = "#1D2A22",
            secondaryTextHex = "#485E50",
            sealBgHex = "#3B6A50",
            sealTextHex = "#F6F9F2",
            motif = "BAMBOO_WAVES",
            sealChars = "端阳",
            poeticTag = "青艾拂江风 · 碧波和弦歌",
            includeZodiacBadge = false,
        ),
        FestivalThemeSpec(
            id = "qixi",
            name = "七夕 · 星汉流云",
            shortLabel = "七夕",
            calendarType = "lunar",
            month = 7,
            day = 7,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = false,
            bgTopHex = "#1B1E38",
            bgMidHex = "#242246",
            bgBottomHex = "#141528",
            accentHex = "#E8C88B",
            secondaryAccentHex = "#C78DA8",
            primaryTextHex = "#FBF6F0",
            secondaryTextHex = "#D7CCE0",
            sealBgHex = "#B54A58",
            sealTextHex = "#FDF5F0",
            motif = "STAR_RIVER_MAGPIE",
            sealChars = "乞巧",
            poeticTag = "纤云弄巧 · 星汉寄清声",
            includeZodiacBadge = false,
        ),
        FestivalThemeSpec(
            id = "mid_autumn",
            name = "中秋 · 桂魄蟾宫",
            shortLabel = "中秋",
            calendarType = "lunar",
            month = 8,
            day = 15,
            windowBeforeDays = 5,
            windowAfterDays = 2,
            isLight = false,
            bgTopHex = "#162033",
            bgMidHex = "#1D2A42",
            bgBottomHex = "#111827",
            accentHex = "#F2D18A",
            secondaryAccentHex = "#C49A52",
            primaryTextHex = "#FCF7EC",
            secondaryTextHex = "#D9CEBA",
            sealBgHex = "#B63D34",
            sealTextHex = "#FAF4E8",
            motif = "FULL_MOON_OSMANTHUS",
            sealChars = "桂魄",
            poeticTag = "明月照清桂 · 千里共此时",
            includeZodiacBadge = true,
        ),
        FestivalThemeSpec(
            id = "double_ninth",
            name = "重阳 · 登高秋菊",
            shortLabel = "重阳",
            calendarType = "lunar",
            month = 9,
            day = 9,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = true,
            bgTopHex = "#F7EFE0",
            bgMidHex = "#F0E4CE",
            bgBottomHex = "#E6D5B8",
            accentHex = "#B87A2B",
            secondaryAccentHex = "#A84232",
            primaryTextHex = "#2A2118",
            secondaryTextHex = "#5E4D3B",
            sealBgHex = "#AD3B2F",
            sealTextHex = "#FAF3E6",
            motif = "CHRYSANTHEMUM_MOUNTAIN",
            sealChars = "重阳",
            poeticTag = "秋菊映远山 · 登高听晚风",
            includeZodiacBadge = true,
        ),
        FestivalThemeSpec(
            id = "winter_solstice",
            name = "冬至 · 岁寒寒梅",
            shortLabel = "冬至",
            calendarType = "solar",
            month = 12,
            day = 22,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = true,
            bgTopHex = "#F2F4F7",
            bgMidHex = "#E8ECF1",
            bgBottomHex = "#DCE2EA",
            accentHex = "#B33C38",
            secondaryAccentHex = "#6B7C93",
            primaryTextHex = "#1E242B",
            secondaryTextHex = "#525D6B",
            sealBgHex = "#B33C38",
            sealTextHex = "#F9F6F2",
            motif = "PLUM_SNOW",
            sealChars = "冬至",
            poeticTag = "暗香浮动 · 岁寒一枝春",
            includeZodiacBadge = false,
        ),
        FestivalThemeSpec(
            id = "christmas",
            name = "圣诞 · 冬夜星杉",
            shortLabel = "圣诞",
            calendarType = "solar",
            month = 12,
            day = 25,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = false,
            bgTopHex = "#102820",
            bgMidHex = "#153329",
            bgBottomHex = "#0B1C16",
            accentHex = "#E8C57B",
            secondaryAccentHex = "#C2413B",
            primaryTextHex = "#FBF8F1",
            secondaryTextHex = "#D2DDD6",
            sealBgHex = "#B83A35",
            sealTextHex = "#FCF7EE",
            motif = "PINE_SNOW_STAR",
            sealChars = "星夜",
            poeticTag = "冬夜星杉 · 落雪听银铃",
            includeZodiacBadge = false,
        ),
        FestivalThemeSpec(
            id = "new_year",
            name = "元旦 · 岁启新章",
            shortLabel = "元旦",
            calendarType = "solar",
            month = 1,
            day = 1,
            windowBeforeDays = 5,
            windowAfterDays = 2,
            isLight = false,
            bgTopHex = "#2A1B24",
            bgMidHex = "#3A222B",
            bgBottomHex = "#1C1319",
            accentHex = "#F0C37C",
            secondaryAccentHex = "#D46B54",
            primaryTextHex = "#FDF7EE",
            secondaryTextHex = "#E2CFC0",
            sealBgHex = "#C24236",
            sealTextHex = "#FDF7EE",
            motif = "DAWN_SUNRISE",
            sealChars = "岁启",
            poeticTag = "晓色初开 · 岁启新声",
            includeZodiacBadge = true,
        ),
    )

    // --- Pure-Kotlin JSON parser for Hot-Update festival_themes.json ---

    private fun unescapeJson(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val n = raw[i + 1]) {
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val code = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                                continue
                            }
                        }
                        sb.append(c)
                        i++
                    }
                    else -> { sb.append(n); i += 2 }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun extractString(obj: String, key: String, default: String = ""): String {
        val m = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""").find(obj) ?: return default
        return unescapeJson(m.groupValues[1])
    }

    private fun extractInt(obj: String, key: String, default: Int = 0): Int {
        val m = Regex(""""${Regex.escape(key)}"\s*:\s*(-?\d+)""").find(obj) ?: return default
        return m.groupValues[1].toIntOrNull() ?: default
    }

    private fun extractBool(obj: String, key: String, default: Boolean = false): Boolean {
        val m = Regex(""""${Regex.escape(key)}"\s*:\s*(true|false)""").find(obj) ?: return default
        return m.groupValues[1] == "true"
    }

    private fun extractJsonArrayObjects(json: String, arrayKey: String): List<String> {
        val keyMatch = Regex(""""${Regex.escape(arrayKey)}"\s*:\s*\[""").find(json) ?: return emptyList()
        val start = keyMatch.range.last + 1
        val result = mutableListOf<String>()
        var depth = 0
        var inStr = false
        var escape = false
        var objStart = -1
        for (i in start until json.length) {
            val c = json[i]
            if (inStr) {
                if (escape) {
                    escape = false
                } else if (c == '\\') {
                    escape = true
                } else if (c == '"') {
                    inStr = false
                }
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> {
                    if (depth == 0) objStart = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && objStart >= 0) {
                        result += json.substring(objStart, i + 1)
                        objStart = -1
                    }
                }
                ']' -> if (depth == 0) break
            }
        }
        return result
    }

    fun parseHotUpdateJson(rawJson: String): FestivalCatalogState? {
        if (rawJson.isBlank() || !rawJson.contains("\"themes\"")) return null
        val bundleVersion = extractString(rawJson, "bundleVersion", "热更版")

        val yearlyOverrides = mutableMapOf<Int, ZodiacYearTheme>()
        for (yObj in extractJsonArrayObjects(rawJson, "yearlyZodiacs")) {
            val y = extractInt(yObj, "lunarYear", 0)
            val animal = extractString(yObj, "animal")
            val sb = extractString(yObj, "stemBranch")
            if (y in 2020..2100 && animal.isNotBlank() && sb.isNotBlank()) {
                yearlyOverrides[y] = ZodiacYearTheme(
                    lunarYear = y,
                    stemBranch = sb,
                    animal = animal,
                    auspiciousPhrase = extractString(yObj, "auspiciousPhrase", ZODIAC_PHRASES[animal] ?: ""),
                    accentHex = extractString(yObj, "accentHex", ZODIAC_ACCENTS[animal] ?: "#C9A461"),
                )
            }
        }

        val remoteThemes = mutableListOf<FestivalThemeSpec>()
        for (tObj in extractJsonArrayObjects(rawJson, "themes")) {
            val id = extractString(tObj, "id").trim()
            val name = extractString(tObj, "name").trim()
            val shortLabel = extractString(tObj, "shortLabel", name.take(2)).trim()
            if (id.isBlank() || name.isBlank()) continue
            remoteThemes += FestivalThemeSpec(
                id = id,
                name = name,
                shortLabel = shortLabel,
                calendarType = extractString(tObj, "calendarType", "lunar"),
                month = extractInt(tObj, "month", 1).coerceIn(1, 12),
                day = extractInt(tObj, "day", 1).coerceIn(0, 31),
                windowBeforeDays = extractInt(tObj, "windowBeforeDays", 2).coerceIn(0, 15),
                windowAfterDays = extractInt(tObj, "windowAfterDays", 2).coerceIn(0, 15),
                isLight = extractBool(tObj, "isLight", true),
                bgTopHex = extractString(tObj, "bgTopHex", "#F6F1E6"),
                bgMidHex = extractString(tObj, "bgMidHex", "#EFE8D9"),
                bgBottomHex = extractString(tObj, "bgBottomHex", "#E6DCC8"),
                accentHex = extractString(tObj, "accentHex", "#C9A461"),
                secondaryAccentHex = extractString(tObj, "secondaryAccentHex", "#B83B32"),
                primaryTextHex = extractString(tObj, "primaryTextHex", "#221E1A"),
                secondaryTextHex = extractString(tObj, "secondaryTextHex", "#5A5147"),
                sealBgHex = extractString(tObj, "sealBgHex", "#B83B32"),
                sealTextHex = extractString(tObj, "sealTextHex", "#FAF6EE"),
                motif = extractString(tObj, "motif", "SPRING_CLOUD_ZODIAC"),
                sealChars = extractString(tObj, "sealChars", shortLabel.take(2)),
                poeticTag = extractString(tObj, "poeticTag", ""),
                includeZodiacBadge = extractBool(tObj, "includeZodiacBadge", false),
            )
        }
        if (remoteThemes.isEmpty()) return null

        // Merge: remote themes override matching built-in IDs and append any brand-new festivals
        val byId = linkedMapOf<String, FestivalThemeSpec>()
        builtInThemes().forEach { byId[it.id] = it }
        remoteThemes.forEach { byId[it.id] = it }

        return FestivalCatalogState(
            bundleVersion = bundleVersion,
            themes = byId.values.toList(),
            yearlyOverrides = yearlyOverrides,
        )
    }
}

object FestivalThemeManager {
    private const val PREF_NAME = "festival_poster_hot_update"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"
    private const val CACHE_FILE_NAME = "festival_themes_cache.json"
    private const val MIN_AUTO_SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L

    private val REMOTE_URLS = listOf(
        "https://raw.githubusercontent.com/850912/CloudWristMusic/main/festival_themes.json",
        "https://cdn.jsdelivr.net/gh/850912/CloudWristMusic@main/festival_themes.json",
    )

    private val _state = MutableStateFlow(FestivalCatalogState())
    val state: StateFlow<FestivalCatalogState> = _state.asStateFlow()

    @Volatile
    private var loadedCache = false

    fun ensureCacheLoaded(context: Context) {
        if (loadedCache) return
        loadedCache = true
        runCatching {
            val file = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
            if (file.exists() && file.length() > 32L) {
                val parsed = FestivalPosterEngine.parseHotUpdateJson(file.readText(Charsets.UTF_8))
                if (parsed != null) {
                    _state.value = parsed.copy(lastSyncHint = "已加载热更新主题包 ${parsed.bundleVersion}")
                }
            }
        }
    }

    suspend fun syncHotUpdate(
        context: Context,
        force: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        ensureCacheLoaded(context)
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val lastSync = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        val now = System.currentTimeMillis()
        if (!force && now - lastSync < MIN_AUTO_SYNC_INTERVAL_MS) {
            return@withContext _state.value.lastSyncHint
        }

        _state.value = _state.value.copy(syncing = true)
        var fetchedJson: String? = null
        for (urlStr in REMOTE_URLS) {
            val body = runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "CloudWristMusic-FestivalHotUpdate/1.2")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (!body.isNullOrBlank()) {
                fetchedJson = body
                break
            }
        }

        val parsed = fetchedJson?.let { FestivalPosterEngine.parseHotUpdateJson(it) }
        if (parsed != null && fetchedJson != null) {
            runCatching {
                val tmp = File(appCtx.filesDir, "$CACHE_FILE_NAME.tmp")
                val target = File(appCtx.filesDir, CACHE_FILE_NAME)
                tmp.writeText(fetchedJson, Charsets.UTF_8)
                tmp.renameTo(target)
                prefs.edit().putLong(KEY_LAST_SYNC_MS, now).apply()
            }
            val hint = "已热更新至 ${parsed.bundleVersion}（共 ${parsed.themes.size} 款节日）"
            _state.value = parsed.copy(syncing = false, lastSyncHint = hint)
            hint
        } else {
            val hint = if (force) "暂时无法拉取远程主题，当前使用本地主题包" else _state.value.lastSyncHint
            _state.value = _state.value.copy(syncing = false, lastSyncHint = hint)
            hint
        }
    }
}


object DeveloperModePrefs {
    private const val PREF_NAME = "cloudwrist_dev_prefs"
    private const val KEY_DEV_MODE = "developer_mode_enabled"

    fun isDeveloperMode(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEV_MODE, false)

    fun setDeveloperMode(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEV_MODE, enabled)
            .apply()
    }
}
