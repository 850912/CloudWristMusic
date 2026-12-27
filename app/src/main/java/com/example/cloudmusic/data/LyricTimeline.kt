package com.cloudwrist.music.data

import androidx.compose.runtime.Immutable

@Immutable
data class LyricWord(val startMs: Long, val durationMs: Long, val text: String)

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String = "",
    val words: List<LyricWord> = emptyList(),
    val endTimeMs: Long = 0L,
    val isDuet: Boolean = false,
    val isBg: Boolean = false,
    val romanization: String = "",
)

object LyricTimeline {
    private val timestamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("\\[offset:([+-]?\\d+)]", RegexOption.IGNORE_CASE)
    private val timedLineHeader = Regex("^\\[(\\d+),(\\d+)](.*)$")
    private val yrcWordToken = Regex("\\((\\d+),(\\d+),(?:\\d+)\\)")
    private val krcWordToken = Regex("<(\\d+),(\\d+),(?:\\d+)>")
    private val wordTimestamp = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private val leadingCreditPattern = Regex(
        """^[【\[（(]?\s*(?:""" +
            """(?:(?:前奏|间奏|尾奏|主歌|副歌|桥段|过门|引子|序曲|尾声|器乐|乐器|弦乐|管弦|管乐|铜管|木管|民乐|国乐|电声|电子|电音|摇滚|爵士|说唱|Rap|钢琴|吉他|电吉他|木吉他|古典吉他|箱琴|贝斯|贝司|键盘|鼓|鼓组|架子鼓|打击乐|合成器|大提琴|小提琴|中提琴|古筝|古琴|二胡|笛子|长笛|琵琶|箫|唢呐|口琴|萨克斯|小号|圆号|长号|节奏|旋律|和声|合声|和音|人声|声乐|音频|声音|音效|后期|配乐|伴奏|原创|原|重|重新|联合|共同|合作|协助|辅助|追加|额外|现场|Live|中文|粤语|英文|日文|韩文|改编|译|杜比全景声|全景声|空间音频|贴唱|分轨|前置|海外|短视频(?:平台)?)\s*)?(?:编曲|作曲|作词|填词|谱曲|词曲|编写|编排|编配|配器|演奏|弹奏|吹奏|拉奏|独奏|领奏|Solo|录制|录音|录唱|混音|混录|混缩|缩混|母带|制作|制作人?|监制|监唱|统筹|指导|设计|编辑|修音|调音|调校|调教|校准|对轨|处理|后期|采样|编程|演唱|配唱|伴唱|伴舞|编舞|和声|合声|和音|伴音|协力|协助|助理)|""" +
            """词|曲|词曲|词编|曲编|词曲编|词曲唱|编混|原词|原曲|原词曲|原歌名|原版|原编曲|原翻|原著|中文词(?:SA)?|粤语词|英文词|日文词|韩文词|说唱词|改编|改编词|改编曲|改编词曲|歌词改编|词协力|曲协力|总制作人|执行制作人?|执行制作|音乐制作|制作统筹|制作总监|制作团队|制作公司|制作方|制作单位|""" +
            """总监制|联合监制|执行监制|音乐监制|项目监制|监棚|监唱|总监|音乐总监|艺术总监|企划总监|项目总监|视觉统筹|发行统筹|宣发统筹|歌曲统筹|艺人制作统筹|短视频(?:平台)?(?:总)?统筹|短视频(?:平台)?宣推|出品人?|出品方?|出品公司|出品单位|发行|发行方?|发行公司|发行单位|发行平台|音乐发行|版权发行|全球发行|数字发行|联合出品|联合发行|厂牌|唱片公司|工作室|录音工作室|混音工作室|母带工作室|制作工作室|""" +
            """企划|总企划|项目总企划|音乐企划|特别企划|联合企划|企划统筹|企划团队|企划方|企宣|企业宣传|项目企划|项目统筹|项目协力|项目营销|艺人统筹|艺统|艺人经纪(?:公司)?|经纪|词曲统筹|统筹|统筹策划|总策划|策划|宣发|宣传|宣推|宣推团队|推广|助力推广|推广曲|推广平台|联合推广|营销|营销团队|营销推广|运营|顾问|总顾问|主催|""" +
            """混音母带(?:处理|工程|工程师|师|室|棚|制作)?|母带混音(?:处理|工程|工程师|师|室|棚)?|缩混母带(?:处理|工程|工程师|师)?|录混母带|前置混音|""" +
            """混音师|混音助理|混音室|混音棚|混音工程|混音工程师|分轨|分轨混音|分轨制作|分轨后期|贴唱|贴唱混音|贴唱后期|鼓录音|鼓录音室|鼓录制|鼓组编程|鼓组音频编辑|电脑工程|音准调校|海外配唱执行|""" +
            """母带后期(?:处理|制作|工程|工程师|师|室|棚|录音室)?|母带工程|母带处理|母带师|母带助理|母带工程师|母带室|母带棚|录音师|录音助理|录音工程师|录音棚|录音室|录混|音频工程师|""" +
            """歌词提供|词曲提供|音源提供|歌词来源|歌词贡献|歌词编辑|歌词校对|歌词制作|滚动歌词(?:制作)?|歌词翻译|翻译贡献|翻译者?|译者|校对|打轴|时间轴|上传者?|提供|来源|发布者?|""" +
            """歌名|歌曲名|歌曲名称|曲名|歌曲|专辑|发行时间|发行日期|年代|语种|语言|语言代码|版本|时长|""" +
            """歌曲家|歌唱家|音乐家|演奏家|艺术家|剪纸艺术家|词作家|曲作家|词曲作家|词曲作者|作词者|作曲者|编曲者|演唱者|演奏者|创作者|创作|作者|音乐人|""" +
            """声乐指导|声乐监制|歌唱指导|艺术指导(?:老师)?|指导老师|主唱|原唱|原唱歌手|翻唱|独唱|领唱|领舞|合唱|合唱团|童声|童声合唱|女声|男声|花脸|念白|吟唱|歌手|艺人|表演者|队长|特别出演|友情出演|""" +
            """吉他|电吉他|木吉他|古典吉他|箱琴|竖琴|竖琴吉他|贝斯|贝司|低音提琴|低音吉他|钢琴|电钢琴|键盘|键盘手|手碟|手风琴|口风琴|班卓琴|鼓|鼓手|鼓机|架子鼓|打击乐|弦乐|弦乐团|弦乐指挥|管弦|管弦乐|管弦乐团|大提琴|大提|小提琴|小提|第一小提琴|第二小提琴|中提琴|中提|古筝|古琴|二胡|板胡|马头琴|笛|笛子|笛萧|萧笛|长笛|琵琶|箫|唢呐|口琴|萨克斯|萨克斯风|次中音萨克斯|小号|圆号|长号|富鲁格|民乐|配乐|伴奏|乐器|乐队|乐团|指挥|合成器|音响|采样来源|原曲采样|""" +
            """前奏|间奏|尾奏|封面|封设|封面设计|封面制作|平面设计|美术|美术设计|曲绘|作画|画师|图画|漫画|滤镜|灯光|妆造|造型|发型|导演|编导|编剧|编舞师?|编著|编唱|剧情|场景|场景提供|舞台|舞团|舞曲|舞蹈|书法|PV|MV|文案|视觉|视觉设计|设计|美工|海报|海报设计|题字|题记|鸣谢|特别鸣谢|鸣谢单位|支持单位|指导单位|""" +
            """版权|版权方?|版权公司|版权归属|代理公司|版权运营|版权所有|版权声明|词曲版权|词曲代理|词版权|曲版权|授权|商用授权|商业授权|词曲授权|商务|商务合作|网易音乐人商务合作|飓风计划商务合作|特别合作|战略合作|音乐合作|官方指定音乐合作伙伴|指定音乐合作伙伴|合作伙伴|合作者|业务联系|业务邮箱|邮箱地址|邮件|联系方式|微信|微博|抖音|快手|QQ|""" +
            """作詞|編曲|唄|歌唱|収録|録音|작사|작곡|편곡|노래|보컬|믹싱|마스터링|""" +
            """Title|Song(?:\s+Title|\s+Name)?|Artists?|Singers?|Singing|Vocalist|Perform(?:ed|ing|ers?)?(?:\s+By)?|Album|Release(?:\s+Date)?|Duration|Length|Lang(?:uage)?|Ver(?:sion)?|Provided(?:\s+by)?|Lyrics?\s+Provided(?:\s+by)?|Source|Translator|Translated(?:\s+by)?|Romanized(?:\s+by)?|Timed(?:\s+by)?|Synced(?:\s+by)?|LRC(?:\s+by)?|Created(?:\s+by)?|Credit|""" +
            """O\.?P\.?|S\.?P\.?|O\.?A\.?|O\.?C\.?|O\.?T\.?|A&R|PGM|COS|CV|ISRC|Administer(?:ed|ing|s)?(?:\s+By)?|Agency|Original\s+(?:Publisher|Lyrics|Title|Writer)(?:\s+by)?|Sub[- ]?Publisher|Publish(?:ed|ing|ers?)?(?:\s+By)?|Publishing\s+Group(?:\s+Administered\s+By)?|Distributor|Distribution|Label|Copyright|Manufactur(?:y|ed|ing)(?:\s+By)?|""" +
            """(?:(?:Intro|Outro|Interlude|String|Vocal|Vocals|Music|Co[- ]?|Dolby\s+Atmos|Spatial\s+Audio|Additional|Assistant|Digital|Pro[- ]?Tools)\s+)?(?:Lyrics?|Lyricists?|Composed(?:\s+By)?|Composers?|Composing|Arranged(?:\s+By)?|Arrangements?|Arrangers?|Arranging|Produced(?:\s+By)?|Producers?|Producing|Executive(?:\s+Producer)?|Writt?en(?:\s+By)?|Writter|Author(?:ing|s)?|Direct(?:ed|ing|ors?)(?:\s+By)?|Edit(?:ed|ing|ors?)(?:\s+By)?|Engineers?|Engineered(?:\s+By)?|Engineering|""" +
            """Vocals?|Backing\s+Vocals?|Background\s+Vocals?|Voice|Chorus|Harmony|Child(?:\s+Choir(?:\s+Instruction)?|\s+Lead)?|Lead(?:ers?)?|Mixed(?:\s+By)?|Mixers?|Mixing(?:\s+Studio)?|Mix(?:ing)?\s*(?:&|and|/)\s*Master(?:ing|ed)?|Mix\s+Engineered\s+by|Mix\s+Engineers?|Master(?:ed|ing|s)?(?:\s+By)?|Mastering\s+Engineers?|Record(?:ed|ing|ings|ers?|s)?(?:\s+(?:At|By))?|Sound\s+Engineer|Audio|Autotune|Post[- ]?Production|All\s+Instruments|Guitar|A\.?Guitar?|E\.?Guitar|Acoustic\s+Guitar|Electric\s+Guitar|Bass(?:\s+Guitar)?|Piano|Keyboard(?:s)?|Drums?|Drum\s+Programming|Percussion|Program(?:ming)?(?:\s+by)?|Sample(?:d|s|ing)?|Main\s+Sample|Synth(?:esizers?)?|Strings?|Surround|Studio|Art\s+Direction|Cover\s+Design|Visual\s+Design)""" +
            """)(?:\s+[A-Za-z][A-Za-z0-9&/\- ]{0,28})?(?:\s*(?:[/／&＆、·+]|与|和|及|暨)\s*[\u4e00-\u9fa5A-Za-z]{1,12})*(?:\s*[（(][^）)]{1,24}[）)])?(?:\s*(?:[】\]）)]\s*\S+.*|by\s+.+|(?:[:：/／|｜]|[-—–]\s+|\s+[-—–]\s*).*))$""",
        RegexOption.IGNORE_CASE,
    )

    // Matches space-separated credit lines without colon/dash (e.g. "前奏编曲 张三", "混音母带 谭玉堂", "改编词曲 邓紫棋", "OP 某公司")
    private val spaceSeparatedCreditPattern = Regex(
        """^(?:""" +
            """(?:(?:前奏|间奏|尾奏|主歌|副歌|桥段|过门|器乐|乐器|弦乐|管弦|民乐|钢琴|吉他|键盘|贝斯|鼓|电子|电音|摇滚|和声|合声|人声|音频|后期|配乐|伴奏|原创|原|重|重新|联合|协助|现场|改编|杜比全景声|全景声|空间音频)\s*)?(?:作词|作曲|填词|谱曲|词曲|编曲|编写|编排|演奏|录制|录音|混音|混缩|缩混|母带|制作人?|监制|监唱)|""" +
            """改编词曲|改编词|改编曲|歌词改编|原词曲|原词|原曲|词协力|曲协力|混音母带(?:处理|工程|工程师|师|室|棚)?|母带混音|母带后期(?:处理|制作)?|母带处理|母带工程|缩混母带|录混|""" +
            """联合监制|执行监制|出品人?|发行|企划|总企划|企宣|统筹|总策划|艺统|项目企划|项目统筹|项目总监|总顾问|后期|混音师|混音室|混音棚|母带师|母带室|母带棚|录音师|录音室|录音棚|封设|""" +
            """和声|合声|和音|合音|配唱|配唱制作人|吉他|电吉他|木吉他|贝斯|贝司|钢琴|键盘|鼓手|弦乐|""" +
            """OP|SP|OA|OC|OT|PGM|ISRC|Lyrics(?:\s+By)?|Lyricist|Composed\s+By|Composer|Arranged\s+By|Arranger|Produced\s+By|Producer|Written\s+By|Mixed\s+By|Mixing|Mastered\s+By|Mastering|Recorded\s+By|Vocals""" +
            """)(?:\s*(?:[/／&＆、·+]|与|和|及)\s*[\u4e00-\u9fa5A-Za-z]{1,10})*\s+[\u4e00-\u9fa5A-Za-z0-9·•()（）/／&＆、@._\-'\s]{1,36}$""",
        RegexOption.IGNORE_CASE,
    )

    // Matches any compound Chinese credit label ending with a production/crew role suffix + colon (e.g. "封面拍摄制作：阳棽", "音编修音：谭玉堂", "艺人经纪：青小桔@青桔娱乐")
    private val roleSuffixCreditPattern = Regex(
        """^[【\[（(]?\s*[\u4e00-\u9fa5A-Za-z0-9/／&＆、·+\s]{0,14}(?:""" +
            """拍摄|摄影|修音|音编|调音|调校|对轨|经纪人?|企划|统筹|监制|出品人?|发行|宣发|宣传|推广|营销|""" +
            """提供|来源|贡献|校对|打轴|时间轴|翻译|上传|歌曲家|歌唱家|音乐家|演奏家|词作家|曲作家|作者|演唱者|演奏者|歌名|曲名|专辑|""" +
            """设计|美工|视觉|文案|版权|授权|代理|鸣谢|录音|录唱|混音|缩混|混缩|母带|编曲|作曲|作词|填词|谱曲|""" +
            """制作人?|制作|编写|编排|演奏|录制|配唱|伴唱|和声|合声|和音|声乐|指导|助理|工程|工程师|""" +
            """工作室|录音棚|录音室|混音棚|混音室|母带棚|母带室|唱片|厂牌""" +
            """)(?:制作|处理|设计|工程|工程师|团队|公司|单位|方|室|棚|人|师)?(?:\s+[A-Za-z][A-Za-z0-9&/\- ]{0,28})?\s*[】\]）)]?\s*[:：]\s*.*$""",
        RegexOption.IGNORE_CASE,
    )

    // Matches any credit line whose value tags a studio/label with "@" (e.g. "xxx：青小桔@青桔娱乐", "混音：周天澈@Studio21A")
    private val atStudioCreditPattern = Regex(
        """^[\u4e00-\u9fa5A-Za-z0-9/／&＆、·+\s]{1,14}[:：]\s*[^\n]{1,36}@[\u4e00-\u9fa5A-Za-z0-9_\-\.]{1,24}.*$""",
    )

    // Matches standalone instrumental / section placeholder lines (e.g. "前奏", "（间奏）", "纯音乐，请欣赏")
    private val standaloneInstrumentalPattern = Regex(
        """^[\s（(\[【「『—\-~～·•]*?(?:纯音乐[，,\s]*请(?:您)?欣赏|此歌曲为没有填词的纯音乐.*|前奏|间奏|尾奏|音乐前奏|音乐间奏|音乐尾奏|Instrumental)[\s）)\]】」』—\-~～·•]*$""",
        RegexOption.IGNORE_CASE,
    )

    // Matches anti-cover / copyright / licensing / platform promo / AI subtitle disclaimer lines anywhere in lyrics
    private val copyrightDisclaimerPattern = Regex(
        """.*(?:""" +
            """禁止翻唱|不得翻唱|谢绝翻唱|请勿翻唱|严禁翻唱|禁止二创|禁止商用|""" +
            """未经(?:著作权人|版权方|权利人|官方|书面)?(?:许可|授权).{0,24}(?:翻唱|翻录|使用|商用|转载|传播|盗版|不得|禁止)|""" +
            """未经.{0,12}(?:不得|禁止)|""" +
            """版权所有.{0,16}(?:翻版必究|违者必究|未经\s*许可|保留一切权利|请勿\s*使用)|""" +
            """本作品声明.{0,18}著作权权利保留|""" +
            """(?:本歌曲|本作品|该歌曲).{0,16}(?:商用授权|商业授权|授权|版权归|未经许可)|""" +
            """已获得.{0,14}授权|""" +
            """(?:商业|商用|词曲|翻唱)授权.{0,12}(?:联系|请|：|:)|""" +
            """著作权人书面许可|""" +
            """本字幕由\s*TME\s*AI\s*技术生成|本歌词由.{0,12}AI.{0,12}生成|""" +
            """部分素材源自网络|""" +
            """酷我音乐.{0,8}特别出品|""" +
            """酷狗(?:音乐)?.{0,8}(?:星曜计划|国潮|就是歌多|万物皆可\s*dj)|""" +
            """听国潮.{0,8}酷狗|听\s*dj.{0,6}到中国酷狗|""" +
            """星曜计划.{0,8}企划|黑胶复刻|""" +
            """此歌曲由\s*Vemus\s*未音\s*APP|""" +
            """本歌曲来自.{0,8}飓风计划|10亿现金激励.{0,8}千亿流量扶持|""" +
            """想听的歌在评\s*论区""" +
            """).*""",
        RegexOption.IGNORE_CASE,
    )

    // Matches standalone project/campaign/label banners (e.g. "「飓风计划」", "青云计划", "网易飓风工作室", "特别企划·xxx")
    private val projectBannerPattern = Regex(
        """^[「【《\[\(（『]?\s*(?:""" +
            """(?:特别企划|联合企划|音乐企划|企划|出品|发行|制作|后期|监制|推广|版权)\s*[·•\-—:：\s].{1,30}|""" +
            """[\u4e00-\u9fa5A-Za-z0-9·•\-]{1,14}(?:计划|企划|工作室|音乐人|厂牌|唱片|Music\s*Lab|LAB|Project)(?:\s*[·•\-—]\s*[\u4e00-\u9fa5A-Za-z0-9]{1,14})?""" +
            """)\s*[」】》\]\)）』]?$""",
        RegexOption.IGNORE_CASE,
    )

    private val lyricProviderSentencePattern = Regex(
        """^(?:感谢.{1,20}提供(?:歌词|翻译|时间轴)?|歌词(?:由|来自).{1,24}(?:提供|整理|制作|翻译|校对)|本歌词(?:由|来自).{1,24}).*$""",
        RegexOption.IGNORE_CASE,
    )
    private val headerCleanRegex = Regex("""[\s\p{Punct}（）【】《》「」『』·•—–~～、，。！？：；“”‘’]+""")

    private fun isTitleOrArtistHeaderLine(text: String, songTitle: String, songArtist: String): Boolean {
        val normLine = SongInfoMatch.simplify(text).lowercase().replace(headerCleanRegex, "")
        if (normLine.isEmpty()) return false
        val normTitle = SongInfoMatch.simplify(songTitle).lowercase()
            .replace(Regex("""[（(\[【][^）)\]】]{1,20}[）)\]】]"""), "")
            .replace(headerCleanRegex, "")
        val normArtist = SongInfoMatch.simplify(songArtist).lowercase()
            .substringBefore('/').substringBefore('、').substringBefore('&')
            .replace(headerCleanRegex, "")
        if (normTitle.length >= 1 && normLine == normTitle) return true
        if (normArtist.length >= 2 && normLine == normArtist) return true
        if (normTitle.isNotEmpty() && normArtist.isNotEmpty()) {
            if (normLine == "$normTitle$normArtist" || normLine == "$normArtist$normTitle") return true
        }
        return false
    }

    private fun matchesCreditOrMeta(t: String): Boolean {
        if (leadingCreditPattern.matches(t)) return true
        if (lyricProviderSentencePattern.matches(t)) return true
        if (spaceSeparatedCreditPattern.matches(t)) return true
        if (roleSuffixCreditPattern.matches(t)) return true
        if (atStudioCreditPattern.matches(t)) return true
        if (copyrightDisclaimerPattern.matches(t)) return true
        if (projectBannerPattern.matches(t)) return true
        if (standaloneInstrumentalPattern.matches(t)) return true
        return false
    }

    private fun isMetadataOrCreditLine(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return true
        if (t.startsWith("{") && t.endsWith("}") && (t.contains("\"tx\"") || t.contains("\"c\"") || t.contains("\"t\""))) return true
        if (matchesCreditOrMeta(t)) return true
        val simplified = SongInfoMatch.simplify(t)
        if (simplified != t && matchesCreditOrMeta(simplified)) return true
        return false
    }

    /**
     * Strips trailing prose punctuation (commas, periods, semicolons, colons, enumeration commas)
     * from lyric line endings while preserving expressive punctuation (?, !, ..., quotes, parens, apostrophes).
     */
    private fun stripTrailingLinePunctuation(raw: String): String {
        val trimmed = raw.trimEnd()
        if (trimmed.isEmpty()) return trimmed
        var end = trimmed.length
        while (end > 0) {
            val ch = trimmed[end - 1]
            val shouldStrip = when (ch) {
                '，', ',', '。', '、', '；', ';', '：', ':' -> true
                '.' -> {
                    // Preserve ellipsis (".." / "...") and only strip a standalone trailing period
                    val prevIsDot = end >= 2 && trimmed[end - 2] == '.'
                    !prevIsDot
                }
                else -> ch.isWhitespace()
            }
            if (shouldStrip) {
                end--
            } else {
                break
            }
        }
        return if (end == 0) trimmed else trimmed.substring(0, end)
    }

    private fun stripTrailingPunctuationFromWords(words: List<LyricWord>, cleanedLineText: String): List<LyricWord> {
        if (words.isEmpty()) return words
        val originalConcat = words.joinToString("") { it.text }.trimEnd()
        if (originalConcat == cleanedLineText) return words
        val mutable = words.toMutableList()
        while (mutable.isNotEmpty()) {
            val last = mutable.last()
            // Check if the entire token is just trailing punctuation/whitespace first
            val allStrippable = last.text.isNotEmpty() && last.text.all { ch ->
                ch in "，,。、；;：:." || ch.isWhitespace()
            } && !last.text.contains("..")
            if (allStrippable) {
                if (mutable.size == 1) break
                mutable.removeAt(mutable.lastIndex)
                continue
            }
            val cleanedLast = stripTrailingLinePunctuation(last.text)
            if (cleanedLast == last.text) break
            mutable[mutable.lastIndex] = last.copy(text = cleanedLast)
            break
        }
        return mutable
    }

    private fun time(match: MatchResult): Long? {
        val seconds = match.groupValues[2].toLong()
        if (seconds >= 60) return null
        val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return match.groupValues[1].toLong() * 60_000 + seconds * 1_000 + fraction
    }

    private val numericDecEntity = Regex("&#(\\d+);")
    private val numericHexEntity = Regex("&#[xX]([0-9a-fA-F]+);")

    fun decodeEntities(raw: String): String {
        if (raw.isEmpty() || (!raw.contains('&') && !raw.contains('%'))) return raw
        var out = raw
            .replace("&amp;", "&")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&#39;", "'")
            .replace("&#34;", "\"")
            .replace("&#38;", "&")
            .replace("&#58;", ":")
            .replace("&#10;", " ")
            .replace("%20", " ")
            .replace("%27", "'")
            .replace("%26", "&")
        if (out.contains("&#")) {
            out = numericDecEntity.replace(out) { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else m.value
            }
            out = numericHexEntity.replace(out) { m ->
                val code = m.groupValues[1].toIntOrNull(16)
                if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else m.value
            }
        }
        return out
    }

    fun plainText(text: String): String =
        decodeEntities(wordTimestamp.replace(timestamp.replace(text, ""), "").trim())

    /**
     * Prevents positive lyric offset from prematurely illuminating the first word
     * when playback has not started yet (position == 0 and paused).
     */
    fun effectiveLyricPosition(reportedMs: Long, offsetMs: Int, playing: Boolean): Long {
        val safeReported = reportedMs.coerceAtLeast(0L)
        if (!playing && safeReported <= 0L) return 0L
        return (safeReported + offsetMs).coerceAtLeast(0L)
    }

    /**
     * Strict Apple Music / AMLL sustained-note (真正拉长音) detector:
     * - CJK (Chinese / Japanese / Korean): at most 2 CJK chars (rejects multi-char phrases merged into 1 span),
     *   total held duration >= 1200ms AND average per-character duration >= 1000ms.
     * - Latin / English: single word (no whitespace), 2..7 letters, held >= 1250ms.
     * Prevents falsely glowing ordinary slow-tempo lyrics.
     */
    fun shouldEmphasizeWord(wordText: String, durationMs: Long): Boolean {
        if (durationMs < 1_200L) return false
        val trimmed = wordText.trim()
        if (trimmed.isEmpty()) return false
        val cjkCount = trimmed.count { ch ->
            val code = ch.code
            (code in 0x4E00..0x9FFF) || (code in 0x3400..0x4DBF) ||
                (code in 0x3040..0x30FF) || (code in 0xAC00..0xD7AF)
        }
        if (cjkCount > 0) {
            if (cjkCount > 2) return false
            return (durationMs / cjkCount) >= 1_000L
        }
        if (trimmed.any { it.isWhitespace() }) return false
        val letterCount = trimmed.count { it.isLetter() }
        return durationMs >= 1_250L && letterCount in 2..7 && trimmed.length <= 7
    }

    fun isLongSyllable(durationMs: Long, isLastInLine: Boolean): Boolean =
        durationMs >= 1_000L || (isLastInLine && durationMs >= 800L)

    /**
     * Returns true iff [result] actually contains usable word-by-word timing data
     * (from AMLL TTML, NetEase YRC, Kugou KRC, or enhanced LRC).
     */
    fun hasWordSyncedContent(result: LyricsResult?): Boolean {
        if (result == null) return false
        if (result.ttmlText.isBlank() && result.wordSyncedText.isBlank() && !result.text.contains('<')) {
            return false
        }
        return parse(result, preferWordSynced = true).any { line ->
            line.words.isNotEmpty() && line.words.joinToString("") { it.text } == line.text
        }
    }

    /**
     * Returns true iff [result] actually parses into timestamped (synced) lyric lines.
     * Prevents plain unsynced text (no `[mm:ss.xx]` timestamps) from being cached or treated as synced.
     */
    fun hasSyncedTimeline(result: LyricsResult?): Boolean {
        if (result == null) return false
        val lines = parse(result, preferWordSynced = true)
        val timedCount = lines.count { it.timeMs >= 0L }
        return timedCount >= 2 || (lines.size == 1 && timedCount == 1)
    }

    private fun enhancedWords(content: String, shift: Long): List<LyricWord> {
        val markers = wordTimestamp.findAll(content).toList()
        return markers.mapIndexedNotNull { index, marker ->
            val start = time(marker) ?: return@mapIndexedNotNull null
            val next = markers.getOrNull(index + 1)
            val value = content.substring(marker.range.last + 1, next?.range?.first ?: content.length)
            if (value.isBlank()) return@mapIndexedNotNull null
            val end = next?.let(::time) ?: (start + 400)
            LyricWord((start + shift).coerceAtLeast(0), (end - start).coerceAtLeast(1), value)
        }
    }

    fun parse(text: String): List<LyricLine> {
        val shift = offset.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return text.lineSequence().flatMap { raw ->
            val times = timestamp.findAll(raw).toList()
            val content = timestamp.replace(raw, "").trim()
            val plain = plainText(content)
            val timedWords = enhancedWords(content, shift)
            if (plain.isBlank()) emptySequence()
            else if (times.isEmpty()) {
                timedWords.firstOrNull()?.let { first ->
                    val end = timedWords.lastOrNull()?.let { it.startMs + it.durationMs } ?: 0L
                    sequenceOf(LyricLine(first.startMs, plain, words = timedWords, endTimeMs = end))
                } ?: emptySequence()
            } else times.asSequence().mapNotNull { match ->
                val start = time(match) ?: return@mapNotNull null
                val firstStart = times.firstNotNullOfOrNull(::time) ?: start
                val delta = start - firstStart
                val shiftedWords = timedWords.map { it.copy(startMs = (it.startMs + delta).coerceAtLeast(0)) }
                val end = shiftedWords.lastOrNull()?.let { it.startMs + it.durationMs } ?: 0L
                LyricLine(
                    timeMs = (start + shift).coerceAtLeast(0),
                    text = plain,
                    words = shiftedWords,
                    endTimeMs = end,
                )
            }
        }.sortedBy { it.timeMs }.distinct().toList()
    }

    /**
     * Strips leading credit/metadata lines (作词/作曲/编曲/制作人/混音/OP/SP/JSON credit headers,
     * and 00:00 "Title - Artist" headers) while stopping immediately at the first real lyric line.
     */
    fun stripLeadingMetadata(
        lines: List<LyricLine>,
        songTitle: String = "",
        songArtist: String = "",
    ): List<LyricLine> {
        if (lines.isEmpty()) return lines
        // 1. Strip leading credit / provider / project-plan / copyright / song-title / "Title - Artist" headers
        var start = 0
        val maxHeadScan = minOf(lines.size - 1, 32)
        while (start < maxHeadScan) {
            val line = lines[start]
            val text = line.text.trim()
            val isLeadingTitleHeader = start <= 3 &&
                (line.timeMs <= 15_000L || line.timeMs < 0L) &&
                (songTitle.isNotBlank() || songArtist.isNotBlank()) &&
                isTitleOrArtistHeaderLine(text, songTitle, songArtist)
            val isLeadingDashHeader = start <= 3 &&
                (line.timeMs in 0L..15_000L || line.timeMs < 0L) &&
                (text.contains(" - ") || text.contains(" — ") || text.contains(" – ")) &&
                text.length <= 48
            val isMeta = isMetadataOrCreditLine(text) || isLeadingTitleHeader || isLeadingDashHeader
            if (isMeta) {
                start++
            } else {
                break
            }
        }
        // 2. Strip trailing credit / project-plan / copyright lines at the end of lyrics
        var end = lines.size
        val minTailIdx = maxOf(start + 1, lines.size - 12)
        while (end > minTailIdx) {
            val text = lines[end - 1].text.trim()
            if (isMetadataOrCreditLine(text)) {
                end--
            } else {
                break
            }
        }
        val sliced = if (start < end) lines.subList(start, end) else lines
        // 3. Remove any remaining credit/metadata, project banner, or copyright/anti-cover lines anywhere in the song
        val filtered = sliced.filterNot { line ->
            if (line.isBg) return@filterNot false
            val t = line.text.trim()
            isMetadataOrCreditLine(t)
        }.ifEmpty { sliced }
        return filtered.map { line ->
            val decText = stripTrailingLinePunctuation(decodeEntities(line.text))
            val decTrans = stripTrailingLinePunctuation(decodeEntities(line.translation))
            val decRoman = stripTrailingLinePunctuation(decodeEntities(line.romanization))
            val rawWords = if (line.words.isEmpty()) emptyList() else line.words.map { w -> w.copy(text = decodeEntities(w.text)) }
            val decWords = stripTrailingPunctuationFromWords(rawWords, decText)
            if (decText == line.text && decTrans == line.translation && decRoman == line.romanization && decWords == line.words) {
                line
            } else {
                line.copy(text = decText, translation = decTrans, romanization = decRoman, words = decWords)
            }
        }
    }

    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val middle = (low + high).ushr(1)
            if (lines[middle].timeMs <= positionMs) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }

    fun effectiveEndMs(lines: List<LyricLine>, index: Int): Long {
        if (index !in lines.indices) return 0L
        val line = lines[index]
        if (line.endTimeMs > line.timeMs) return line.endTimeMs
        val lastWordEnd = line.words.lastOrNull()?.let { it.startMs + it.durationMs }
        if (lastWordEnd != null && lastWordEnd > line.timeMs) return lastWordEnd
        for (j in (index + 1) until lines.size) {
            if (lines[j].timeMs > line.timeMs) return lines[j].timeMs
        }
        return line.timeMs + 4_000L
    }

    /**
     * Returns all concurrently active lyric line indices at [positionMs], supporting:
     * 1) Overlapping vocal tails (previous line still finishing while next line starts),
     * 2) Simultaneous duet / chorus / background vocal lines singing at the same time.
     */
    fun activeIndices(
        lines: List<LyricLine>,
        positionMs: Long,
        primaryIndex: Int = activeIndex(lines, positionMs),
    ): Set<Int> {
        if (lines.isEmpty() || primaryIndex !in lines.indices) return emptySet()
        val result = linkedSetOf(primaryIndex)
        val from = (primaryIndex - 3).coerceAtLeast(0)
        val to = (primaryIndex + 2).coerceAtMost(lines.lastIndex)
        for (i in from..to) {
            val line = lines[i]
            if (positionMs >= line.timeMs && positionMs < effectiveEndMs(lines, i)) {
                result += i
            }
        }
        return result
    }

    /**
     * Packs `(scrollAnchor, coActive)` into a single primitive `Long` (zero Set allocation, Compose-stable):
     * - High 32 bits: `scrollAnchor` (earliest still-singing line; stays steady during genuine overlap).
     * - Low 32 bits: `coActive` (second simultaneously-singing line, or `-1` when only one line is active).
     * Requires a genuine >= 350ms overlap (or simultaneous start within 200ms) so minor YRC/TTML
     * tail rounding on ordinary solo lines never double-triggers recomposition or twitches the list.
     */
    /**
     * True vocal end time for overlap detection: prefers the actual last sung word's end
     * over YRC/KRC padded line container durations (which often include 300-800ms of trailing
     * silence after the last word, falsely freezing scroll and causing a pause between lines).
     */
    fun vocalEndMs(lines: List<LyricLine>, index: Int): Long {
        if (index !in lines.indices) return 0L
        val line = lines[index]
        val lastWordEnd = line.words.lastOrNull()?.let { it.startMs + it.durationMs }
        if (lastWordEnd != null && lastWordEnd > line.timeMs) {
            return if (line.endTimeMs > line.timeMs) minOf(line.endTimeMs, lastWordEnd) else lastWordEnd
        }
        return effectiveEndMs(lines, index)
    }

    fun activePairPacked(
        lines: List<LyricLine>,
        positionMs: Long,
        primaryIndex: Int = activeIndex(lines, positionMs),
    ): Long {
        if (lines.isEmpty() || primaryIndex !in lines.indices) {
            return packPair(-1, -1)
        }
        var earliest = primaryIndex
        var latest = primaryIndex
        val from = (primaryIndex - 2).coerceAtLeast(0)
        val to = (primaryIndex + 1).coerceAtMost(lines.lastIndex)
        val primaryLine = lines[primaryIndex]
        val primaryStart = primaryLine.timeMs
        val primaryVocalEnd = vocalEndMs(lines, primaryIndex)
        for (i in from..to) {
            if (i == primaryIndex) continue
            val line = lines[i]
            val endMs = vocalEndMs(lines, i)
            if (positionMs < line.timeMs || positionMs >= endMs) continue
            val simultaneousStart = kotlin.math.abs(line.timeMs - primaryStart) <= 200L
            val minOverlapMs = if (line.isDuet != primaryLine.isDuet || line.isBg || primaryLine.isBg) 400L else 650L
            val genuineOverlap = if (i < primaryIndex) {
                (endMs - primaryStart) >= minOverlapMs && positionMs < (endMs - 40L)
            } else {
                (primaryVocalEnd - line.timeMs) >= minOverlapMs
            }
            if (simultaneousStart || genuineOverlap) {
                if (i < earliest) earliest = i
                if (i > latest) latest = i
            }
        }
        val co = if (latest != earliest) latest else -1
        return packPair(earliest, co)
    }

    fun packPair(anchor: Int, coActive: Int): Long =
        (anchor.toLong() shl 32) or (coActive.toLong() and 0xFFFF_FFFFL)

    fun unpackAnchor(packed: Long): Int = (packed shr 32).toInt()
    fun unpackCoActive(packed: Long): Int = packed.toInt()

    private val explicitDuetTag = setOf("男", "女", "合", "合唱", "男声", "女声", "male", "female", "all", "both", "a", "b")
    private val chorusTag = setOf("合", "合唱", "all", "both", "合声", "齐唱")
    private val anySpeakerPrefix = Regex(
        "^(\\s*[（(\\[]?([\\u4e00-\\u9fa5A-Za-z0-9·•]{1,10})[）)\\]]?\\s*[:：]\\s*)(.+)$",
    )

    private fun trimLeadingCharsFromWords(words: List<LyricWord>, charsToDrop: Int): List<LyricWord> {
        if (words.isEmpty() || charsToDrop <= 0) return words
        var remaining = charsToDrop
        val out = ArrayList<LyricWord>(words.size)
        for (w in words) {
            if (remaining <= 0) {
                out += w
            } else if (w.text.length <= remaining) {
                remaining -= w.text.length
            } else {
                val kept = w.text.substring(remaining)
                val frac = remaining.toDouble() / w.text.length.coerceAtLeast(1)
                val shift = (w.durationMs * frac).toLong()
                out += w.copy(
                    startMs = w.startMs + shift,
                    durationMs = (w.durationMs - shift).coerceAtLeast(1L),
                    text = kept,
                )
                remaining = 0
            }
        }
        return out
    }

    /**
     * Detects 2+ singer/role prefixes (e.g. "周杰伦：", "梁静茹：", "男：", "女：", "合："),
     * assigns clean left/right duet alignment (`isDuet`), and strips the singer/role label
     * from both `line.text` and `line.words` so lyrics never clutter the screen with speaker names.
     */
    internal fun annotateDuetSpeakers(lines: List<LyricLine>): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val matches = lines.map { line ->
            anySpeakerPrefix.matchEntire(line.text)
        }
        val detectedTags = matches.mapNotNull { it?.groupValues?.get(2)?.trim()?.lowercase() }
        val distinctNonChorus = detectedTags.filterNot { it in chorusTag }.distinct()
        val hasExplicitTags = detectedTags.any { it in explicitDuetTag }
        val shouldStripAndAnnotate = distinctNonChorus.size >= 2 || (hasExplicitTags && detectedTags.size >= 2)
        if (!shouldStripAndAnnotate) return lines
        // Guard against any unrecognised intro credit lines (e.g. "RoleA：NameA", "RoleB：NameB" at 00:00..00:12)
        // hijacking a solo song and flipping the entire rest of the song to right-aligned duet!
        if (!hasExplicitTags && lines.size >= 8) {
            val matchedIndices = matches.mapIndexedNotNull { idx, m -> if (m != null) idx else null }
            val allInIntroCluster = matchedIndices.isNotEmpty() &&
                matchedIndices.last() <= 6 &&
                matchedIndices.all { lines[it].timeMs <= 12_000L }
            if (allInIntroCluster) return lines
        }

        val alreadyHasDuetFlags = lines.any { it.isDuet }
        var primarySpeaker: String? = null
        var secondarySpeaker: String? = null
        var currentSpeaker: String? = null

        return lines.mapIndexed { idx, line ->
            val m = matches[idx]
            val strippedLine = if (m != null) {
                val prefixLen = m.groupValues[1].length
                val tag = m.groupValues[2].trim().lowercase()
                val body = m.groupValues[3]
                when {
                    tag in chorusTag -> currentSpeaker = null
                    primarySpeaker == null -> {
                        primarySpeaker = tag
                        currentSpeaker = tag
                    }
                    tag == primarySpeaker -> currentSpeaker = tag
                    else -> {
                        if (secondarySpeaker == null) secondarySpeaker = tag
                        currentSpeaker = tag
                    }
                }
                val newWords = if (line.words.isNotEmpty() && line.words.joinToString("") { it.text } == line.text) {
                    trimLeadingCharsFromWords(line.words, prefixLen)
                } else {
                    line.words
                }
                line.copy(text = body, words = newWords)
            } else {
                line
            }
            if (alreadyHasDuetFlags) {
                strippedLine
            } else {
                val isSecond = secondarySpeaker != null && currentSpeaker != null && currentSpeaker != primarySpeaker
                if (isSecond) strippedLine.copy(isDuet = true) else strippedLine
            }
        }
    }

    fun parse(result: LyricsResult, preferWordSynced: Boolean = true, songTitle: String = "", songArtist: String = ""): List<LyricLine> {
        // Prioritize native AMLL TTML when present so duet, background vocal (x-bg),
        // exact endTimeMs, and romanization metadata are preserved losslessly.
        val ttmlLines = if (result.ttmlText.isNotBlank()) {
            TtmlParser.parseLines(result.ttmlText).let { parsed ->
                if (preferWordSynced) parsed else parsed.map { if (it.words.isEmpty()) it else it.copy(words = emptyList()) }
            }
        } else emptyList()

        val rawBase = if (ttmlLines.isNotEmpty()) {
            ttmlLines
        } else if (preferWordSynced) {
            parseWords(result.wordSyncedText)
                .ifEmpty { parse(result.wordSyncedText) }
                .ifEmpty { parse(result.text) }
        } else {
            parse(result.text)
                .map { if (it.words.isEmpty()) it else it.copy(words = emptyList()) }
                .ifEmpty {
                    parseWords(result.wordSyncedText).map { it.copy(words = emptyList()) }
                }
        }
        val base = annotateDuetSpeakers(stripLeadingMetadata(rawBase, songTitle = songTitle, songArtist = songArtist))
        if (base.isEmpty()) return emptyList()
        val translations = parseTranslations(result.translatedText)
        val romanizations = parseTranslations(result.romanizationText)

        fun isPureChineseLine(text: String): Boolean {
            var cjk = 0
            var latinRun = 0
            var maxLatinRun = 0
            for (ch in text) {
                when {
                    ch in '\u3040'..'\u30FF' || ch in '\uAC00'..'\uD7AF' -> return false // Japanese/Korean needs translation
                    ch in '\u4E00'..'\u9FFF' -> { cjk++; latinRun = 0 }
                    ch in 'A'..'Z' || ch in 'a'..'z' -> {
                        latinRun++
                        if (latinRun > maxLatinRun) maxLatinRun = latinRun
                    }
                    else -> latinRun = 0
                }
            }
            return cjk > 0 && maxLatinRun < 3
        }

        fun hasCjk(text: String): Boolean = text.any { it in '\u4E00'..'\u9FFF' }

        // Strict 1-to-1 closest-line matching (<= 850ms) so a translation line for an English line
        // is NEVER duplicated onto an adjacent Chinese line in bilingual songs (e.g. Walk On Water).
        val assignedTrans = HashMap<Int, String>()
        for (t in translations) {
            val cleanT = stripTrailingLinePunctuation(t.text.trim())
            if (cleanT.isBlank() || cleanT == "//") continue
            var bestIdx = -1
            var bestDiff = 851L
            for (i in base.indices) {
                val cand = base[i]
                if (cand.translation.isNotBlank() || assignedTrans.containsKey(i)) continue
                val diff = kotlin.math.abs(cand.timeMs - t.timeMs)
                if (isPureChineseLine(cand.text) && hasCjk(cleanT) && diff > 150L) continue
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && cleanT != base[bestIdx].text) {
                assignedTrans[bestIdx] = cleanT
            }
        }

        val assignedRoman = HashMap<Int, String>()
        for (r in romanizations) {
            val cleanR = stripTrailingLinePunctuation(r.text.trim())
            if (cleanR.isBlank() || cleanR == "//") continue
            var bestIdx = -1
            var bestDiff = 851L
            for (i in base.indices) {
                val cand = base[i]
                if (cand.romanization.isNotBlank() || assignedRoman.containsKey(i)) continue
                val diff = kotlin.math.abs(cand.timeMs - r.timeMs)
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && cleanR != base[bestIdx].text) {
                assignedRoman[bestIdx] = cleanR
            }
        }

        return base.mapIndexed { idx, line ->
            val rawExistingTrans = line.translation
            val translated = rawExistingTrans.ifBlank { assignedTrans[idx].orEmpty() }
            val roman = line.romanization.ifBlank { assignedRoman[idx].orEmpty() }
            line.copy(translation = translated, romanization = roman)
        }
    }

    internal fun parseTranslations(text: String): List<LyricLine> {
        if (text.isBlank()) return emptyList()
        val lrc = parse(text).filterNot { it.text.trim() == "//" }
        val yrc = parseWords(text).filterNot { it.text.trim() == "//" }
        return if (yrc.size > lrc.size) yrc else lrc
    }

    internal fun simplifyForDisplay(lines: List<LyricLine>): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val hasJapaneseOrKorean = lines.any { line ->
            line.text.any { ch ->
                ch in '\u3040'..'\u30FF' || ch in '\uAC00'..'\uD7AF'
            }
        }
        return lines.map { line ->
            val nextTranslation = if (line.translation.isNotBlank()) SongInfoMatch.simplify(line.translation) else ""
            if (hasJapaneseOrKorean) {
                line.copy(translation = nextTranslation)
            } else if (line.words.isNotEmpty() && line.words.joinToString("") { it.text } == line.text) {
                val nextWords = line.words.map { w -> w.copy(text = SongInfoMatch.simplify(w.text)) }
                val nextText = nextWords.joinToString("") { it.text }
                line.copy(text = nextText, translation = nextTranslation, words = nextWords)
            } else {
                line.copy(text = SongInfoMatch.simplify(line.text), translation = nextTranslation)
            }
        }
    }

    /**
     * Parses both NetEase YRC (absolute word timestamps `(startMs,durationMs,0)`)
     * and Kugou KRC (line-relative word offsets `<offsetMs,durationMs,0>`), as well as
     * bracket-header enhanced LRC.
     */
    private fun parseWords(text: String): List<LyricLine> {
        if (text.isBlank()) return emptyList()
        val shift = offset.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return text.lineSequence().mapNotNull { raw ->
            val match = timedLineHeader.find(raw.trim()) ?: return@mapNotNull null
            val lineStart = (match.groupValues[1].toLongOrNull() ?: return@mapNotNull null)
            val lineDur = (match.groupValues[2].toLongOrNull() ?: 0L).coerceAtLeast(0L)
            val content = match.groupValues[3]
            val yrcTokens = yrcWordToken.findAll(content).toList()
            val krcTokens = if (yrcTokens.isEmpty()) krcWordToken.findAll(content).toList() else emptyList()

            val words = when {
                yrcTokens.isNotEmpty() -> {
                    yrcTokens.mapIndexedNotNull { index, token ->
                        val start = token.groupValues[1].toLongOrNull() ?: return@mapIndexedNotNull null
                        val duration = (token.groupValues[2].toLongOrNull() ?: 0L).coerceAtLeast(1L)
                        val nextStart = yrcTokens.getOrNull(index + 1)?.range?.first ?: content.length
                        val value = content.substring(token.range.last + 1, nextStart)
                        if (value.isEmpty()) null else LyricWord((start + shift).coerceAtLeast(0L), duration, value)
                    }
                }
                krcTokens.isNotEmpty() -> {
                    krcTokens.mapIndexedNotNull { index, token ->
                        val relOffset = token.groupValues[1].toLongOrNull() ?: return@mapIndexedNotNull null
                        val duration = (token.groupValues[2].toLongOrNull() ?: 0L).coerceAtLeast(1L)
                        val nextStart = krcTokens.getOrNull(index + 1)?.range?.first ?: content.length
                        val value = content.substring(token.range.last + 1, nextStart)
                        if (value.isEmpty()) null else LyricWord((lineStart + relOffset + shift).coerceAtLeast(0L), duration, value)
                    }
                }
                else -> enhancedWords(content, shift)
            }

            val plain = if (words.isNotEmpty()) {
                words.joinToString("") { it.text }
            } else {
                plainText(content.replace(yrcWordToken, "").replace(krcWordToken, ""))
            }
            val effectiveLineStart = (lineStart + shift).coerceAtLeast(0L)
            val effectiveEnd = if (lineDur > 0L) {
                effectiveLineStart + lineDur
            } else {
                words.lastOrNull()?.let { it.startMs + it.durationMs } ?: 0L
            }
            plain.takeIf(String::isNotBlank)?.let {
                LyricLine(effectiveLineStart, it, words = words, endTimeMs = effectiveEnd)
            }
        }.sortedBy { it.timeMs }.toList()
    }
}
