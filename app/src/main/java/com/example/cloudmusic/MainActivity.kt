package com.cloudwrist.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.cloudwrist.music.data.LocalMusicRepository
import com.cloudwrist.music.playback.PlayerConnection
import com.cloudwrist.music.remote.CloudSessionBridge
import com.cloudwrist.music.remote.RemotePosterRequest
import com.cloudwrist.music.ui.CloudMusicApp
import org.json.JSONObject
import com.cloudwrist.music.util.CrashLogManager
import com.cloudwrist.music.util.XiaomiWatchCompat

class MainActivity : ComponentActivity() {
    private lateinit var playerConnection: PlayerConnection
    private val pendingRouteState = mutableStateOf<String?>(null)
    private val pendingRemotePosterState = mutableStateOf<RemotePosterRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashLogManager.install(this)
        val isXiaomiWatch = XiaomiWatchCompat.isXiaomiWatch(this)
        if (!isXiaomiWatch) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            )
        }
        super.onCreate(savedInstanceState)
        pendingRouteState.value = intent?.getStringExtra(EXTRA_OPEN_ROUTE)?.takeIf { it.isNotBlank() }
        handleRemotePosterIntent(intent)
        playerConnection = PlayerConnection(this)
        handleExternalAudioIntent(intent)
        if (isXiaomiWatch) {
            runCatching { CloudSessionBridge.refresh(this) }
        } else {
            CloudSessionBridge.refresh(this)
        }

        setContent {
            var granted by remember { mutableStateOf(hasAudioPermission()) }
            androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = hasAudioPermission()
            }
            val launcher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) {
                granted = hasAudioPermission()
            }

            LaunchedEffect(Unit) {
                val missing = requiredPermissions().filterNot(::hasPermission)
                if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray())
            }

            CloudMusicApp(
                repository = remember { LocalMusicRepository(this) },
                playerConnection = playerConnection,
                permissionGranted = granted,
                requestPermission = {
                    val missing = requiredPermissions().filterNot(::hasPermission).ifEmpty { listOf(audioPermission()) }
                    launcher.launch(missing.toTypedArray())
                },
                externalRoute = pendingRouteState.value,
                onExternalRouteConsumed = { pendingRouteState.value = null },
                externalRemotePoster = pendingRemotePosterState.value,
                onExternalRemotePosterConsumed = { pendingRemotePosterState.value = null },
            )
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_ROUTE)?.takeIf { it.isNotBlank() }?.let {
            pendingRouteState.value = it
        }
        handleRemotePosterIntent(intent)
        handleExternalAudioIntent(intent)
    }

    private fun handleRemotePosterIntent(intent: android.content.Intent?) {
        if (intent == null) return
        val rawJson = intent.getStringExtra(EXTRA_REMOTE_POSTER_JSON)
        val parsed = if (!rawJson.isNullOrBlank()) {
            runCatching { RemotePosterRequest.fromJson(JSONObject(rawJson)) }.getOrNull()
        } else if (intent.action == android.content.Intent.ACTION_VIEW) {
            RemotePosterRequest.fromDeepLinkUri(intent.data)
        } else {
            null
        }
        if (parsed != null) {
            pendingRemotePosterState.value = parsed
        }
    }

    private fun handleExternalAudioIntent(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (uri.scheme.equals("cloudwrist", ignoreCase = true)) return
        val displayName = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
            ?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: "外部音频"
        playerConnection.playExternalUri(uri, displayName)
    }

    companion object {
        const val EXTRA_OPEN_ROUTE = "open_route"
        const val EXTRA_REMOTE_POSTER_JSON = "remote_poster_json"
    }

    override fun onDestroy() {
        playerConnection.release()
        super.onDestroy()
    }

    private fun audioPermission(): String = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    private fun requiredPermissions(): List<String> = buildList {
        add(audioPermission())
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun hasPermission(permission: String): Boolean = ContextCompat.checkSelfPermission(
        this,
        permission,
    ) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission(): Boolean = hasPermission(audioPermission())
}
