package com.zeaolv.astop.ui.nav

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppearanceStore
import com.zeaolv.astop.data.UiPrefs
import com.zeaolv.astop.data.UpdateChecks
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.sdk.UpdateInfo
import com.zeaolv.astop.sdk.UsageSettingsPatch
import com.zeaolv.astop.ui.common.coreCatching
import com.zeaolv.astop.ui.setup.SetupPages
import java.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 根状态：引导 / 主界面切换（引导只由引导页的最后一页完成）、外观偏好、首次的"记录使用数据"询问、新版本提醒。 */
@Immutable
data class MainUiState(
    val setup: SetupState,
    val prefs: UiPrefs,
    /** 已进入主界面却还没询问过"记录使用数据"，且引导页里也没勾选过：弹出询问。 */
    val askUsage: Boolean = false,
    /** 要提醒的新版本；没有、已选不再提醒或正在询问使用数据时为 null。 */
    val update: UpdateInfo? = null,
) {
    /** 首次引导完成后永远显示主导航；异常由顶部横幅提示。 */
    val showMain: Boolean
        get() = prefs.onboardingDone
}

class MainViewModel(
    private val client: CoreClient,
    private val store: AppearanceStore,
    private val clock: Clock = Clock.systemUTC(),
    private val checks: UpdateChecks = UpdateChecks(client.updates, clock),
) : ViewModel() {
    private val applying = MutableStateFlow(false)
    private val newVersion = MutableStateFlow<UpdateInfo?>(null)
    private var updateCheck: Job? = null
    private var updateCheckedAt: Long? = null

    val uiState: StateFlow<MainUiState> =
        combine(client.setup.state, store.prefs, newVersion) { s, p, u ->
                val askUsage =
                    p.onboardingDone &&
                        SetupPages.isMain(s) &&
                        p.loaded &&
                        !p.usagePromptShown &&
                        p.pendingUsageChoice == null
                MainUiState(
                    setup = s,
                    prefs = p,
                    askUsage = askUsage,
                    update = u?.takeIf { !askUsage && it.latestVersion != p.ignoredUpdate },
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                MainUiState(client.setup.state.value, store.prefs.value),
            )

    init {
        // 引导页里已经勾选过：守护进程就绪后把选择写入使用数据设置，然后标记已询问
        viewModelScope.launch {
            uiState.collect { s ->
                val choice = s.prefs.pendingUsageChoice
                if (
                    s.showMain &&
                        SetupPages.isMain(s.setup) &&
                        s.prefs.loaded &&
                        !s.prefs.usagePromptShown &&
                        choice != null &&
                        !applying.value
                ) {
                    applying.value = true
                    coreCatching {
                        client.usage.updateSettings(UsageSettingsPatch(enabled = choice))
                    }
                        .onSuccess { store.markUsagePromptShown() }
                    applying.value = false
                }
            }
        }
    }

    /** 用户在弹窗里回答；写入失败（守护进程暂不可用）时不标记已询问，下次启动再问。 */
    fun answerUsage(enabled: Boolean) {
        viewModelScope.launch {
            coreCatching { client.usage.updateSettings(UsageSettingsPatch(enabled = enabled)) }
                .onSuccess { store.markUsagePromptShown() }
                .onFailure { store.setPendingUsageChoice(enabled) }
        }
    }

    /** 主界面回到前台时检查新版本，成功后隔 [UPDATE_CHECK_INTERVAL_MS] 才再查；失败不提示，按退避间隔重试。 */
    fun checkUpdate() {
        if (!client.updates.isOfficialBuild || updateCheck?.isActive == true) return
        val now = clock.millis()
        if (updateCheckedAt?.let { now - it in 0 until UPDATE_CHECK_INTERVAL_MS } == true) return
        updateCheck = viewModelScope.launch {
            coreCatching { checks.check(manual = false) }
                .onSuccess { info ->
                    updateCheckedAt = now
                    newVersion.value = info.takeIf { it.available }
                }
        }
    }

    /** 关掉这一次提醒。 */
    fun dismissUpdate() {
        newVersion.value = null
    }

    /** 不再提醒当前这个新版本。 */
    fun ignoreUpdate() {
        val version = newVersion.value?.latestVersion ?: return
        newVersion.value = null
        viewModelScope.launch { store.ignoreUpdate(version) }
    }

    /** 首次探测完成：持久化结果，超预算的设备默认改用"玻璃"或 Material（用户可改回）。 */
    fun completeProbe(recommended: com.zeaolv.astop.designsystem.theme.CardStyle?) {
        viewModelScope.launch { store.completeProbe(recommended) }
    }
}

private const val UPDATE_CHECK_INTERVAL_MS = 12 * 60 * 60_000L
