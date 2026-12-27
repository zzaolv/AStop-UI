package com.zeaolv.astop.ui.nav

import android.net.Uri
import com.zeaolv.astop.sdk.AppKey

/** 路由表。引导页不是路由：由 `onboardingDone` 在根层切换。 */
object Routes {
    const val MAIN = "main"
    const val EXT_HOME = "ext/{id}"
    const val CORE_APPS = "core/apps"
    const val CORE_RUNNING = "core/running"
    const val CORE_EVENTS = "core/events"
    const val CORE_USAGE = "core/usage"
    const val APP_RUNTIME = "app/{userId}/{pkg}/runtime"
    const val APP_EVENTS = "app/{userId}/{pkg}/events"
    const val APP_USAGE = "app/{userId}/{pkg}/usage?range={range}"
    const val ACCOUNT_CENTER = "account-center"
    const val EXT_CENTER = "extensions/center"
    const val DIAG_DETAIL = "diagnostics/{section}"
    const val LICENSE = "license"
    const val ACCOUNT = "account"
    const val BACKUP = "backup"
    const val FREEZE = "settings/freeze"
    const val OOM_RULES = "settings/oom-rules"
    const val APPEARANCE = "settings/appearance"
    const val LANGUAGE = "settings/language"
    const val UPDATES = "settings/updates"
    const val USAGE = "settings/usage"
    const val DIAGNOSTICS = "settings/diagnostics"
    const val LOGS = "settings/logs"
    const val LOG_SUBJECT = "settings/logs/subject?pkg={pkg}&user={user}&cat={cat}"
    const val ABOUT = "settings/about"
    const val LICENSES = "settings/licenses"

    fun appRuntime(key: AppKey) = "app/${key.userId}/${Uri.encode(key.packageName)}/runtime"

    /** 单个应用的冻结 / 解冻等事件记录。 */
    fun appEvents(key: AppKey) = "app/${key.userId}/${Uri.encode(key.packageName)}/events"

    /** 单个应用的使用时长；[range] 为使用页当前的范围名（`UsageRange.name`），null 用默认范围。 */
    fun appUsage(key: AppKey, range: String? = null): String {
        val base = "app/${key.userId}/${Uri.encode(key.packageName)}/usage"
        return if (range == null) base else "$base?range=${Uri.encode(range)}"
    }

    /** 日志二级页：[packageName] 非空看该应用（[userId] 为分身用户），否则看系统类别 [category]。 */
    fun logSubject(packageName: String?, userId: Int, category: String?): String =
        if (packageName != null) "settings/logs/subject?pkg=${Uri.encode(packageName)}&user=$userId"
        else "settings/logs/subject?cat=${Uri.encode(category.orEmpty())}"

    fun diagDetail(section: String) = "diagnostics/${Uri.encode(section)}"

    fun extHome(id: String) = "ext/${Uri.encode(id)}"
}

enum class MainTab {
    OVERVIEW,
    CORE,
    EXTENSIONS,
    SETTINGS,
}
