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
    val greetingTitle: String = "",
    val greetingBody: String = "",
)

data class FestivalCatalogState(
    val bundleVersion: String = "内置-2026.12-v3",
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
            (theme.id == "minor_new_year" || theme.id == "chuxi" || theme.id == "spring_festival" || theme.id == "new_year") &&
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
            id = "minor_new_year",
            name = "小年 · 灶糖迎福",
            shortLabel = "小年",
            calendarType = "lunar",
            month = 12,
            day = 23,
            windowBeforeDays = 3,
            windowAfterDays = 2,
            isLight = false,
            bgTopHex = "#5E1E1B",
            bgMidHex = "#451414",
            bgBottomHex = "#2A0C0D",
            accentHex = "#E8BE74",
            secondaryAccentHex = "#D4694A",
            primaryTextHex = "#FCF6EC",
            secondaryTextHex = "#E8D4B8",
            sealBgHex = "#C24030",
            sealTextHex = "#FAF4E6",
            motif = "KITCHEN_WARM_GLOW",
            sealChars = "小年",
            poeticTag = "灶火辞尘岁 · 糖甜待春归",
            includeZodiacBadge = true,
            greetingTitle = "小年纳福 · 归途有声",
            greetingBody = "小年至，年味渐浓。云腕音乐已为你备好小年限定歌词海报与新岁生肖印章，挑一句暖心歌词定格归途吧。",
        ),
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
            greetingTitle = "除夕安康 · 万家灯火",
            greetingBody = "一夜连双岁，五更分二年。愿今夜的每一段旋律都伴你守岁团圆，快来生成一张除夕限定生肖海报留念。",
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
            greetingTitle = "新春大吉 · 岁朝清音",
            greetingBody = "新岁启封，万象更新。云腕音乐携年度专属生肖窗花与洒金宣纸限定海报，祝你新年顺遂、好歌常伴。",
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
            greetingTitle = "元宵喜乐 · 花灯映月",
            greetingBody = "火树银花合，星桥铁锁开。上元限定花灯月影海报已点亮，愿月圆人安，耳畔皆是好风景。",
        ),
        FestivalThemeSpec(
            id = "valentines_day",
            name = "情人节 · 玫瑰胶片",
            shortLabel = "情人",
            calendarType = "solar",
            month = 2,
            day = 14,
            windowBeforeDays = 4,
            windowAfterDays = 1,
            isLight = false,
            bgTopHex = "#2E1520",
            bgMidHex = "#211018",
            bgBottomHex = "#150A10",
            accentHex = "#F0B6C2",
            secondaryAccentHex = "#D96B84",
            primaryTextHex = "#FDF4F6",
            secondaryTextHex = "#E4C5CE",
            sealBgHex = "#B8445E",
            sealTextHex = "#FDF4F6",
            motif = "VELVET_ROSE_TICKET",
            sealChars = "芳辰",
            poeticTag = "丝绒胶片 · 寄一首情诗",
            includeZodiacBadge = false,
            greetingTitle = "芳辰有礼 · 以歌寄情",
            greetingBody = "把心动藏进旋律里。情人节丝绒玫瑰胶片票根海报已上线，挑一句最想诉说的歌词送给在意的人吧。",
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
            greetingTitle = "清明时节 · 踏青听风",
            greetingBody = "风和日暖，柳色青青。清明水墨烟雨限定海报已就绪，在春日微风里留下一段清雅的歌词书签。",
        ),
        FestivalThemeSpec(
            id = "labor_day",
            name = "劳动节 · 假日留声",
            shortLabel = "五一",
            calendarType = "solar",
            month = 5,
            day = 1,
            windowBeforeDays = 4,
            windowAfterDays = 3,
            isLight = false,
            bgTopHex = "#1A2930",
            bgMidHex = "#152028",
            bgBottomHex = "#0E161C",
            accentHex = "#F2C57C",
            secondaryAccentHex = "#5CA69A",
            primaryTextHex = "#F8F6F0",
            secondaryTextHex = "#CAD5D8",
            sealBgHex = "#C97D38",
            sealTextHex = "#FFF8EC",
            motif = "SUNLIT_RECORD_TICKET",
            sealChars = "假日",
            poeticTag = "五月微风 · 赴一场音乐假日",
            includeZodiacBadge = false,
            greetingTitle = "五一快乐 · 致敬每一份热爱",
            greetingBody = "辛苦了！趁着初夏假日放慢脚步，戴上耳机用限定复古留声票根海报记录旅途里的好听瞬间。",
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
            greetingTitle = "端午安康 · 粽香伴清歌",
            greetingBody = "艾叶青青，江风习习。云腕音乐为你准备了端阳青艾水墨限定海报，愿你仲夏顺意、岁岁安康。",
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
            greetingTitle = "七夕今宵 · 星河寄语",
            greetingBody = "金风玉露一相逢，便胜却人间无数。七夕星汉流云限定海报已点亮，愿好歌替你诉说温柔心事。",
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
            poeticTag = "清辉照万里 · 桂影入歌行",
            includeZodiacBadge = false,
            greetingTitle = "中秋团圆 · 明月共清音",
            greetingBody = "但愿人长久，千里共婵娟。中秋桂魄蟾宫限定海报已为你备好，赏月听歌时不妨生成一张圆月书签。",
        ),
        FestivalThemeSpec(
            id = "national_day",
            name = "国庆 · 锦绣山河",
            shortLabel = "国庆",
            calendarType = "solar",
            month = 10,
            day = 1,
            windowBeforeDays = 5,
            windowAfterDays = 6,
            isLight = false,
            bgTopHex = "#7A161A",
            bgMidHex = "#5A1014",
            bgBottomHex = "#39090D",
            accentHex = "#F2C978",
            secondaryAccentHex = "#D4523A",
            primaryTextHex = "#FFF8EE",
            secondaryTextHex = "#EFD9B6",
            sealBgHex = "#D9A84C",
            sealTextHex = "#540E12",
            motif = "NATIONAL_SILK_GOLD",
            sealChars = "华诞",
            poeticTag = "金秋绘山河 · 盛世共长歌",
            includeZodiacBadge = false,
            greetingTitle = "国庆欢愉 · 山河同声",
            greetingBody = "金秋十月，锦绣山河。云腕音乐推出国庆朱砂描金限定海报，愿你假期自在欢畅，一路好歌随行。",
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
            bgTopHex = "#F5EFE4",
            bgMidHex = "#ECE2D0",
            bgBottomHex = "#E2D5BE",
            accentHex = "#B47A38",
            secondaryAccentHex = "#9E4634",
            primaryTextHex = "#2A2218",
            secondaryTextHex = "#635442",
            sealBgHex = "#A54332",
            sealTextHex = "#FAF4EA",
            motif = "CHRYSANTHEMUM_MOUNTAIN",
            sealChars = "登高",
            poeticTag = "秋菊映霜天 · 登高听远风",
            includeZodiacBadge = false,
            greetingTitle = "重阳安康 · 登高听秋",
            greetingBody = "九九重阳，秋高气爽。重阳水墨远山秋菊限定海报已上线，在清朗秋色里收藏一段温暖词句。",
        ),
        FestivalThemeSpec(
            id = "halloween",
            name = "万圣夜 · 午夜胶片",
            shortLabel = "万圣",
            calendarType = "solar",
            month = 10,
            day = 31,
            windowBeforeDays = 4,
            windowAfterDays = 1,
            isLight = false,
            bgTopHex = "#1C1429",
            bgMidHex = "#140E20",
            bgBottomHex = "#0B0814",
            accentHex = "#F09B4B",
            secondaryAccentHex = "#9A6DD7",
            primaryTextHex = "#FAF4EC",
            secondaryTextHex = "#D2C4DF",
            sealBgHex = "#D8732A",
            sealTextHex = "#1B1126",
            motif = "MIDNIGHT_LANTERN_FILM",
            sealChars = "夜魅",
            poeticTag = "午夜暗光 · 神秘胶片夜",
            includeZodiacBadge = false,
            greetingTitle = "万圣夜 · 午夜音轨",
            greetingBody = "夜幕降临，南瓜暖灯亮起。万圣夜暗调胶片限定海报已就绪，来一张神秘电影感的午夜歌词海报吧。",
        ),
        FestivalThemeSpec(
            id = "winter_solstice",
            name = "冬至 · 寒梅映雪",
            shortLabel = "冬至",
            calendarType = "solar",
            month = 12,
            day = 21,
            windowBeforeDays = 4,
            windowAfterDays = 1,
            isLight = true,
            bgTopHex = "#F3F5F7",
            bgMidHex = "#E9EEF2",
            bgBottomHex = "#DFE6EC",
            accentHex = "#B34343",
            secondaryAccentHex = "#5D7285",
            primaryTextHex = "#1E252C",
            secondaryTextHex = "#51606E",
            sealBgHex = "#AD3B3B",
            sealTextHex = "#FBF7F5",
            motif = "PLUM_SNOW",
            sealChars = "冬至",
            poeticTag = "一阳来复时 · 踏雪听梅声",
            includeZodiacBadge = false,
            greetingTitle = "冬至安暖 · 寒梅听雪",
            greetingBody = "天时人事日相催，冬至阳生春又来。冬至寒梅映雪限定海报已备好，愿温暖旋律陪你度过长夜。",
        ),
        FestivalThemeSpec(
            id = "christmas",
            name = "圣诞 · 胶片冬夜",
            shortLabel = "圣诞",
            calendarType = "solar",
            month = 12,
            day = 25,
            windowBeforeDays = 5,
            windowAfterDays = 1,
            isLight = false,
            bgTopHex = "#132620",
            bgMidHex = "#1A322A",
            bgBottomHex = "#0E1C18",
            accentHex = "#E8C67B",
            secondaryAccentHex = "#C24646",
            primaryTextHex = "#FAF6EE",
            secondaryTextHex = "#D2DDD6",
            sealBgHex = "#B83B3B",
            sealTextHex = "#FAF4EC",
            motif = "PINE_SNOW_STAR",
            sealChars = "冬夜",
            poeticTag = "松烟冬夜 · 暖光落雪声",
            includeZodiacBadge = false,
            greetingTitle = "圣诞快乐 · 暖光冬夜",
            greetingBody = "冬夜飘雪，暖光微醺。圣诞 35mm 胶片散景限定海报已点亮，把你最爱的冬日旋律装进纪念票根里吧。",
        ),
        FestivalThemeSpec(
            id = "new_years_eve",
            name = "跨年夜 · 零点票根",
            shortLabel = "跨年",
            calendarType = "solar",
            month = 12,
            day = 31,
            windowBeforeDays = 3,
            windowAfterDays = 0,
            isLight = false,
            bgTopHex = "#11162B",
            bgMidHex = "#1A1E3A",
            bgBottomHex = "#0A0D1A",
            accentHex = "#F4CE7C",
            secondaryAccentHex = "#D67A8E",
            primaryTextHex = "#FCF8F0",
            secondaryTextHex = "#D0D4E6",
            sealBgHex = "#C85A44",
            sealTextHex = "#FFF8EC",
            motif = "COUNTDOWN_FIREWORK_TICKET",
            sealChars = "跨年",
            poeticTag = "零点钟声 · 赴下一场山海",
            includeZodiacBadge = false,
            greetingTitle = "跨年快乐 · 零点共赴新章",
            greetingBody = "告别这一年的喧嚣与温柔，跨年夜零点烟火纪念票根海报已解锁，选一首年度心头好迎接新年钟声吧。",
        ),
        FestivalThemeSpec(
            id = "new_year",
            name = "元旦 · 岁启新章",
            shortLabel = "元旦",
            calendarType = "solar",
            month = 1,
            day = 1,
            windowBeforeDays = 3,
            windowAfterDays = 2,
            isLight = false,
            bgTopHex = "#172038",
            bgMidHex = "#1E2B48",
            bgBottomHex = "#101728",
            accentHex = "#F0C97A",
            secondaryAccentHex = "#D46E4B",
            primaryTextHex = "#FCF7EE",
            secondaryTextHex = "#D3DBE8",
            sealBgHex = "#C64538",
            sealTextHex = "#FCF6EC",
            motif = "DAWN_NEW_YEAR",
            sealChars = "新元",
            poeticTag = "新元初晓 · 万象听新声",
            includeZodiacBadge = false,
            greetingTitle = "元旦快乐 · 岁启新章",
            greetingBody = "新年第一缕晨光已至。元旦限定纪念票根海报已为你开启，用第一首歌词定格全新的开始。",
        ),
    )

    private fun unescapeJson(raw: String): String = raw
        .replace("\\n", "\n")
        .replace("\\t", "\t")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")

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
                greetingTitle = extractString(tObj, "greetingTitle", ""),
                greetingBody = extractString(tObj, "greetingBody", ""),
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


/**
 * Tracks whether the cold-launch Festival Greeting Card has been shown for a given festival & year,
 * ensuring the user is greeted warmly once per festival per year without becoming intrusive.
 */
object FestivalGreetingPrefs {
    private const val PREF_NAME = "cloudwrist_festival_greeting_prefs"

    private fun keyFor(festivalId: String, year: Int): String = "shown_${festivalId}_$year"

    fun hasShown(context: Context, festivalId: String, year: Int): Boolean =
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(keyFor(festivalId, year), false)

    fun markShown(context: Context, festivalId: String, year: Int) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(keyFor(festivalId, year), true)
            .apply()
    }

    fun resetAll(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}
