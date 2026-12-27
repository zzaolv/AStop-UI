package com.zeaolv.astop.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** PackageManager 看到的已安装应用：[userId] 为 Android 用户 id（分身 / 工作资料不是 0），[system] 为系统应用。 */
data class InstalledApp(val packageName: String, val userId: Int, val system: Boolean)

/** 应用名称与图标的来源（`PackageManager`）；图标在后台线程按显示尺寸解码并做内存缓存。 */
interface AppInfoSource {
    /** 已缓存的名称；无缓存返回 null（不触发 IO）。 */
    fun cachedLabel(packageName: String): String?

    /** 后台线程取名称；取不到回退为包名。 */
    suspend fun label(packageName: String): String

    /** 已缓存的图标；没有缓存返回 null。 */
    fun cachedIcon(packageName: String): ImageBitmap?

    /** 已缓存的图标（按请求尺寸分档优先匹配）；没有缓存返回 null。 */
    fun cachedIcon(packageName: String, sizePx: Int): ImageBitmap? = cachedIcon(packageName)

    /** 精确命中当前尺寸分档的已缓存图标；命中时调用方可跳过异步重解码。 */
    fun cachedIconExact(packageName: String, userId: Int?, sizePx: Int): ImageBitmap? = null

    /** 在后台线程按 [sizePx] 解码图标；取不到返回 null。 */
    suspend fun icon(packageName: String, sizePx: Int): ImageBitmap?

    /** 某个用户（分身 / 工作资料）下的已缓存图标；没有返回 null。 */
    fun cachedIcon(packageName: String, userId: Int, sizePx: Int): ImageBitmap? =
        cachedIcon(packageName)

    /** 某个用户下的图标：分身取系统给分身画好角标的图标。 */
    suspend fun icon(packageName: String, userId: Int, sizePx: Int): ImageBitmap? =
        icon(packageName, sizePx)

    /** 应用是否带 FCM 组件（决定"推送与通知唤醒"选项是否有意义）。 只能查询主用户；其他用户或查询失败时返回 true（保守地显示选项）。 */
    suspend fun hasFcm(packageName: String, userId: Int): Boolean = true

    /** 清单里声明的子进程名（完整名，不含主进程与隔离 / 沙箱进程）；查不到返回空。 */
    suspend fun declaredProcesses(packageName: String): List<String> = emptyList()

    /** 当前设备上全部已安装应用（含其他用户 / 工作资料中取得到的）；默认空，只查询一次并缓存。 */
    suspend fun installedApps(): List<InstalledApp> = emptyList()

    /** 是否系统应用；查不到返回 null（调用方按非系统处理）。 */
    suspend fun isSystem(packageName: String): Boolean? = null

    /** 能当桌面的应用（响应 HOME）；使用统计默认不计入。 */
    suspend fun launcherPackages(): Set<String> = emptySet()

    /** 应用自报的分类（`ApplicationInfo.category`），未声明或查不到返回 null。 */
    suspend fun category(packageName: String): Int? = null

    /** 分类的系统本地化名称；未知分类返回 null。 */
    fun categoryTitle(category: Int): String? = null

    /** 后台预热已安装应用清单与名称；默认不做事。 */
    fun prewarm() {}
}

/** 不查询任何信息：包名即名称、没有图标。预览与测试的默认值。 */
object NoAppInfo : AppInfoSource {
    override fun cachedLabel(packageName: String): String? = packageName

    override suspend fun label(packageName: String): String = packageName

    override fun cachedIcon(packageName: String): ImageBitmap? = null

    override suspend fun icon(packageName: String, sizePx: Int): ImageBitmap? = null

    override suspend fun installedApps(): List<InstalledApp> = emptyList()

    override suspend fun isSystem(packageName: String): Boolean? = null
}

class PackageAppInfo(context: Context, private val disk: AppListDiskStore? = null) : AppInfoSource {
    private val appContext: Context = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val installedLock = Mutex()
    @Volatile private var installed: List<InstalledApp>? = null
    private val systemFlags = ConcurrentHashMap<String, Boolean>()
    private val labels = ConcurrentHashMap<String, String>()
    private val fcm = ConcurrentHashMap<String, Boolean>()

    private val density = appContext.resources.displayMetrics.density
    private val densityDpi = appContext.resources.displayMetrics.densityDpi
    private val myUser = Process.myUid() / USER_RANGE

    // 图标缓存按字节数计量，上限为应用内存等级的 1/8（至少 4 MB）
    private val icons =
        object : LruCache<String, ImageBitmap>(iconCacheBytes(appContext)) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                value.width * value.height * 4
        }

    /** 同一图标同时只解码一次：后到的请求等先到的结果。 */
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(3))

    override fun prewarm() {
        loadScope.launch { installedApps() }
    }

    override fun cachedLabel(packageName: String): String? = labels[packageName]

    override suspend fun label(packageName: String): String =
        labels[packageName]
            ?: withContext(Dispatchers.IO) {
                val text =
                    try {
                        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
                    } catch (_: Exception) {
                        packageName
                    }
                labels[packageName] = text
                text
            }

    override suspend fun hasFcm(packageName: String, userId: Int): Boolean {
        if (userId != 0) return true
        fcm[packageName]?.let {
            return it
        }
        return withContext(Dispatchers.IO) {
            val result =
                try {
                    val receivers =
                        pm.queryBroadcastReceivers(
                            Intent(FCM_RECEIVE).setPackage(packageName),
                            PackageManager.MATCH_DISABLED_COMPONENTS,
                        )
                    receivers.isNotEmpty() ||
                        pm.queryIntentServices(
                                Intent(FCM_MESSAGING_EVENT).setPackage(packageName),
                                PackageManager.MATCH_DISABLED_COMPONENTS,
                            )
                            .isNotEmpty()
                } catch (_: Exception) {
                    return@withContext true // 查询失败：显示选项，不缓存
                }
            fcm[packageName] = result
            result
        }
    }

    override suspend fun declaredProcesses(packageName: String): List<String> =
        withContext(Dispatchers.IO) {
            val flags =
                PackageManager.GET_ACTIVITIES or
                    PackageManager.GET_SERVICES or
                    PackageManager.GET_RECEIVERS or
                    PackageManager.GET_PROVIDERS or
                    PackageManager.MATCH_DISABLED_COMPONENTS or
                    PackageManager.MATCH_UNINSTALLED_PACKAGES
            val info =
                try {
                    @Suppress("DEPRECATION") pm.getPackageInfo(packageName, flags)
                } catch (_: Exception) {
                    return@withContext emptyList()
                }
            val main = info.applicationInfo?.processName ?: packageName
            val names = LinkedHashSet<String?>()
            info.activities?.forEach { names.add(it.processName) }
            info.services
                ?.filter { it.flags and ServiceInfo.FLAG_ISOLATED_PROCESS == 0 }
                ?.forEach { names.add(it.processName) }
            info.receivers?.forEach { names.add(it.processName) }
            info.providers?.forEach { names.add(it.processName) }
            // 与守护进程记录进程历史的过滤规则一致
            names.filterNotNull().filter {
                it.isNotEmpty() &&
                    it != main &&
                    it != packageName &&
                    !it.contains("sandboxed_process") &&
                    !it.contains("privileged_process")
            }
        }

    override suspend fun installedApps(): List<InstalledApp> {
        installed?.let {
            return it
        }
        return withContext(Dispatchers.IO) {
            installedLock.withLock { installed ?: loadInstalled().also { installed = it } }
        }
    }

    override suspend fun isSystem(packageName: String): Boolean? {
        systemFlags[packageName]?.let {
            return it
        }
        return withContext(Dispatchers.IO) {
            try {
                @Suppress("DEPRECATION") val info = pm.getApplicationInfo(packageName, 0)
                info.isSystemApp().also { systemFlags[packageName] = it }
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * 当前用户来自 `getInstalledPackages`，名称依次取内存、磁盘缓存（更新时间一致才用）、并行向 PM 查询；其他配置文件（工作资料 / 分身）经
     * `LauncherApps`，取不到就跳过。
     */
    private suspend fun loadInstalled(): List<InstalledApp> {
        val result = LinkedHashMap<Pair<Int, String>, InstalledApp>()
        try {
            @Suppress("DEPRECATION") val packages = pm.getInstalledPackages(0)
            val diskLabels = disk?.loadLabels()
            val current = HashMap<String, AppListDiskStore.CachedLabel>(packages.size * 2)
            val missing = ArrayList<Pair<ApplicationInfo, Long>>()
            var dirty = diskLabels == null || diskLabels.size != packages.size
            for (pkg in packages) {
                val info = pkg.applicationInfo ?: continue
                val name = info.packageName
                val system = info.isSystemApp()
                systemFlags[name] = system
                categories.putIfAbsent(name, info.category)
                result[myUser to name] = InstalledApp(name, myUser, system)
                val time = pkg.lastUpdateTime
                val cachedDisk = diskLabels?.get(name)?.takeIf { it.lastUpdateTime == time }
                val memory = labels[name]
                when {
                    memory != null -> {
                        current[name] = AppListDiskStore.CachedLabel(time, memory)
                        if (cachedDisk?.label != memory) dirty = true
                    }
                    cachedDisk != null -> {
                        labels[name] = cachedDisk.label
                        current[name] = cachedDisk
                    }
                    else -> missing += info to time
                }
            }
            if (missing.isNotEmpty()) {
                dirty = true
                val queried =
                    withContext(Dispatchers.IO.limitedParallelism(LABEL_PARALLELISM)) {
                        missing
                            .map { (info, time) ->
                                async {
                                    try {
                                        Triple(
                                            info.packageName,
                                            time,
                                            pm.getApplicationLabel(info).toString(),
                                        )
                                    } catch (_: Exception) {
                                        null
                                    }
                                }
                            }
                            .awaitAll()
                    }
                for (item in queried) {
                    if (item == null) continue
                    labels[item.first] = item.third
                    current[item.first] = AppListDiskStore.CachedLabel(item.second, item.third)
                }
            }
            if (dirty && disk != null) loadScope.launch { disk.saveLabels(current) }
        } catch (_: Exception) {}
        try {
            val users = appContext.getSystemService(UserManager::class.java)
            val launcher = appContext.getSystemService(LauncherApps::class.java)
            for (handle in users.userProfiles) {
                val userId = handle.hashCode()
                if (userId == myUser) continue
                try {
                    for (activity in launcher.getActivityList(null, handle)) {
                        val info = activity.applicationInfo
                        if (!labels.containsKey(info.packageName)) {
                            try {
                                labels[info.packageName] = activity.label.toString()
                            } catch (_: Exception) {}
                        }
                        result.putIfAbsent(
                            userId to info.packageName,
                            InstalledApp(info.packageName, userId, info.isSystemApp()),
                        )
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        return result.values.toList()
    }

    @Volatile private var launchers: Set<String>? = null
    private val categories = ConcurrentHashMap<String, Int>()

    override suspend fun launcherPackages(): Set<String> {
        launchers?.let {
            return it
        }
        return withContext(Dispatchers.IO) {
            val set =
                try {
                    pm.queryIntentActivities(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                            PackageManager.MATCH_ALL,
                        )
                        .mapNotNullTo(HashSet()) { it.activityInfo?.packageName }
                } catch (_: Exception) {
                    emptySet()
                }
            // 系统设置的兜底桌面（FallbackHome）不是真正的桌面，但它的前台时间同样不该计入
            set.also { launchers = it }
        }
    }

    override suspend fun category(packageName: String): Int? {
        categories[packageName]?.let {
            return it.takeIf { c -> c != ApplicationInfo.CATEGORY_UNDEFINED }
        }
        return withContext(Dispatchers.IO) {
            try {
                @Suppress("DEPRECATION") val info = pm.getApplicationInfo(packageName, 0)
                categories[packageName] = info.category
                info.category.takeIf { it != ApplicationInfo.CATEGORY_UNDEFINED }
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun categoryTitle(category: Int): String? =
        ApplicationInfo.getCategoryTitle(appContext, category)?.toString()

    private fun ApplicationInfo.isSystemApp(): Boolean =
        flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

    override fun cachedIcon(packageName: String): ImageBitmap? =
        cachedIcon(packageName, myUser, (48 * density).toInt())

    override fun cachedIcon(packageName: String, sizePx: Int): ImageBitmap? =
        cachedIcon(packageName, myUser, sizePx)

    override fun cachedIconExact(packageName: String, userId: Int?, sizePx: Int): ImageBitmap? {
        val px = bucket(sizePx)
        return icons.get(iconKey(packageName, userId ?: myUser, px))
    }

    override suspend fun icon(packageName: String, sizePx: Int): ImageBitmap? =
        icon(packageName, myUser, sizePx)

    /** 尺寸分档：32 / 48 / 64 / 96 / 128 dp，取不小于请求尺寸的最小一档，超过时按请求尺寸（上限 512 px）。 */
    private fun bucket(sizePx: Int): Int {
        val wanted = sizePx.coerceIn(16, MAX_ICON_PX)
        for (dp in BUCKETS_DP) {
            val px = (dp * density).toInt()
            if (px >= wanted) return px.coerceAtMost(MAX_ICON_PX)
        }
        return wanted
    }

    private fun iconKey(packageName: String, userId: Int, px: Int) = "$userId:$packageName:$px"

    override fun cachedIcon(packageName: String, userId: Int, sizePx: Int): ImageBitmap? {
        val px = bucket(sizePx)
        icons.get(iconKey(packageName, userId, px))?.let {
            return it
        }
        // 先拿别的档位顶上（更大的优先），正确尺寸解码好后再替换
        for (dp in BUCKETS_DP.reversed()) {
            val other = (dp * density).toInt().coerceAtMost(MAX_ICON_PX)
            if (other == px) continue
            icons.get(iconKey(packageName, userId, other))?.let {
                return it
            }
        }
        return null
    }

    override suspend fun icon(packageName: String, userId: Int, sizePx: Int): ImageBitmap? {
        val px = bucket(sizePx)
        val key = iconKey(packageName, userId, px)
        icons.get(key)?.let {
            return it
        }
        val job =
            inFlight.computeIfAbsent(key) {
                loadScope.async(start = CoroutineStart.LAZY) {
                    try {
                        decodeIcon(packageName, userId, px)?.also { icons.put(key, it) }
                    } finally {
                        inFlight.remove(key)
                    }
                }
            }
        job.start()
        return job.await()
    }

    /** 分身 / 其他用户：先取 LauncherApps 的系统角标图标，取不到用 `getUserBadgedIcon`；本用户取应用图标。 */
    private fun decodeIcon(packageName: String, userId: Int, px: Int): ImageBitmap? {
        val drawable =
            try {
                if (userId == myUser) {
                    pm.getApplicationIcon(packageName)
                } else {
                    val handle = UserHandle.getUserHandleForUid(userId * USER_RANGE)
                    val badged =
                        try {
                            appContext
                                .getSystemService(LauncherApps::class.java)
                                ?.getActivityList(packageName, handle)
                                ?.firstOrNull()
                                ?.getBadgedIcon(densityDpi)
                        } catch (_: Exception) {
                            null
                        }
                    badged ?: pm.getUserBadgedIcon(pm.getApplicationIcon(packageName), handle)
                }
            } catch (_: Exception) {
                return null
            }
        return try {
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, px, px)
            drawable.draw(canvas)
            bitmap.prepareToDraw()
            bitmap.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val USER_RANGE = 100_000
        const val MIN_ICON_CACHE_BYTES = 4 * 1024 * 1024
        const val MAX_ICON_PX = 512
        const val LABEL_PARALLELISM = 4
        val BUCKETS_DP = intArrayOf(32, 48, 64, 96, 128)

        fun iconCacheBytes(context: Context): Int {
            val am = context.getSystemService(ActivityManager::class.java)
            val classMb = am?.memoryClass ?: 0
            return maxOf(MIN_ICON_CACHE_BYTES, classMb * 1024 * 1024 / 8)
        }

        const val FCM_RECEIVE = "com.google.android.c2dm.intent.RECEIVE"
        const val FCM_MESSAGING_EVENT = "com.google.firebase.MESSAGING_EVENT"
    }
}

val LocalAppInfo = staticCompositionLocalOf<AppInfoSource> { NoAppInfo }
