package com.cloudwrist.music.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LocalBackupSnapshot(
    val fileName: String,
    val filePath: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
) {
    fun formattedTime(): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(createdAtMs))
}

/**
 * Cross-device backup & restore manager that works natively on Wear OS (which removes the system
 * Documents/Files app) by storing snapshots inside the app's private `files/backups/` folder,
 * while also generating portable JSON for Android Phone SAF export/import.
 */
internal object AppDataBackupManager {
    private const val BACKUP_DIR = "backups"
    private const val MAX_SNAPSHOTS = 6

    private fun backupDir(context: Context): File =
        File(context.applicationContext.filesDir, BACKUP_DIR).apply { mkdirs() }

    fun exportBackupJson(
        context: Context,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository,
    ): String {
        val uiPrefs = context.applicationContext.getSharedPreferences("watch_cloud_music", Context.MODE_PRIVATE)
        val audioPrefs = context.applicationContext.getSharedPreferences("cloudwrist_audio_effects", Context.MODE_PRIVATE)
        val uiObj = JSONObject()
        uiPrefs.all.forEach { (k, v) -> if (v != null) uiObj.put(k, v) }
        val audioObj = JSONObject()
        audioPrefs.all.forEach { (k, v) -> if (v != null) audioObj.put(k, v) }

        return JSONObject()
            .put("format", "CloudWristBackup_v1")
            .put("exportedAt", System.currentTimeMillis())
            .put("stats", JSONArray(statsRepo.exportJson()))
            .put("favorites", favoritesRepo.exportJson())
            .put("uiPrefs", uiObj)
            .put("audioPrefs", audioObj)
            .toString()
    }

    fun importBackupJson(
        context: Context,
        rawJson: String,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository,
    ): Pair<Boolean, String> {
        val obj = runCatching { JSONObject(rawJson.trim()) }.getOrNull()
            ?: return false to "备份文件格式无效"
        if (obj.optString("format") != "CloudWristBackup_v1" && !obj.has("stats") && !obj.has("favorites")) {
            return false to "未识别的云腕音乐备份格式"
        }
        val addedStats = obj.optJSONArray("stats")?.toString()?.let { statsRepo.mergeFromJson(it) } ?: 0
        val addedFavs = obj.optString("favorites").takeIf { it.isNotBlank() }?.let { favoritesRepo.importFromText(it) } ?: 0

        obj.optJSONObject("uiPrefs")?.let { uiObj ->
            val ed = context.applicationContext.getSharedPreferences("watch_cloud_music", Context.MODE_PRIVATE).edit()
            applyJsonToPrefs(uiObj, ed)
            ed.apply()
        }
        obj.optJSONObject("audioPrefs")?.let { audioObj ->
            val ed = context.applicationContext.getSharedPreferences("cloudwrist_audio_effects", Context.MODE_PRIVATE).edit()
            applyJsonToPrefs(audioObj, ed)
            ed.apply()
        }
        return true to "恢复完成：合并 $addedStats 条记录、$addedFavs 首收藏及界面设置"
    }

    fun saveLocalSnapshot(
        context: Context,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository,
    ): LocalBackupSnapshot? = runCatching {
        val dir = backupDir(context)
        val ts = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(ts))
        val target = File(dir, "cloudwrist_backup_$stamp.json")
        val json = exportBackupJson(context, statsRepo, favoritesRepo)
        target.writeText(json, Charsets.UTF_8)
        // Prune old snapshots beyond MAX_SNAPSHOTS
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_SNAPSHOTS)
            ?.forEach { runCatching { it.delete() } }
        LocalBackupSnapshot(target.name, target.absolutePath, target.lastModified(), target.length())
    }.getOrNull()

    fun listLocalSnapshots(context: Context): List<LocalBackupSnapshot> = runCatching {
        backupDir(context).listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".json") }
            .sortedByDescending { it.lastModified() }
            .map { LocalBackupSnapshot(it.name, it.absolutePath, it.lastModified(), it.length()) }
    }.getOrDefault(emptyList())

    fun restoreLocalSnapshot(
        context: Context,
        snapshot: LocalBackupSnapshot,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository,
    ): Pair<Boolean, String> {
        val file = File(snapshot.filePath)
        if (!file.isFile) return false to "快照文件不存在"
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            ?: return false to "无法读取快照文件"
        return importBackupJson(context, raw, statsRepo, favoritesRepo)
    }

    private fun applyJsonToPrefs(obj: JSONObject, editor: android.content.SharedPreferences.Editor) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (val v = obj.opt(k)) {
                is Boolean -> editor.putBoolean(k, v)
                is Int -> editor.putInt(k, v)
                is Long -> editor.putLong(k, v)
                is Double -> editor.putFloat(k, v.toFloat())
                is String -> editor.putString(k, v)
            }
        }
    }
}
