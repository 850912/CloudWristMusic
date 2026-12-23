package com.cloudwrist.music.util

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

data class CrashLogEntry(
    val fileName: String,
    val timestampMs: Long,
    val preview: String,
    val fullText: String,
)

/**
 * Lightweight on-device crash & diagnostic logger so Phone and Watch crashes can be inspected
 * directly inside Settings without connecting ADB/logcat.
 */
object CrashLogManager {
    private const val DIR_NAME = "crash_logs"
    private const val MAX_LOG_FILES = 15
    private const val MAX_EVENTS = 60

    private val installed = AtomicBoolean(false)
    private val recentEvents = CopyOnWriteArrayList<String>()

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                writeCrashReport(app, thread.name, throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun recordEvent(tag: String, message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        recentEvents.add("[$ts][$tag] ${message.take(180)}")
        while (recentEvents.size > MAX_EVENTS) {
            runCatching { recentEvents.removeAt(0) }
        }
    }

    fun formatCrashText(
        threadName: String,
        throwable: Throwable,
        versionLabel: String = "unknown",
        deviceInfo: String = "${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})",
        breadcrumbs: List<String> = recentEvents.toList(),
    ): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val timeStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("=== CloudWristMusic Crash Report ===")
            appendLine("Time: $timeStr")
            appendLine("Version: $versionLabel")
            appendLine("Device: $deviceInfo")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message.orEmpty()}")
            if (breadcrumbs.isNotEmpty()) {
                appendLine("\n--- Recent Events (${breadcrumbs.size}) ---")
                breadcrumbs.takeLast(20).forEach { appendLine(it) }
            }
            appendLine("\n--- Stack Trace ---")
            append(sw.toString().take(16_384))
        }
    }

    private fun writeCrashReport(context: Context, threadName: String, throwable: Throwable) {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val versionLabel = runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName} (${pi.longVersionCode})"
        }.getOrDefault("unknown")
        val content = formatCrashText(threadName, throwable, versionLabel)
        val file = File(dir, "crash_${System.currentTimeMillis()}.log")
        file.writeText(content, Charsets.UTF_8)
        pruneOldLogs(dir)
    }

    internal fun pruneOldLogs(dir: File, maxKeep: Int = MAX_LOG_FILES) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        if (files.size > maxKeep) {
            files.drop(maxKeep).forEach { runCatching { it.delete() } }
        }
    }

    fun listReports(context: Context): List<CrashLogEntry> {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.isDirectory) return emptyList()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                val text = file.readText(Charsets.UTF_8)
                val excLine = text.lineSequence().firstOrNull { it.startsWith("Exception:") }
                    ?.removePrefix("Exception:")?.trim()
                    ?: text.lineSequence().firstOrNull()?.trim().orEmpty()
                CrashLogEntry(
                    fileName = file.name,
                    timestampMs = file.lastModified(),
                    preview = excLine.take(120),
                    fullText = text,
                )
            }.getOrNull()
        }
    }

    fun clearAll(context: Context) {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun exportDiagnosticBundle(context: Context): String {
        val reports = listReports(context)
        val events = recentEvents.toList()
        return buildString {
            appendLine("CloudWristMusic 诊断报告 · ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            if (events.isNotEmpty()) {
                appendLine("\n[最近运行轨迹]")
                events.takeLast(30).forEach { appendLine(it) }
            }
            if (reports.isEmpty()) {
                appendLine("\n[崩溃记录] 无崩溃记录")
            } else {
                appendLine("\n[最近崩溃记录 (${reports.size} 条)]")
                reports.take(3).forEach { r ->
                    appendLine(r.fullText)
                    appendLine()
                }
            }
        }
    }
}
