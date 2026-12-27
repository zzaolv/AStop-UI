package com.zeaolv.astop.ui.ext.wakechain

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.IntField
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold

@Composable
internal fun WakeChainSettingsRoute(vm: WakeSettingsViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    WakeChainSettingsScreen(state, vm, onBack)
}

@Composable
internal fun WakeChainSettingsScreen(
    state: WakeSettingsState,
    vm: WakeSettingsViewModel,
    onBack: () -> Unit,
) {
    val s = state.settings
    PageScaffold(
        title = stringResource(R.string.ext_wakechain_settings_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            if (state.loading) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
            }
            if (state.unavailable) {
                item(key = "unavailable", contentType = "card") { WakeUnavailableNotice(vm::load) }
            }
            if (!state.loading && !state.unavailable) {
                item(key = "switches", contentType = "card") {
                    GroupCard {
                        SwitchRow(
                            stringResource(R.string.ext_wakechain_set_enabled),
                            s.enabled,
                            vm::setEnabled,
                            help = stringResource(R.string.ext_wakechain_set_enabled_hint),
                        )
                        ChoiceRow(
                            title = stringResource(R.string.ext_wakechain_set_default),
                            value = s.defaultDeny,
                            options =
                                listOf(
                                    false to stringResource(R.string.ext_wakechain_effect_allow),
                                    true to stringResource(R.string.ext_wakechain_effect_deny),
                                ),
                            onSelect = vm::setDefaultDeny,
                            help = stringResource(R.string.ext_wakechain_set_default_hint),
                        )
                        ChoiceRow(
                            title = stringResource(R.string.ext_wakechain_set_log_mode),
                            value = s.logMode,
                            options =
                                listOf(
                                    WakeLogMode.DENY_ONLY to
                                        stringResource(R.string.ext_wakechain_log_mode_deny_only),
                                    WakeLogMode.WAKE to
                                        stringResource(R.string.ext_wakechain_log_mode_wake),
                                    WakeLogMode.ALL to
                                        stringResource(R.string.ext_wakechain_log_mode_all),
                                ),
                            onSelect = vm::setLogMode,
                        )
                    }
                }
                item(key = "numbers", contentType = "card") {
                    GroupCard {
                        IntField(
                            value = s.startupGraceSeconds,
                            onValid = vm::setStartupGraceSeconds,
                            label =
                                stringResource(
                                    R.string.ext_wakechain_set_grace,
                                    WakeLimits.GRACE_MAX_SECONDS,
                                ),
                        )
                        CardBody { BodyText(stringResource(R.string.ext_wakechain_set_grace_hint)) }
                        IntField(
                            value = s.recentWindowSeconds,
                            onValid = vm::setRecentWindowSeconds,
                            label =
                                stringResource(
                                    R.string.ext_wakechain_set_recent,
                                    WakeLimits.RECENT_MAX_SECONDS,
                                ),
                        )
                        CardBody {
                            BodyText(stringResource(R.string.ext_wakechain_set_recent_hint))
                        }
                        IntField(
                            value = s.retentionDays,
                            onValid = vm::setRetentionDays,
                            label =
                                stringResource(
                                    R.string.ext_wakechain_set_retention,
                                    WakeLimits.RETENTION_MIN_DAYS,
                                    WakeLimits.RETENTION_MAX_DAYS,
                                ),
                        )
                    }
                }
            }
        }
    }
}
