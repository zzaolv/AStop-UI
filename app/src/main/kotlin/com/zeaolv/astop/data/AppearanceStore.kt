@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.zeaolv.astop.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zeaolv.astop.designsystem.theme.AccentPresets
import com.zeaolv.astop.designsystem.theme.AccentSource
import com.zeaolv.astop.designsystem.theme.Appearance
import com.zeaolv.astop.designsystem.theme.AppearanceLimits
import com.zeaolv.astop.designsystem.theme.BackgroundType
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.designsystem.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 纯界面偏好的快照（不进入守护进程的共享库）。
 *
 * @param loaded 是否已从存储读出；用户解锁前不读取凭据加密区，此时为 `false`，界面用默认外观。
 * @param probeDone 首次启动的玻璃性能探测是否已完成。
 * @param usagePromptShown 引导中"记录使用数据"询问是否已处理。
 * @param pendingUsageChoice 引导页中勾选的选择；守护进程就绪后写入使用数据设置。
 * @param onboardingDone 引导是否已完成；完成后永远显示主导航，异常用顶部横幅提示。
 * @param probeDowngraded 探测判定性能不足、已自动改用较轻的卡片风格；引导页外观页据此提示。
 * @param ignoredUpdate 用户选了不再提醒的版本号；更新的版本仍会提醒。
 */
@Immutable
data class UiPrefs(
    val appearance: Appearance = Appearance(),
    val loaded: Boolean = false,
    val probeDone: Boolean = false,
    val usagePromptShown: Boolean = false,
    val pendingUsageChoice: Boolean? = null,
    val onboardingDone: Boolean = false,
    val probeDowngraded: Boolean = false,
    val ignoredUpdate: String? = null,
)

/** 界面偏好的存储抽象，便于 ViewModel 单元测试与截图测试替换。 */
interface AppearanceStore {
    val prefs: StateFlow<UiPrefs>

    suspend fun updateAppearance(transform: (Appearance) -> Appearance)

    /** 记录探测完成；[recommended] 非 null 且不是液态玻璃时，同时把卡片风格改为建议值。 */
    suspend fun completeProbe(recommended: CardStyle?)

    suspend fun setPendingUsageChoice(enabled: Boolean)

    suspend fun markUsagePromptShown()

    /** 标记首次引导已完成。 */
    suspend fun completeOnboarding()

    /** 不再提醒更新到 [version]。 */
    suspend fun ignoreUpdate(version: String)
}

/** 内存实现：测试与预览使用。 */
class InMemoryAppearanceStore(
    initial: UiPrefs = UiPrefs(loaded = true, probeDone = true, onboardingDone = true)
) : AppearanceStore {
    private val state = MutableStateFlow(initial)
    override val prefs: StateFlow<UiPrefs> = state

    override suspend fun updateAppearance(transform: (Appearance) -> Appearance) {
        state.value = state.value.copy(appearance = transform(state.value.appearance))
    }

    override suspend fun completeProbe(recommended: CardStyle?) {
        val cur = state.value
        val appearance =
            if (recommended != null && recommended != CardStyle.LiquidGlass) {
                cur.appearance.copy(cardStyle = recommended)
            } else {
                cur.appearance
            }
        state.value =
            cur.copy(
                probeDone = true,
                appearance = appearance,
                probeDowngraded = appearance.cardStyle != cur.appearance.cardStyle,
            )
    }

    override suspend fun setPendingUsageChoice(enabled: Boolean) {
        state.value = state.value.copy(pendingUsageChoice = enabled)
    }

    override suspend fun markUsagePromptShown() {
        state.value = state.value.copy(usagePromptShown = true, pendingUsageChoice = null)
    }

    override suspend fun completeOnboarding() {
        state.value = state.value.copy(onboardingDone = true)
    }

    override suspend fun ignoreUpdate(version: String) {
        state.value = state.value.copy(ignoredUpdate = version)
    }
}

private val Context.uiDataStore: DataStore<Preferences> by preferencesDataStore(name = "ui_prefs")

/** [Appearance] 与 Preferences 之间的编码（纯函数，便于单元测试）。 */
object AppearanceCodec {
    private val themeMode = stringPreferencesKey("theme_mode")
    private val pureBlack = booleanPreferencesKey("pure_black")
    private val accent = stringPreferencesKey("accent") // "dynamic"、"custom" 或预设 id
    private val accentCustom = intPreferencesKey("accent_custom") // 自定义种子色（ARGB）
    private val liquidStrength = floatPreferencesKey("liquid_strength") // 0..2，缺省 1
    private val cardOpacity = floatPreferencesKey("card_opacity") // 0.1..1，缺省 1
    private val cardStyle = stringPreferencesKey("card_style")
    private val bgType = stringPreferencesKey("bg_type") // ambient / solid / image / video
    private val bgUri = stringPreferencesKey("bg_uri")
    private val bgOpacity = floatPreferencesKey("bg_opacity")
    private val bgBlur = floatPreferencesKey("bg_blur")
    private val statusText = stringPreferencesKey("status_text")
    internal val probeDone = booleanPreferencesKey("probe_done")
    internal val usagePromptShown = booleanPreferencesKey("usage_prompt_shown")
    internal val pendingUsage = booleanPreferencesKey("pending_usage_choice")
    internal val onboardingDone = booleanPreferencesKey("onboarding_done")
    internal val probeDowngraded = booleanPreferencesKey("probe_downgraded")
    internal val ignoredUpdate = stringPreferencesKey("ignored_update")

    private inline fun <reified E : Enum<E>> Preferences.enumOf(
        key: Preferences.Key<String>,
        default: E,
    ): E = this[key]?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    fun decode(p: Preferences): UiPrefs {
        val background: BackgroundType =
            when (p[bgType]) {
                "image" ->
                    p[bgUri]?.let { BackgroundType.Image(it, p[bgOpacity] ?: 1f, p[bgBlur] ?: 0f) }
                "video" ->
                    p[bgUri]?.let { BackgroundType.Video(it, p[bgOpacity] ?: 1f, p[bgBlur] ?: 0f) }
                "solid" -> BackgroundType.Solid
                else -> null
            } ?: BackgroundType.Ambient
        val accentSource =
            when (val a = p[accent]) {
                null -> AccentSource.Preset(AccentPresets.DEFAULT_ID)
                "dynamic" -> AccentSource.Dynamic
                "custom" ->
                    p[accentCustom]?.let { AccentSource.Custom(it or OPAQUE) }
                        ?: AccentSource.Preset(AccentPresets.DEFAULT_ID)
                else -> AccentSource.Preset(a)
            }
        return UiPrefs(
            appearance =
                Appearance(
                    themeMode = p.enumOf(themeMode, ThemeMode.System),
                    pureBlack = p[pureBlack] ?: false,
                    accent = accentSource,
                    cardStyle = p.enumOf(cardStyle, CardStyle.LiquidGlass),
                    background = background,
                    statusTextStyle = p.enumOf(statusText, StatusTextStyle.Standard),
                    liquidStrength =
                        (p[liquidStrength] ?: 1f).coerceIn(
                            AppearanceLimits.LIQUID_MIN,
                            AppearanceLimits.LIQUID_MAX,
                        ),
                    cardOpacity =
                        (p[cardOpacity] ?: 1f).coerceIn(
                            AppearanceLimits.CARD_OPACITY_MIN,
                            AppearanceLimits.CARD_OPACITY_MAX,
                        ),
                ),
            loaded = true,
            probeDone = p[probeDone] ?: false,
            usagePromptShown = p[usagePromptShown] ?: false,
            pendingUsageChoice = p[pendingUsage],
            // 迁移：已到过主界面（问过使用数据）的老用户不再看到引导
            onboardingDone = p[onboardingDone] ?: p[usagePromptShown] ?: false,
            probeDowngraded = p[probeDowngraded] ?: false,
            ignoredUpdate = p[ignoredUpdate],
        )
    }

    fun encode(p: MutablePreferences, a: Appearance) {
        p[themeMode] = a.themeMode.name
        p[pureBlack] = a.pureBlack
        p[accent] =
            when (val s = a.accent) {
                AccentSource.Dynamic -> "dynamic"
                is AccentSource.Preset -> s.id
                is AccentSource.Custom -> "custom"
            }
        // 只在选中自定义色时保留种子色；切回预设 / 莫奈后清掉
        val custom = a.accent as? AccentSource.Custom
        if (custom != null) p[accentCustom] = custom.argb or OPAQUE else p.remove(accentCustom)
        p[cardStyle] = a.cardStyle.name
        when (val b = a.background) {
            BackgroundType.Ambient -> {
                p[bgType] = "ambient"
                p.remove(bgUri)
            }
            BackgroundType.Solid -> {
                p[bgType] = "solid"
                p.remove(bgUri)
            }
            is BackgroundType.Image -> {
                p[bgType] = "image"
                p[bgUri] = b.uri
                p[bgOpacity] = b.opacity
                p[bgBlur] = b.blurDp
            }
            is BackgroundType.Video -> {
                p[bgType] = "video"
                p[bgUri] = b.uri
                p[bgOpacity] = b.opacity
                p[bgBlur] = b.blurDp
            }
        }
        p[statusText] = a.statusTextStyle.name
        p[liquidStrength] =
            a.liquidStrength.coerceIn(AppearanceLimits.LIQUID_MIN, AppearanceLimits.LIQUID_MAX)
        p[cardOpacity] =
            a.cardOpacity.coerceIn(
                AppearanceLimits.CARD_OPACITY_MIN,
                AppearanceLimits.CARD_OPACITY_MAX,
            )
    }

    private const val OPAQUE = 0xFF000000.toInt()
}

/**
 * 基于 DataStore Preferences 的实现。LSPosed 可能在用户解锁前拉起进程：[UserManager.isUserUnlocked] 为真之前不读取存储，
 * 先用默认外观；解锁（`ACTION_USER_UNLOCKED`）后再加载。
 */
class DataStoreAppearanceStore(private val context: Context, scope: CoroutineScope) :
    AppearanceStore {
    private val store: DataStore<Preferences>
        get() = context.uiDataStore

    override val prefs: StateFlow<UiPrefs> =
        unlockedFlow(context)
            .distinctUntilChanged()
            .flatMapLatest { unlocked ->
                if (unlocked) store.data.map(AppearanceCodec::decode) else flowOf(UiPrefs())
            }
            .stateIn(scope, SharingStarted.Eagerly, UiPrefs())

    override suspend fun updateAppearance(transform: (Appearance) -> Appearance) {
        store.edit { p ->
            val current = AppearanceCodec.decode(p).appearance
            AppearanceCodec.encode(p, transform(current))
        }
    }

    override suspend fun completeProbe(recommended: CardStyle?) {
        store.edit { p ->
            p[AppearanceCodec.probeDone] = true
            if (recommended != null && recommended != CardStyle.LiquidGlass) {
                val current = AppearanceCodec.decode(p).appearance
                AppearanceCodec.encode(p, current.copy(cardStyle = recommended))
                p[AppearanceCodec.probeDowngraded] = true
            }
        }
    }

    override suspend fun setPendingUsageChoice(enabled: Boolean) {
        store.edit { it[AppearanceCodec.pendingUsage] = enabled }
    }

    override suspend fun markUsagePromptShown() {
        store.edit {
            it[AppearanceCodec.usagePromptShown] = true
            it.remove(AppearanceCodec.pendingUsage)
        }
    }

    override suspend fun completeOnboarding() {
        store.edit { it[AppearanceCodec.onboardingDone] = true }
    }

    override suspend fun ignoreUpdate(version: String) {
        store.edit { it[AppearanceCodec.ignoredUpdate] = version }
    }

    private companion object {
        /** 用户是否已解锁；未解锁时等待 `ACTION_USER_UNLOCKED`。 */
        fun unlockedFlow(context: Context): Flow<Boolean> = callbackFlow {
            val um = context.getSystemService(UserManager::class.java)
            if (um == null || um.isUserUnlocked) {
                trySend(true)
                awaitClose {}
            } else {
                trySend(false)
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(c: Context?, intent: Intent?) {
                            trySend(true)
                        }
                    }
                context.registerReceiver(
                    receiver,
                    IntentFilter(Intent.ACTION_USER_UNLOCKED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
                awaitClose { context.unregisterReceiver(receiver) }
            }
        }
    }
}
