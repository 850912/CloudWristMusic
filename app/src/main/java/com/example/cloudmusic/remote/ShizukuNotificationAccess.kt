package com.cloudwrist.music.remote

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

enum class ShizukuAccessState(val label: String) {
    IDLE("使用 Shizuku 授权"),
    UNAVAILABLE("Shizuku 未运行"),
    NEED_PERMISSION("请允许 Shizuku 权限"),
    GRANTING("正在授权"),
    GRANTED("联动权限已开启"),
    FAILED("授权失败，请重试"),
}

object ShizukuNotificationAccess {
    private const val REQUEST_CODE = 4317
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ShizukuAccessState.IDLE)
    val state: StateFlow<ShizukuAccessState> = _state
    private var applicationContext: Context? = null

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, result ->
        if (requestCode != REQUEST_CODE) return@OnRequestPermissionResultListener
        if (result == PackageManager.PERMISSION_GRANTED) grant() else _state.value = ShizukuAccessState.NEED_PERMISSION
    }

    init { Shizuku.addRequestPermissionResultListener(permissionListener) }

    fun request(context: Context) {
        applicationContext = context.applicationContext
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            _state.value = ShizukuAccessState.UNAVAILABLE
            return
        }
        when (runCatching { Shizuku.checkSelfPermission() }.getOrDefault(PackageManager.PERMISSION_DENIED)) {
            PackageManager.PERMISSION_GRANTED -> grant()
            else -> {
                _state.value = ShizukuAccessState.NEED_PERMISSION
                runCatching { Shizuku.requestPermission(REQUEST_CODE) }.onFailure { _state.value = ShizukuAccessState.FAILED }
            }
        }
    }

    private fun grant() {
        val context = applicationContext ?: return
        _state.value = ShizukuAccessState.GRANTING
        scope.launch {
            val component = ComponentName(context, CloudSessionListenerService::class.java).flattenToString()
            val granted = runCatching {
                // Shizuku 13 keeps this transition API private while steering new apps toward UserService.
                // A short, non-interactive framework command is still safer and lighter than a resident service.
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
                ).apply { isAccessible = true }
                val process = method.invoke(null, arrayOf("cmd", "notification", "allow_listener", component), null, null)
                val waitFor = process.javaClass.getMethod("waitFor")
                (waitFor.invoke(process) as Int) == 0
            }.getOrDefault(false)
            if (granted) {
                kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                    CloudSessionBridge.refresh(context)
                }
                _state.value = ShizukuAccessState.GRANTED
            } else _state.value = ShizukuAccessState.FAILED
        }
    }
}
