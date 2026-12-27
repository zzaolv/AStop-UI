package com.zeaolv.astop.ui.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.data.AppLanguage
import com.zeaolv.astop.data.AppearanceStore
import com.zeaolv.astop.data.LanguageController
import com.zeaolv.astop.data.PageSnapshotCache
import com.zeaolv.astop.data.UiPrefs
import com.zeaolv.astop.data.UpdateChecks
import com.zeaolv.astop.designsystem.theme.AccentSource
import com.zeaolv.astop.designsystem.theme.AppearanceLimits
import com.zeaolv.astop.designsystem.theme.BackgroundType
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.designsystem.theme.ThemeMode
import com.zeaolv.astop.sdk.Clamped
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.DownloadProgress
import com.zeaolv.astop.sdk.EngineInfo
import com.zeaolv.astop.sdk.EngineState
import com.zeaolv.astop.sdk.ExtensionInfo
import com.zeaolv.astop.sdk.ExtensionState
import com.zeaolv.astop.sdk.FreezeMethod
import com.zeaolv.astop.sdk.GlobalSettings
import com.zeaolv.astop.sdk.GlobalSettingsPatch
import com.zeaolv.astop.sdk.KernelSource
import com.zeaolv.astop.sdk.OomCurve
import com.zeaolv.astop.sdk.OomPolicy
import com.zeaolv.astop.sdk.OomRule
import com.zeaolv.astop.sdk.TimeRange
import com.zeaolv.astop.sdk.UmmsMode
import com.zeaolv.astop.sdk.UpdateInfo
import com.zeaolv.astop.sdk.UsageCategories
import com.zeaolv.astop.sdk.UsageSettings
import com.zeaolv.astop.sdk.UsageSettingsPatch
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.WriteViewModel
import com.zeaolv.astop.ui.common.coreCatching
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// 冻结全局设置

@Immutable
data class FreezeSettingsState(
    val settings: GlobalSettings = GlobalSettings(),
    val engine: EngineState = EngineState.RUNNING,
    val engineInfo: EngineInfo = EngineInfo(),
    val clamped: List<Clamped> = emptyList(),
    val message: UiMessage? = null,
)

class FreezeSettingsViewModel(private val client: CoreClient, bus: AppEventBus) :
    WriteViewModel(bus) {
    val uiState: StateFlow<FreezeSettingsState> =
        combine(
                client.freezer.settings,
                client.freezer.engine,
                client.freezer.engineInfo,
                clampedFlow,
                messageFlow,
            ) { s, e, i, c, m ->
                FreezeSettingsState(s, e, i, c, m)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                FreezeSettingsState(
                    client.freezer.settings.value,
                    client.freezer.engine.value,
                    client.freezer.engineInfo.value,
                ),
            )

    fun setFreezeMethod(v: FreezeMethod) = write {
        client.freezer.update(GlobalSettingsPatch(freezeMethod = v))
    }

    fun setUmmsMode(v: UmmsMode) = write {
        client.freezer.update(GlobalSettingsPatch(ummsMode = v))
    }

    fun setKernelSource(v: KernelSource) = write {
        client.freezer.update(GlobalSettingsPatch(kernelSource = v))
    }

    fun setDozeTakeover(v: Boolean) = write {
        client.freezer.update(GlobalSettingsPatch(dozeTakeover = v))
    }

    fun setSystemTuning(v: Boolean) = write {
        client.freezer.update(GlobalSettingsPatch(systemTuning = v))
    }

    fun setOomPolicy(v: OomPolicy) = write {
        client.freezer.update(GlobalSettingsPatch(oomPolicy = v))
    }

    fun setGmsHeartbeatFix(v: Boolean) = write {
        client.freezer.update(GlobalSettingsPatch(gmsHeartbeatFix = v))
    }

    fun setAutoDaemonUpdate(v: Boolean) = write {
        client.freezer.update(GlobalSettingsPatch(autoDaemonUpdate = v))
    }
}

// OOM 规则编辑

enum class OomRuleError {
    TOO_MANY,
    SOURCE_RANGE,
    TARGET_RANGE,
    OVERLAP,
    CURVE,
}

/** 最多 32 条，源区间在 -1000～1000 且 min<=max、互不重叠，目标 -1000～1000。 */
object OomRuleValidation {
    const val MAX_RULES = 32

    fun validate(rules: List<OomRule>): OomRuleError? {
        if (rules.size > MAX_RULES) return OomRuleError.TOO_MANY
        for (r in rules) {
            if (r.srcMin > r.srcMax || r.srcMin < -1000 || r.srcMax > 1000)
                return OomRuleError.SOURCE_RANGE
            val (lo, hi) =
                when (val c = r.curve) {
                    is OomCurve.Linear -> c.targetMin to c.targetMax
                    is OomCurve.Sigmoid -> {
                        if (c.steepness <= 0.0 || c.midpoint < r.srcMin || c.midpoint > r.srcMax)
                            return OomRuleError.CURVE
                        c.targetMin to c.targetMax
                    }
                }
            if (lo > hi || lo < -1000 || hi > 1000) return OomRuleError.TARGET_RANGE
        }
        val sorted = rules.sortedBy { it.srcMin }
        for (i in 1 until sorted.size) if (sorted[i].srcMin <= sorted[i - 1].srcMax)
            return OomRuleError.OVERLAP
        return null
    }

    /** 取现有区间之后的第一块空位。 */
    fun nextRule(existing: List<OomRule>): OomRule {
        val start = (existing.maxOfOrNull { it.srcMax } ?: -1001) + 1
        val lo = start.coerceIn(-1000, 1000)
        val hi = (lo + 99).coerceAtMost(1000)
        return OomRule(existing.size, lo, hi, true, OomCurve.Linear(601, 700))
    }
}

@Immutable
data class OomRulesState(
    val rules: List<OomRule> = emptyList(),
    val error: OomRuleError? = null,
    val dirty: Boolean = false,
    val clamped: List<Clamped> = emptyList(),
    val message: UiMessage? = null,
    val saved: Boolean = false,
)

class OomRulesViewModel(private val client: CoreClient, bus: AppEventBus) : WriteViewModel(bus) {
    private val draft = MutableStateFlow(OomRulesState(rules = client.freezer.oomRules.value))

    val uiState: StateFlow<OomRulesState> =
        combine(draft, clampedFlow, messageFlow) { d, c, m -> d.copy(clamped = c, message = m) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), draft.value)

    private fun edit(transform: (List<OomRule>) -> List<OomRule>) {
        draft.update {
            val rules = transform(it.rules).mapIndexed { i, r -> r.copy(priority = i) }
            it.copy(
                rules = rules,
                error = OomRuleValidation.validate(rules),
                dirty = true,
                saved = false,
            )
        }
    }

    fun addRule() = edit { it + OomRuleValidation.nextRule(it) }

    fun removeRule(index: Int) = edit { it.filterIndexed { i, _ -> i != index } }

    fun updateRule(index: Int, rule: OomRule) = edit { list ->
        list.mapIndexed { i, r -> if (i == index) rule else r }
    }

    /** 校验通过才写入；夹取逐项提示。 */
    fun save() {
        val s = draft.value
        val err = OomRuleValidation.validate(s.rules)
        if (err != null) {
            draft.update { it.copy(error = err) }
            return
        }
        write {
            client.freezer.setOomRules(s.rules).also {
                draft.update { d -> d.copy(dirty = false, saved = true) }
            }
        }
    }

    override fun onConflict() {
        draft.value = OomRulesState(rules = client.freezer.oomRules.value)
    }
}

// 外观与语言

class AppearanceViewModel(private val store: AppearanceStore) : ViewModel() {
    val prefs: StateFlow<UiPrefs> = store.prefs

    fun setThemeMode(v: ThemeMode) = update { it.copy(themeMode = v) }

    fun setPureBlack(v: Boolean) = update { it.copy(pureBlack = v) }

    fun setAccent(v: AccentSource) = update { it.copy(accent = v) }

    /** 种子色；alpha 一律按不透明处理。 */
    fun setCustomAccent(argb: Int) = update {
        it.copy(accent = AccentSource.Custom(argb or 0xFF000000.toInt()))
    }

    fun setCardStyle(v: CardStyle) = update { it.copy(cardStyle = v) }

    /** 夹取到 0..2。 */
    fun setLiquidStrength(v: Float) = update {
        it.copy(
            liquidStrength = v.coerceIn(AppearanceLimits.LIQUID_MIN, AppearanceLimits.LIQUID_MAX)
        )
    }

    /** 夹取到 0.1..1。 */
    fun setCardOpacity(v: Float) = update {
        it.copy(
            cardOpacity =
                v.coerceIn(AppearanceLimits.CARD_OPACITY_MIN, AppearanceLimits.CARD_OPACITY_MAX)
        )
    }

    fun setStatusText(v: StatusTextStyle) = update { it.copy(statusTextStyle = v) }

    fun setBackgroundAmbient() = update { it.copy(background = BackgroundType.Ambient) }

    fun setBackgroundSolid() = update { it.copy(background = BackgroundType.Solid) }

    fun setBackgroundImage(uri: String) = update {
        val old = it.background
        it.copy(background = BackgroundType.Image(uri, opacityOf(old), blurOf(old)))
    }

    fun setBackgroundVideo(uri: String) = update {
        val old = it.background
        it.copy(background = BackgroundType.Video(uri, opacityOf(old), blurOf(old)))
    }

    fun setOpacity(v: Float) = update {
        when (val b = it.background) {
            is BackgroundType.Image -> it.copy(background = b.copy(opacity = v))
            is BackgroundType.Video -> it.copy(background = b.copy(opacity = v))
            BackgroundType.Ambient,
            BackgroundType.Solid -> it
        }
    }

    fun setBlur(v: Float) = update {
        when (val b = it.background) {
            is BackgroundType.Image -> it.copy(background = b.copy(blurDp = v))
            is BackgroundType.Video -> it.copy(background = b.copy(blurDp = v))
            BackgroundType.Ambient,
            BackgroundType.Solid -> it
        }
    }

    private fun opacityOf(b: BackgroundType) =
        when (b) {
            is BackgroundType.Image -> b.opacity
            is BackgroundType.Video -> b.opacity
            BackgroundType.Ambient,
            BackgroundType.Solid -> 1f
        }

    private fun blurOf(b: BackgroundType) =
        when (b) {
            is BackgroundType.Image -> b.blurDp
            is BackgroundType.Video -> b.blurDp
            BackgroundType.Ambient,
            BackgroundType.Solid -> 0f
        }

    private fun update(
        transform:
            (
                com.zeaolv.astop.designsystem.theme.Appearance
            ) -> com.zeaolv.astop.designsystem.theme.Appearance
    ) {
        viewModelScope.launch { store.updateAppearance(transform) }
    }
}

class LanguageViewModel(private val controller: LanguageController) : ViewModel() {
    private val _current = MutableStateFlow(controller.current())
    val current: StateFlow<AppLanguage> = _current

    /** 返回 true 表示调用方需重建 Activity（Android 12）。 */
    fun select(language: AppLanguage): Boolean {
        _current.value = language
        return controller.apply(language)
    }
}

// 使用数据

@Immutable
data class UsageSettingsState(
    val settings: UsageSettings = UsageSettings(),
    val clamped: List<Clamped> = emptyList(),
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

class UsageSettingsViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    private val clock: Clock = Clock.systemUTC(),
    private val cache: PageSnapshotCache = PageSnapshotCache(),
) : WriteViewModel(bus) {
    val uiState: StateFlow<UsageSettingsState> =
        combine(client.usage.settings, clampedFlow, busyFlow, messageFlow) { s, c, b, m ->
                UsageSettingsState(s, c, b, m)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                UsageSettingsState(client.usage.settings.value),
            )

    fun setEnabled(v: Boolean) = write {
        client.usage.updateSettings(UsageSettingsPatch(enabled = v))
    }

    fun setCategories(c: UsageCategories) = write {
        client.usage.updateSettings(UsageSettingsPatch(categories = c))
    }

    fun setRetention(r: com.zeaolv.astop.sdk.UsageRetention) = write {
        client.usage.updateSettings(UsageSettingsPatch(retention = r))
    }

    fun export(uri: android.net.Uri, hashPackages: Boolean) = act {
        client.usage.export(uri, hashPackages)
    }

    /** 界面已二次确认。 */
    fun deleteAll() = act {
        client.usage.delete(null)
        cache.onUsageDeleted()
    }

    fun deleteRecent(days: Long) = act {
        val now = clock.instant()
        client.usage.delete(TimeRange(now.minus(Duration.ofDays(days)), now))
        cache.onUsageDeleted()
    }
}

// 更新

@Immutable
data class UpdatesState(
    val official: Boolean = false,
    val checking: Boolean = false,
    val checkFailed: Boolean = false,
    val info: UpdateInfo? = null,
    val download: DownloadProgress? = null,
    val downloaded: Boolean = false,
    val lastCheckedAt: Instant? = null,
    /** 等待更新的扩展；第三方构建也保留。 */
    val extensionsWaiting: List<ExtensionInfo> = emptyList(),
    /** 有探针还在运行旧版本，要重启才更新；没有探针或有探针未连接而无法确定时为 null。 */
    val probeOutdated: Boolean? = null,
    val message: UiMessage? = null,
)

class UpdatesViewModel(
    private val client: CoreClient,
    bus: AppEventBus,
    clock: Clock = Clock.systemDefaultZone(),
    private val checks: UpdateChecks = UpdateChecks(client.updates, clock),
) : WriteViewModel(bus) {
    private val local =
        MutableStateFlow(
            UpdatesState(
                official = client.updates.isOfficialBuild,
                info =
                    checks.success
                        ?.first
                        ?.copy(daemonUpdatePending = client.status.core.value.daemonUpdatePending),
                lastCheckedAt = checks.success?.second,
            )
        )

    val uiState: StateFlow<UpdatesState> =
        combine(local, client.extensions.installed, client.status.core, messageFlow) {
                l,
                ext,
                core,
                m ->
                val probes = core.probes
                l.copy(
                    // 检查结果会缓存数小时，守护进程是否待切换以实时状态为准
                    info = l.info?.copy(daemonUpdatePending = core.daemonUpdatePending),
                    extensionsWaiting = ext.filter { it.state == ExtensionState.WAITING_UPDATE },
                    probeOutdated =
                        when {
                            probes.any { it.outdated } -> true
                            probes.isEmpty() || probes.any { !it.connected } -> null
                            else -> false
                        },
                    message = m,
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    /** 仅官方构建；第三方构建没有 APK 在线更新入口。 */
    fun check(manual: Boolean = true) {
        if (!client.updates.isOfficialBuild || local.value.checking || local.value.download != null)
            return
        local.update { it.copy(checking = true) }
        viewModelScope.launch {
            coreCatching { checks.check(manual || checks.lastFailed) }
                .onSuccess { i ->
                    local.update {
                        it.copy(
                            info = i,
                            checking = false,
                            checkFailed = false,
                            lastCheckedAt = checks.success?.second,
                        )
                    }
                }
                .onFailure { e ->
                    messageFlow.value = errorMessage(e)
                    local.update { it.copy(checking = false, checkFailed = true) }
                }
        }
    }

    fun download() {
        if (!client.updates.isOfficialBuild || local.value.download != null) return
        local.update { it.copy(download = DownloadProgress(0, null, false)) }
        viewModelScope.launch {
            coreCatching {
                client.updates.downloadApk().collect { p ->
                    local.update { it.copy(download = p, downloaded = p.done) }
                }
            }
                .onFailure { e ->
                    local.update { it.copy(download = null, downloaded = false) }
                    messageFlow.value = errorMessage(e)
                }
        }
    }

    fun install() = act { client.updates.installApk() }

    fun applyDaemonUpdate() = act { client.updates.applyDaemonUpdateNow() }
}
