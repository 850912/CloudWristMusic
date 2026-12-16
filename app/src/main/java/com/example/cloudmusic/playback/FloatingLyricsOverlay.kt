package com.cloudwrist.music.playback

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Phone-only floating mini desktop lyrics overlay powered by WindowManager (TYPE_APPLICATION_OVERLAY).
 * Supports drag-to-reposition, one-tap lock (click-through via FLAG_NOT_TOUCHABLE), and bilingual display.
 */
internal object FloatingLyricsOverlay {
    private const val PREFS_NAME = "floating_lyrics_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LOCKED = "locked"
    private const val KEY_Y_PX = "y_px"

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var appContext: Context? = null
    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var mainTextView: TextView? = null
    private var subTextView: TextView? = null
    private var controlsRow: LinearLayout? = null

    @Volatile
    private var lastMainText: String = "云腕音乐 · 桌面歌词"

    @Volatile
    private var lastSubText: String = ""

    fun canDrawOverlays(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context.applicationContext) }.getOrDefault(false)

    fun openPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedEnabled = prefs.getBoolean(KEY_ENABLED, false) && canDrawOverlays(app)
        val savedLocked = prefs.getBoolean(KEY_LOCKED, false)
        _enabled.value = savedEnabled
        _locked.value = savedLocked
        if (savedEnabled) {
            showInternal(app)
        }
    }

    /**
     * Enables or disables the floating lyrics overlay.
     * Returns false when enabling requires overlay permission (and opens system permission screen).
     */
    fun setEnabled(context: Context, enable: Boolean): Boolean {
        val app = context.applicationContext
        appContext = app
        if (enable && !canDrawOverlays(app)) {
            openPermissionSettings(app)
            return false
        }
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enable)
            .apply()
        _enabled.value = enable
        if (enable) {
            showInternal(app)
        } else {
            hideInternal()
        }
        return true
    }

    fun setLocked(context: Context, lock: Boolean) {
        val app = context.applicationContext
        appContext = app
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCKED, lock)
            .apply()
        _locked.value = lock
        mainHandler.post { applyLockStateOnMain(lock) }
    }

    fun updateLyric(mainLine: String, subLine: String = "", trackTitle: String = "") {
        val resolvedMain = mainLine.trim().ifBlank { trackTitle.trim().ifBlank { "云腕音乐" } }
        val resolvedSub = subLine.trim()
        if (resolvedMain == lastMainText && resolvedSub == lastSubText) return
        lastMainText = resolvedMain
        lastSubText = resolvedSub
        if (!_enabled.value) return
        mainHandler.post {
            mainTextView?.text = resolvedMain
            subTextView?.apply {
                text = resolvedSub
                visibility = if (resolvedSub.isNotBlank()) View.VISIBLE else View.GONE
            }
        }
    }

    fun hide() {
        hideInternal()
    }

    private fun showInternal(context: Context) {
        mainHandler.post {
            if (rootView != null) {
                applyLockStateOnMain(_locked.value)
                return@post
            }
            if (!canDrawOverlays(context)) return@post
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            windowManager = wm
            val density = context.resources.displayMetrics.density
            fun dp(v: Int): Int = (v * density).roundToInt()

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedY = prefs.getInt(KEY_Y_PX, dp(72))

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(8), dp(10), dp(8))
                background = buildPillBackground(density, _locked.value)
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val mainTv = TextView(context).apply {
                text = lastMainText
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setShadowLayer(4f, 0f, 1.5f, Color.argb(180, 0, 0, 0))
            }

            val subTv = TextView(context).apply {
                text = lastSubText
                setTextColor(Color.argb(205, 235, 240, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                visibility = if (lastSubText.isNotBlank()) View.VISIBLE else View.GONE
                setShadowLayer(3f, 0f, 1f, Color.argb(160, 0, 0, 0))
            }

            textCol.addView(mainTv)
            textCol.addView(subTv)
            container.addView(textCol)

            val actions = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, 0, 0)
                visibility = if (_locked.value) View.GONE else View.VISIBLE
            }

            val lockBtn = TextView(context).apply {
                text = "锁"
                setTextColor(Color.argb(230, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(4), dp(7), dp(4))
                background = GradientDrawable().apply {
                    setColor(Color.argb(46, 255, 255, 255))
                    cornerRadius = 999f
                }
                setOnClickListener {
                    setLocked(context, true)
                }
            }

            val closeBtn = TextView(context).apply {
                text = "×"
                setTextColor(Color.argb(230, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(2), dp(7), dp(2))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { leftMargin = dp(4) }
                background = GradientDrawable().apply {
                    setColor(Color.argb(46, 255, 255, 255))
                    cornerRadius = 999f
                }
                setOnClickListener {
                    setEnabled(context, false)
                }
            }

            actions.addView(lockBtn)
            actions.addView(closeBtn)
            container.addView(actions)

            val maxWidth = (context.resources.displayMetrics.widthPixels * 0.88f).roundToInt()
            val flags = buildWindowFlags(_locked.value)
            val lp = WindowManager.LayoutParams(
                maxWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = savedY
            }

            var downRawY = 0f
            var initialY = 0
            container.setOnTouchListener { _, event ->
                if (_locked.value) return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawY = event.rawY
                        initialY = lp.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = (event.rawY - downRawY).roundToInt()
                        val screenH = context.resources.displayMetrics.heightPixels
                        lp.y = (initialY + dy).coerceIn(dp(24), (screenH - dp(80)).coerceAtLeast(dp(64)))
                        runCatching { wm.updateViewLayout(container, lp) }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        prefs.edit().putInt(KEY_Y_PX, lp.y).apply()
                        true
                    }
                    else -> false
                }
            }

            val added = runCatching {
                wm.addView(container, lp)
                true
            }.getOrDefault(false)
            if (added) {
                rootView = container
                layoutParams = lp
                mainTextView = mainTv
                subTextView = subTv
                controlsRow = actions
            }
        }
    }

    private fun hideInternal() {
        mainHandler.post {
            val view = rootView ?: return@post
            runCatching { windowManager?.removeViewImmediate(view) }
            rootView = null
            layoutParams = null
            mainTextView = null
            subTextView = null
            controlsRow = null
        }
    }

    private fun applyLockStateOnMain(locked: Boolean) {
        val view = rootView ?: return
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        val density = view.resources.displayMetrics.density
        lp.flags = buildWindowFlags(locked)
        view.background = buildPillBackground(density, locked)
        controlsRow?.visibility = if (locked) View.GONE else View.VISIBLE
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun buildWindowFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun buildPillBackground(density: Float, locked: Boolean): GradientDrawable =
        GradientDrawable().apply {
            setColor(if (locked) Color.argb(148, 15, 18, 24) else Color.argb(212, 16, 19, 26))
            cornerRadius = 22f * density
            setStroke((1f * density).roundToInt().coerceAtLeast(1), Color.argb(if (locked) 34 else 64, 255, 255, 255))
        }
}
