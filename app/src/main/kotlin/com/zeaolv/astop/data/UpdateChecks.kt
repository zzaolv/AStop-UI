package com.zeaolv.astop.data

import com.zeaolv.astop.sdk.UpdateInfo
import com.zeaolv.astop.sdk.UpdatesApi
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 主界面与更新页共用检查结果。并发调用等待同一轮，手动操作可以跳过自动退避。 */
class UpdateChecks(private val api: UpdatesApi, private val clock: Clock) {
    private val lock = Mutex()
    @Volatile private var last: Attempt? = null

    private class Attempt(val result: Result<UpdateInfo>)

    private var attempted: Long? = null
    private var failures = 0
    var success: Pair<UpdateInfo, Instant>? = null
        private set

    /** 最近一次检查失败。用户打开更新页时据此重新检查，不受自动退避限制。 */
    val lastFailed: Boolean
        get() = last?.result?.isFailure == true

    suspend fun check(manual: Boolean): UpdateInfo {
        val before = last
        return lock.withLock {
            val now = clock.millis()
            val age = attempted?.let { now - it } ?: Long.MAX_VALUE
            val wait = if (failures == 0) 12 * 60 * 60_000L else 60_000L shl (failures - 1)
            if (before !== last || (!manual && age in 0 until wait))
                return@withLock last!!.result.getOrThrow()
            val result = coreCatching { api.check() }
            attempted = clock.millis()
            result
                .onSuccess {
                    success = it to clock.instant()
                    failures = 0
                }
                .onFailure { failures = (failures + 1).coerceAtMost(6) }
            last = Attempt(result)
            result.getOrThrow()
        }
    }
}
