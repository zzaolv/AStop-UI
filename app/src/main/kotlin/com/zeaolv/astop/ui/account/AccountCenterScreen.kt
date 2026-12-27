package com.zeaolv.astop.ui.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppEventBus
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.AccountSession
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.CoreViewModel
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.UiMessage
import com.zeaolv.astop.ui.common.coreCatching
import com.zeaolv.astop.ui.common.rememberDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountCenterUiState(
    val license: LicenseState,
    val session: AccountSession? = null,
    val busy: Boolean = false,
    val message: UiMessage? = null,
)

class AccountCenterViewModel(private val client: CoreClient, bus: AppEventBus) :
    CoreViewModel(bus) {
    private val local = MutableStateFlow(Pair(false, null as UiMessage?))

    val uiState: StateFlow<AccountCenterUiState> =
        combine(client.license.state, client.account.session, local) { lic, s, (busy, msg) ->
                AccountCenterUiState(lic, s, busy, msg)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                AccountCenterUiState(client.license.state.value, client.account.session.value),
            )

    fun logout() {
        if (local.value.first) return
        viewModelScope.launch {
            local.update { true to it.second }
            coreCatching { client.account.logout() }
                .onFailure { e ->
                    val msg = messageOf(e)
                    local.update { it.first to msg }
                }
            local.update { false to it.second }
        }
    }

    fun messageShown() = local.update { it.first to null }
}

@Composable
fun AccountCenterScreen(
    vm: AccountCenterViewModel,
    onBack: () -> Unit,
    onOpenLicense: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenBackup: () -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    PageScaffold(
        stringResource(R.string.account_center_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            item(key = "license", contentType = "hero") {
                LicenseHero(state.license, busy = false, compact = true, onClick = onOpenLicense)
            }
            item(key = "account", contentType = "card") {
                val s = state.session
                GroupCard(title = stringResource(R.string.account_center_account)) {
                    if (s != null) {
                        ListRow(
                            title = s.account,
                            subtitle =
                                s.expiresAt?.let {
                                    stringResource(R.string.account_expires) +
                                        " " +
                                        rememberDateTime(it)
                                } ?: stringResource(R.string.account_signed_in),
                            leadingIcon = AStopIcons.user.outline,
                            iconTint = TileColors.Blue,
                        )
                        CardBody {
                            CardActions {
                                SecondaryButton(
                                    stringResource(R.string.account_logout),
                                    vm::logout,
                                    enabled = !state.busy,
                                )
                            }
                        }
                    } else {
                        ListRow(
                            title = stringResource(R.string.account_login_register),
                            subtitle = stringResource(R.string.account_login_register_hint),
                            leadingIcon = AStopIcons.login.outline,
                            iconTint = TileColors.Blue,
                            showChevron = true,
                            onClick = onOpenAccount,
                        )
                    }
                }
            }
            item(key = "backup", contentType = "card") {
                GroupCard(title = stringResource(R.string.settings_backup)) {
                    // 云备份与本地导出 / 导入是同一页的两个分区
                    ListRow(
                        title = stringResource(R.string.account_center_backup_row),
                        leadingIcon = AStopIcons.cloudUpload.outline,
                        iconTint = TileColors.Green,
                        showChevron = true,
                        onClick = onOpenBackup,
                    )
                }
            }
        }
    }
}
