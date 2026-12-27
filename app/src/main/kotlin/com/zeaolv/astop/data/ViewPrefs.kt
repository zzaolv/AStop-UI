package com.zeaolv.astop.data

import android.content.Context
import android.content.SharedPreferences
import com.zeaolv.astop.ui.apps.AppScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 跨页面共享、需要记住的视图选择（不涉及隐私，存设备加密区，解锁前也能读）：
 * - 运行范围：概览「正在运行」卡与运行页筛选共用，默认第三方；
 * - 使用统计是否排除桌面，默认排除。
 *
 * [prefs] 为 null 时只存在内存里（测试、预览）。
 */
class ViewPrefs(private val prefs: SharedPreferences? = null) {
    private val scope =
        MutableStateFlow(
            prefs?.getString(KEY_RUNNING_SCOPE, null)?.let { name ->
                AppScope.entries.firstOrNull { it.name == name }
            } ?: AppScope.THIRD_PARTY
        )
    val runningScope: StateFlow<AppScope> = scope.asStateFlow()

    private val excludeLauncher =
        MutableStateFlow(prefs?.getBoolean(KEY_USAGE_EXCLUDE_LAUNCHER, true) ?: true)
    val usageExcludeLauncher: StateFlow<Boolean> = excludeLauncher.asStateFlow()

    fun setRunningScope(value: AppScope) {
        if (scope.value == value) return
        scope.value = value
        prefs?.edit()?.putString(KEY_RUNNING_SCOPE, value.name)?.apply()
    }

    fun setUsageExcludeLauncher(value: Boolean) {
        if (excludeLauncher.value == value) return
        excludeLauncher.value = value
        prefs?.edit()?.putBoolean(KEY_USAGE_EXCLUDE_LAUNCHER, value)?.apply()
    }

    companion object {
        private const val FILE = "view_prefs"
        private const val KEY_RUNNING_SCOPE = "running_scope"
        private const val KEY_USAGE_EXCLUDE_LAUNCHER = "usage_exclude_launcher"

        fun create(context: Context): ViewPrefs =
            ViewPrefs(
                context
                    .createDeviceProtectedStorageContext()
                    .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            )
    }
}
