package com.zeaolv.astop.data

import android.content.Context
import android.os.UserManager
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.ui.apps.ConfigApp
import com.zeaolv.astop.ui.apps.defaultSummary
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 应用配置列表快照的磁盘存取；任何失败都当作没有缓存。 */
interface ConfigListSnapshotStore {
    suspend fun load(): List<ConfigApp>?

    suspend fun save(list: List<ConfigApp>)
}

/** 应用名缓存与配置列表快照，存在凭据加密区 `filesDir`。进程可能在用户解锁前被拉起：未解锁时读返回 null、写直接跳过。 */
class AppListDiskStore(context: Context) : ConfigListSnapshotStore {
    private val appContext: Context = context.applicationContext

    private val unlocked: Boolean
        get() = appContext.getSystemService(UserManager::class.java)?.isUserUnlocked != false

    private fun file(name: String) = File(appContext.filesDir, name)

    private fun languageTags(): String = appContext.resources.configuration.locales.toLanguageTags()

    /** 读应用名缓存：包名 → 更新时间与名称；语言变了整份作废。 */
    fun loadLabels(): Map<String, CachedLabel>? {
        if (!unlocked) return null
        return try {
            val f = file(LABELS_FILE)
            if (!f.exists()) return null
            DataInputStream(f.inputStream().buffered()).use { input ->
                if (input.readInt() != VERSION) return null
                if (input.readUTF() != languageTags()) return null
                val count = input.readInt()
                if (count !in 0..MAX_ENTRIES) return null
                val map = HashMap<String, CachedLabel>(count * 2)
                repeat(count) {
                    val pkg = input.readUTF()
                    val time = input.readLong()
                    map[pkg] = CachedLabel(time, input.readUTF())
                }
                map
            }
        } catch (_: Exception) {
            null
        }
    }

    /** 整份写回当前用户的应用名表。 */
    fun saveLabels(labels: Map<String, CachedLabel>) {
        if (!unlocked) return
        writeAtomic(LABELS_FILE) { out ->
            out.writeInt(VERSION)
            out.writeUTF(languageTags())
            out.writeInt(labels.size)
            for ((pkg, item) in labels) {
                out.writeUTF(pkg)
                out.writeLong(item.lastUpdateTime)
                out.writeUTF(item.label)
            }
        }
    }

    override suspend fun load(): List<ConfigApp>? =
        withContext(Dispatchers.IO) {
            if (!unlocked) return@withContext null
            try {
                val f = file(LIST_FILE)
                if (!f.exists()) return@withContext null
                DataInputStream(f.inputStream().buffered()).use { input ->
                    if (input.readInt() != LIST_VERSION) return@withContext null
                    if (input.readUTF() != languageTags()) return@withContext null
                    val count = input.readInt()
                    if (count !in 0..MAX_ENTRIES) return@withContext null
                    val list = ArrayList<ConfigApp>(count)
                    repeat(count) {
                        val userId = input.readInt()
                        val pkg = input.readUTF()
                        val label = input.readUTF()
                        val modeName = input.readUTF()
                        val critical = input.readBoolean()
                        val system = input.readBoolean()
                        val known = input.readBoolean()
                        val mode =
                            try {
                                FreezeMode.valueOf(modeName)
                            } catch (_: IllegalArgumentException) {
                                return@repeat
                            }
                        val summary =
                            defaultSummary(AppKey(userId, pkg), system)
                                .copy(mode = mode, critical = critical)
                        list += ConfigApp(summary, label, known)
                    }
                    list
                }
            } catch (_: Exception) {
                null
            }
        }

    override suspend fun save(list: List<ConfigApp>) {
        withContext(Dispatchers.IO) {
            if (!unlocked) return@withContext
            writeAtomic(LIST_FILE) { out ->
                out.writeInt(LIST_VERSION)
                out.writeUTF(languageTags())
                out.writeInt(list.size)
                for (app in list) {
                    val s = app.summary
                    out.writeInt(s.key.userId)
                    out.writeUTF(s.key.packageName)
                    out.writeUTF(app.label)
                    out.writeUTF(s.mode.name)
                    out.writeBoolean(s.critical)
                    out.writeBoolean(s.system)
                    out.writeBoolean(app.known)
                }
            }
        }
    }

    /** 先写临时文件再改名；失败静默。 */
    private fun writeAtomic(name: String, body: (DataOutputStream) -> Unit) {
        val target = file(name)
        val tmp = File(target.parentFile, "$name.tmp")
        try {
            DataOutputStream(tmp.outputStream().buffered()).use { body(it) }
            if (!tmp.renameTo(target)) tmp.delete()
        } catch (_: Exception) {
            tmp.delete()
        }
    }

    /** 应用名缓存条目：[lastUpdateTime] 相同才视为有效。 */
    class CachedLabel(val lastUpdateTime: Long, val label: String)

    private companion object {
        const val VERSION = 1

        /** 配置列表快照：v2 起带语言标记，语言变了整份作废。 */
        const val LIST_VERSION = 2

        /** 条数上限：超出视为文件损坏，避免按异常条数巨量分配。 */
        const val MAX_ENTRIES = 100_000
        const val LABELS_FILE = "app_labels.bin"
        const val LIST_FILE = "app_config_list.bin"
    }
}
