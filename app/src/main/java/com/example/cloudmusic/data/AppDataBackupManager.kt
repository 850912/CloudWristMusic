package com.cloudwrist.music.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
    val contentUri: String? = null,
    val isPublicStorage: Boolean = false,
) {
    fun formattedTime(): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(createdAtMs))

    fun locationBadge(): String =
        if (isPublicStorage) "公共目录 · 卸载保留" else "应用内快照"
}

/**
 * Cross-device backup & restore manager designed for both Android Phones and Wear OS watches
 * (which lack a system Files app):
 * - Writes snapshots to public `Documents/CloudWristMusic/` via MediaStore (API 29+, zero runtime
 *   permissions required) so backups SURVIVE app uninstall/reinstall.
 * - Mirrors a copy into app-private `files/backups/` (covered by Android Auto Backup) for instant
 *   access on devices with strict scoped-storage isolation.
 */
internal object AppDataBackupManager {
    private const val BACKUP_DIR = "backups"
    private const val PUBLIC_SUBDIR = "CloudWristMusic"
    private const val MAX_SNAPSHOTS = 6

    private fun privateBackupDir(context: Context): File =
        File(context.applicationContext.filesDir, BACKUP_DIR).apply { mkdirs() }

    private fun legacyPublicBackupDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), PUBLIC_SUBDIR)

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
        val app = context.applicationContext
        val ts = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(ts))
        val fileName = "cloudwrist_backup_$stamp.json"
        val json = exportBackupJson(app, statsRepo, favoritesRepo)
        val bytes = json.toByteArray(Charsets.UTF_8)

        // 1. Save to public Documents/CloudWristMusic/ so backups survive app uninstall!
        var publicUriStr: String? = null
        var publicPath = "${Environment.DIRECTORY_DOCUMENTS}/$PUBLIC_SUBDIR/$fileName"
        var savedPublic = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOCUMENTS}/$PUBLIC_SUBDIR",
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = app.contentResolver.insert(collection, values)
                if (uri != null) {
                    app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    app.contentResolver.update(uri, done, null, null)
                    publicUriStr = uri.toString()
                    savedPublic = true
                }
            }
        } else {
            runCatching {
                val pubDir = legacyPublicBackupDir().apply { mkdirs() }
                val pubFile = File(pubDir, fileName)
                pubFile.writeBytes(bytes)
                publicPath = pubFile.absolutePath
                savedPublic = true
            }
        }

        // 2. Also save a private copy (covered by Android Auto Backup) for guaranteed local access
        val privDir = privateBackupDir(app)
        val privTarget = File(privDir, fileName)
        runCatching { privTarget.writeBytes(bytes) }
        privDir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_SNAPSHOTS)
            ?.forEach { runCatching { it.delete() } }

        LocalBackupSnapshot(
            fileName = fileName,
            filePath = if (savedPublic) publicPath else privTarget.absolutePath,
            createdAtMs = ts,
            sizeBytes = bytes.size.toLong(),
            contentUri = publicUriStr,
            isPublicStorage = savedPublic,
        )
    }.getOrNull()

    fun listLocalSnapshots(context: Context): List<LocalBackupSnapshot> {
        val app = context.applicationContext
        val byName = LinkedHashMap<String, LocalBackupSnapshot>()

        // 1. Scan public Documents/CloudWristMusic/ via MediaStore (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                )
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("cloudwrist_backup_%.json", "%$PUBLIC_SUBDIR%")
                app.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    args,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val modIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        val modMs = cursor.getLong(modIdx) * 1_000L
                        val size = cursor.getLong(sizeIdx)
                        val uri = ContentUris.withAppendedId(collection, id)
                        byName[name] = LocalBackupSnapshot(
                            fileName = name,
                            filePath = "${Environment.DIRECTORY_DOCUMENTS}/$PUBLIC_SUBDIR/$name",
                            createdAtMs = modMs,
                            sizeBytes = size,
                            contentUri = uri.toString(),
                            isPublicStorage = true,
                        )
                    }
                }
            }
        }

        // 2. Also try direct filesystem scan of public Documents/CloudWristMusic/ (works when readable)
        runCatching {
            val pubDir = legacyPublicBackupDir()
            if (pubDir.isDirectory) {
                pubDir.listFiles().orEmpty()
                    .filter { it.isFile && it.name.endsWith(".json") && it.canRead() }
                    .forEach { f ->
                        if (f.name !in byName) {
                            byName[f.name] = LocalBackupSnapshot(
                                fileName = f.name,
                                filePath = f.absolutePath,
                                createdAtMs = f.lastModified(),
                                sizeBytes = f.length(),
                                contentUri = null,
                                isPublicStorage = true,
                            )
                        }
                    }
            }
        }

        // 3. Merge app-private snapshots (auto-backed up by system)
        runCatching {
            privateBackupDir(app).listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(".json") }
                .forEach { f ->
                    if (f.name !in byName) {
                        byName[f.name] = LocalBackupSnapshot(
                            fileName = f.name,
                            filePath = f.absolutePath,
                            createdAtMs = f.lastModified(),
                            sizeBytes = f.length(),
                            contentUri = null,
                            isPublicStorage = false,
                        )
                    }
                }
        }

        return byName.values.sortedByDescending { it.createdAtMs }
    }

    fun restoreLocalSnapshot(
        context: Context,
        snapshot: LocalBackupSnapshot,
        statsRepo: ListeningStatsRepository,
        favoritesRepo: UnifiedFavoritesRepository,
    ): Pair<Boolean, String> {
        val raw = snapshot.contentUri?.let { uriStr ->
            runCatching {
                context.applicationContext.contentResolver
                    .openInputStream(Uri.parse(uriStr))
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
            }.getOrNull()
        } ?: runCatching {
            val file = File(snapshot.filePath)
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        }.getOrNull()
            ?: return false to "无法读取快照文件（可能已被清理）"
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
