package com.zeaolv.astop.data

import android.content.Context
import com.zeaolv.astop.BuildConfig
import com.zeaolv.astop.ui.common.coreCatching
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class PublicAnnouncement(
    val key: String,
    val title: String,
    val body: String,
    val expires: Long,
    val action: String,
)

internal fun parseAnnouncement(raw: String, versionCode: Int): PublicAnnouncement? {
    val response = JSONObject(raw)
    val data = response.getJSONObject("announcement")
    val revision = response.getLong("version")
    val id = data.getString("id").trim()
    val title = data.getString("title").trim()
    val body = data.getString("body").trim()
    val expires = data.getLong("expires_at")
    val min = data.getInt("min_version")
    val max = data.getInt("max_version")
    val action = data.getString("action")
    require(
        revision > 0 &&
            id.length in 1..64 &&
            title.isNotEmpty() &&
            title.codePointCount(0, title.length) <= 60
    )
    require(
        body.isNotEmpty() &&
            body.codePointCount(0, body.length) <= 500 &&
            expires in 1..253402300799L
    )
    require(min >= 0 && (max == 0 || max >= min) && action in listOf("", "updates", "extensions"))
    if (versionCode < min || (max != 0 && versionCode > max)) return null
    return PublicAnnouncement("$id/$revision", title, body, expires * 1000, action)
}

/** 只在概览可见时读取。离线保留未过期的公告，204 明确撤回。 */
class Announcements(context: Context) {
    private val prefs by lazy {
        context.getSharedPreferences("public_announcement", Context.MODE_PRIVATE)
    }
    private val current = MutableStateFlow<PublicAnnouncement?>(null)
    val visible: StateFlow<PublicAnnouncement?> = current

    fun dismiss(notice: PublicAnnouncement) {
        prefs.edit().putString("read", notice.key).apply()
        current.compareAndSet(notice, null)
    }

    suspend fun observe() =
        withContext(Dispatchers.IO) {
            if (BuildConfig.FAKE_CORE) return@withContext
            while (true) {
                val now = System.currentTimeMillis()
                val cached =
                    prefs.getString("data", null)?.let {
                        coreCatching { parseAnnouncement(it, BuildConfig.VERSION_CODE) }.getOrNull()
                    }
                current.value = cached?.takeIf {
                    it.expires > now && it.key != prefs.getString("read", null)
                }
                val remaining = prefs.getLong("next", 0) - now
                if (remaining in 1..INTERVAL) {
                    delay(minOf(remaining, current.value?.let { it.expires - now } ?: remaining))
                    continue
                }
                val edit = prefs.edit()
                val result = coreCatching {
                    val raw = fetch()
                    if (raw != null) parseAnnouncement(raw, BuildConfig.VERSION_CODE)
                    edit.putString("data", raw)
                }
                val failures =
                    if (result.isSuccess) 0 else (prefs.getInt("failures", 0) + 1).coerceAtMost(6)
                val wait =
                    if (failures == 0) INTERVAL else minOf(INTERVAL, 60_000L shl (failures - 1))
                edit
                    .putInt("failures", failures)
                    .putLong("next", System.currentTimeMillis() + wait)
                    .apply()
            }
        }

    private fun fetch(): String? {
        val connection =
            URL("https://rn.zeaolv.top/api/v2/announcement").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            return when (connection.responseCode) {
                204 -> null
                200 ->
                    connection.inputStream.bufferedReader().use { reader ->
                        val chars = CharArray(16385)
                        var n = 0
                        while (n < chars.size) {
                            val count = reader.read(chars, n, chars.size - n)
                            if (count < 0) break
                            n += count
                        }
                        require(n < chars.size)
                        String(chars, 0, n)
                    }
                else -> error("公告暂不可用")
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val INTERVAL = 30 * 60_000L
    }
}
