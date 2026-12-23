package com.cloudwrist.music.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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

/**
 * Lightweight Phone Floating Desktop Lyrics Overlay (SYSTEM_ALERT_WINDOW).
 * Supports drag-to-reposition, touch-passthrough lock, dual-line (main + translation/romaji),
 * and zero-recomposition View-level text updates.
 */
internal object DesktopLyricsOverlay {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var mainLineView: TextView? = null
    private var subLineView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    fun hasOverlayPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun setEnabled(context: Context, enable: Boolean): Boolean {
        if (enable && !hasOverlayPermission(context)) {
            _enabled.value = false
            return false
        }
        _enabled.value = enable
        val app = context.applicationContext
        mainHandler.post {
            if (enable) attachIfNeeded(app) else detach()
        }
        return true
    }

    fun setLocked(locked: Boolean) {
        _locked.value = locked
        mainHandler.post {
            val lp = layoutParams ?: return@post
            val wm = windowManager ?: return@post
            val v = rootView ?: return@post
            lp.flags = if (locked) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    fun updateLine(mainText: String, subText: String) {
        if (!_enabled.value) return
        mainHandler.post {
            val mainTv = mainLineView ?: return@post
            val subTv = subLineView ?: return@post
            val cleanMain = mainText.trim()
            val cleanSub = subText.trim()
            mainTv.text = cleanMain.ifBlank { "♪ 云腕音乐" }
            if (cleanSub.isNotBlank()) {
                subTv.text = cleanSub
                subTv.visibility = View.VISIBLE
            } else {
                subTv.visibility = View.GONE
            }
        }
    }

    private fun attachIfNeeded(context: Context) {
        if (rootView != null) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = context.resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padH = (16 * dp).toInt()
            val padV = (8 * dp).toInt()
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20 * dp
                setColor(AndroidColor.argb(176, 16, 18, 26))
                setStroke((1 * dp).toInt().coerceAtLeast(1), AndroidColor.argb(56, 255, 255, 255))
            }
        }
        val mainTv = TextView(context).apply {
            setTextColor(AndroidColor.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 2
            text = "♪ 云腕音乐 · 桌面歌词"
        }
        val subTv = TextView(context).apply {
            setTextColor(AndroidColor.argb(210, 210, 220, 238))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            maxLines = 1
            visibility = View.GONE
        }
        container.addView(mainTv)
        container.addView(subTv)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            if (_locked.value) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            },
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (72 * dp).toInt()
        }

        var initialY = 0
        var initialTouchY = 0f
        container.setOnTouchListener { _, event ->
            if (_locked.value) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = lp.y
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.y = (initialY + (event.rawY - initialTouchY).toInt()).coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(container, lp) }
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
            windowManager = wm
            rootView = container
            mainLineView = mainTv
            subLineView = subTv
            layoutParams = lp
        } else {
            _enabled.value = false
        }
    }

    fun detach() {
        val wm = windowManager
        val v = rootView
        if (wm != null && v != null) {
            runCatching { wm.removeViewImmediate(v) }
        }
        windowManager = null
        rootView = null
        mainLineView = null
        subLineView = null
        layoutParams = null
    }
}
