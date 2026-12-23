package com.cloudwrist.music.playback

/**
 * Curated 10-band Harman-target AutoEQ headphone calibration curves matching
 * [MasterAudioDspProcessor.BAND_FREQS_HZ] (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz).
 * Supports both manual selection and automatic Bluetooth headphone detection.
 */
data class AutoEqProfile(
    val id: String,
    val name: String,
    val brand: String,
    val keywords: List<String>,
    val gains10Db: List<Float>,
    val note: String,
)

internal object AutoEqDatabase {
    val profiles: List<AutoEqProfile> = listOf(
        AutoEqProfile(
            id = "samsung_buds3_pro",
            name = "Samsung Galaxy Buds3 Pro",
            brand = "Samsung",
            keywords = listOf("buds3 pro", "buds 3 pro", "sm-r630"),
            gains10Db = listOf(0.8f, 0.4f, -0.8f, -1.2f, 0.4f, 0.8f, 0.4f, -0.8f, -2.2f, 1.0f),
            note = "保留极低频下潜弹性，净除 250Hz 闷浊并收敛 8kHz 齿音",
        ),
        AutoEqProfile(
            id = "samsung_buds3",
            name = "Samsung Galaxy Buds3",
            brand = "Samsung",
            keywords = listOf("buds3", "buds 3", "sm-r530"),
            gains10Db = listOf(3.4f, 2.4f, 0.8f, -1.0f, 0.0f, 0.8f, 1.0f, -0.4f, -1.4f, 1.2f),
            note = "补偿半入耳极低频下潜并提升人声中频饱满度",
        ),
        AutoEqProfile(
            id = "samsung_buds2_pro",
            name = "Samsung Galaxy Buds2 Pro",
            brand = "Samsung",
            keywords = listOf("buds2 pro", "buds 2 pro", "sm-r510"),
            gains10Db = listOf(0.6f, 0.2f, -0.6f, -0.8f, 0.4f, 0.6f, 0.2f, -1.2f, -2.2f, 0.8f),
            note = "抚平 8kHz 尖刺并保持饱满 Harman 低频弹性",
        ),
        AutoEqProfile(
            id = "samsung_buds2_fe",
            name = "Samsung Galaxy Buds2 / FE",
            brand = "Samsung",
            keywords = listOf("buds2", "buds 2", "buds fe", "sm-r177", "sm-r400"),
            gains10Db = listOf(1.0f, 0.4f, -0.8f, -0.6f, 0.6f, 0.8f, -0.4f, 0.6f, -1.0f, 1.2f),
            note = "净化中低频淤积并增强低频弹性与高频空气感",
        ),
        AutoEqProfile(
            id = "apple_airpods_pro_2",
            name = "Apple AirPods Pro 2",
            brand = "Apple",
            keywords = listOf("airpods pro"),
            gains10Db = listOf(1.6f, 1.0f, -0.4f, -0.8f, 0.5f, 1.2f, 0.8f, 0.6f, -0.6f, 1.5f),
            note = "增强极低频氛围下潜，补足人声密度与极高频空气感",
        ),
        AutoEqProfile(
            id = "apple_airpods_4",
            name = "Apple AirPods 4 / 3",
            brand = "Apple",
            keywords = listOf("airpods 4", "airpods 3", "airpods"),
            gains10Db = listOf(3.8f, 2.6f, 0.8f, -0.8f, -0.2f, 0.8f, 1.2f, 0.6f, -0.6f, 1.4f),
            note = "半入耳低频醇厚补强 + 清澈贴耳人声校准",
        ),
        AutoEqProfile(
            id = "sony_wf_1000xm5",
            name = "Sony WF-1000XM5",
            brand = "Sony",
            keywords = listOf("wf-1000xm5", "wf1000xm5"),
            gains10Db = listOf(0.4f, -0.4f, -1.6f, -1.4f, 0.4f, 1.2f, 2.0f, 1.8f, 0.8f, 1.8f),
            note = "保留深沉极低频，消除 125-250Hz 闷糊并拉开高频通透度",
        ),
        AutoEqProfile(
            id = "sony_wh_1000xm5",
            name = "Sony WH-1000XM5 / XM4",
            brand = "Sony",
            keywords = listOf("wh-1000xm5", "wh-1000xm4", "wh1000xm"),
            gains10Db = listOf(0.0f, -1.0f, -2.4f, -1.6f, 0.6f, 1.4f, 2.0f, 1.6f, 0.8f, 1.8f),
            note = "消除头戴降噪中低频闷糊感，还原醇厚且通透的三频平衡",
        ),
        AutoEqProfile(
            id = "huawei_freebuds_pro3",
            name = "Huawei FreeBuds Pro 3 / 2",
            brand = "Huawei",
            keywords = listOf("freebuds pro", "freebuds"),
            gains10Db = listOf(0.8f, 0.2f, -1.0f, -0.8f, 0.6f, 1.0f, 0.8f, -0.4f, -1.0f, 1.2f),
            note = "凝聚双单元低频下潜并提升人声与器乐结像清晰度",
        ),
        AutoEqProfile(
            id = "oppo_enco_x3",
            name = "OPPO Enco X3 / OnePlus Buds Pro 3",
            brand = "OPPO",
            keywords = listOf("enco x", "oneplus buds", "oppo enco"),
            gains10Db = listOf(0.6f, 0.0f, -1.2f, -0.8f, 0.6f, 1.0f, 0.6f, -0.6f, -1.2f, 1.2f),
            note = "丹拿调音精修，收紧 125Hz 肥厚感并保留醇厚下潜与细节",
        ),
        AutoEqProfile(
            id = "sennheiser_ie200",
            name = "Sennheiser IE 200 / IE 600",
            brand = "Sennheiser",
            keywords = listOf("ie 200", "ie 600", "momentum"),
            gains10Db = listOf(1.8f, 1.2f, 0.0f, -0.6f, 0.4f, 1.2f, 0.8f, -0.8f, -1.8f, 0.8f),
            note = "补足极低频氛围厚度并柔化 8kHz 齿音峰",
        ),
        AutoEqProfile(
            id = "sennheiser_hd600",
            name = "Sennheiser HD 600 / HD 650",
            brand = "Sennheiser",
            keywords = listOf("hd 600", "hd 650", "hd600", "hd650"),
            gains10Db = listOf(4.2f, 2.8f, 0.8f, -0.8f, -0.4f, 0.4f, -0.4f, -0.2f, 0.6f, 1.4f),
            note = "补偿开放式动圈 31-62Hz 极低频滚降，人声愈发醇厚自然",
        ),
        AutoEqProfile(
            id = "moondrop_blessing3",
            name = "水月雨 Blessing 3 / Aria 2",
            brand = "Moondrop",
            keywords = listOf("moondrop", "blessing", "aria", "kato"),
            gains10Db = listOf(2.2f, 1.8f, 0.8f, 0.2f, 0.2f, -0.2f, -0.8f, -0.6f, 0.2f, 1.0f),
            note = "增强低频下潜与温润厚度，柔化女声上盘亮度",
        ),
    )

    fun findById(id: String?): AutoEqProfile? =
        if (id.isNullOrBlank()) null else profiles.firstOrNull { it.id == id }

    fun matchByDeviceName(deviceName: String?): AutoEqProfile? {
        val normalized = deviceName?.trim()?.lowercase().orEmpty()
        if (normalized.isBlank()) return null
        // Specific multi-word models first (profiles are already ordered most-specific first)
        return profiles.firstOrNull { profile ->
            profile.keywords.any { kw -> kw in normalized }
        }
    }
}
