package com.zeaolv.astop.ui.onboarding

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopTextField
import com.zeaolv.astop.designsystem.components.AppStatusKind
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SelectionItem
import com.zeaolv.astop.designsystem.components.color
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.BackgroundType
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.LocalAppearance
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.ThemeMode
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.sdk.ActivationResult
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.account.LicenseHero
import com.zeaolv.astop.ui.common.BrandArt
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.CheckRow
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.pageSideInsets
import com.zeaolv.astop.ui.common.rememberDateTime
import com.zeaolv.astop.ui.license.LicenseViewModel
import com.zeaolv.astop.ui.license.PurchaseDialog
import com.zeaolv.astop.ui.license.rejectText
import com.zeaolv.astop.ui.settings.AppearanceViewModel
import kotlinx.coroutines.delay

private const val GREETING_INTERVAL_MS = 2_000L

/** 页滚动容器，统一页边距与卡片间距。 */
@Composable
internal fun PageColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(pageSideInsets())
            .padding(horizontal = Spacing.PageHorizontal, vertical = Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.CardGap),
        content = content,
    )
}

@Composable
internal fun PageHeading(title: String, intro: String) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = Spacing.Xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Text(
            title,
            style = AStopTheme.typography.headline,
            color = AStopTheme.colors.onSurface,
        )
        Text(
            intro,
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurfaceVariant,
        )
    }
}

/** 文字不截断（隐私说明必须读得全）。 */
@Composable
internal fun InfoLine(icon: ImageVector, tint: Color, title: String, body: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        verticalAlignment = Alignment.Top,
    ) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = AStopTheme.typography.titleSmall,
                color = AStopTheme.colors.onSurface,
            )
            Text(
                body,
                style = AStopTheme.typography.bodySmall,
                color = AStopTheme.colors.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- 1 欢迎

/** 底图由外层的 [com.zeaolv.astop.ui.common.BrandBackdrop] 铺满整屏。 */
@Composable
internal fun WelcomePage() {
    val greetings =
        listOf(
            stringResource(R.string.onboarding_greeting_zh),
            stringResource(R.string.onboarding_greeting_en),
            stringResource(R.string.onboarding_greeting_ja),
            stringResource(R.string.onboarding_greeting_ko),
            stringResource(R.string.onboarding_greeting_tw),
        )
    val reduced = AStopTheme.motion.reduced
    var index by remember { mutableIntStateOf(0) }
    // 减弱动效时保持静态，不轮播
    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        while (true) {
            delay(GREETING_INTERVAL_MS)
            index = (index + 1) % greetings.size
        }
    }
    val sides = pageSideInsets()
    // 底图是深色插画，文字固定用深色主题的配色
    AStopTheme(LocalAppearance.current.copy(themeMode = ThemeMode.Dark)) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            BrandArt(contentDescription = null, Modifier.fillMaxWidth().weight(1f))
            Row(
                modifier = Modifier.padding(sides),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.app_name),
                    style = AStopTheme.typography.headline,
                    color = AStopTheme.colors.onBackground,
                )
                Crossfade(
                    targetState = index,
                    animationSpec = if (reduced) tween(0) else tween(600),
                    label = "greeting",
                ) { i ->
                    Text(
                        greetings[i],
                        style = AStopTheme.typography.headline,
                        color = AStopTheme.colors.primary,
                    )
                }
            }
            Text(
                stringResource(R.string.onboarding_welcome_tagline),
                style = AStopTheme.typography.body,
                color = AStopTheme.colors.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(sides).padding(horizontal = Spacing.Xl),
            )
        }
    }
}

// ---------------------------------------------------------------- 2 隐私与数据

@Composable
internal fun PrivacyPage(
    recordUsage: Boolean,
    onRecordUsage: (Boolean) -> Unit,
    agreed: Boolean,
    onAgreed: (Boolean) -> Unit,
) {
    PageColumn {
        PageHeading(
            stringResource(R.string.onboarding_privacy_title),
            stringResource(R.string.onboarding_privacy_intro),
        )
        GroupCard(title = stringResource(R.string.onboarding_privacy_needs)) {
            InfoLine(
                AStopIcons.lock.outline,
                TileColors.Orange,
                stringResource(R.string.onboarding_privacy_root_title),
                stringResource(R.string.onboarding_privacy_root_body),
            )
            InfoLine(
                AStopIcons.extensions.outline,
                TileColors.Indigo,
                stringResource(R.string.onboarding_privacy_module_title),
                stringResource(R.string.onboarding_privacy_module_body),
            )
            InfoLine(
                AStopIcons.database.outline,
                TileColors.Green,
                stringResource(R.string.onboarding_privacy_local_title),
                stringResource(R.string.onboarding_privacy_local_body),
            )
            InfoLine(
                AStopIcons.shieldCheck.outline,
                TileColors.Blue,
                stringResource(R.string.onboarding_privacy_license_title),
                stringResource(R.string.onboarding_privacy_license_body),
            )
            InfoLine(
                AStopIcons.cloud.outline,
                TileColors.Sky,
                stringResource(R.string.onboarding_privacy_account_title),
                stringResource(R.string.onboarding_privacy_account_body),
            )
        }
        GroupCard(title = stringResource(R.string.onboarding_privacy_choices)) {
            CheckRow(
                title = stringResource(R.string.onboarding_privacy_usage),
                subtitle = stringResource(R.string.setup_usage_hint),
                checked = recordUsage,
                onCheckedChange = onRecordUsage,
            )
            CheckRow(
                title = stringResource(R.string.onboarding_privacy_agree),
                subtitle = stringResource(R.string.onboarding_privacy_agree_hint),
                checked = agreed,
                onCheckedChange = onAgreed,
            )
        }
    }
}

// ---------------------------------------------------------------- 3 状态说明

@Composable
internal fun StatusLegendPage() {
    val colors = AStopTheme.colors
    PageColumn {
        PageHeading(
            stringResource(R.string.onboarding_status_title),
            stringResource(R.string.onboarding_status_intro),
        )
        GroupCard {
            InfoLine(
                AStopIcons.frozen.outline,
                AppStatusKind.Frozen.color(colors),
                stringResource(R.string.status_frozen),
                stringResource(R.string.onboarding_status_frozen_hint),
            )
            InfoLine(
                AStopIcons.timer.outline,
                AppStatusKind.Countdown.color(colors),
                stringResource(R.string.status_countdown),
                stringResource(R.string.onboarding_status_countdown_hint),
            )
            InfoLine(
                AStopIcons.eye.outline,
                AppStatusKind.Observing.color(colors),
                stringResource(R.string.status_observing),
                stringResource(R.string.onboarding_status_observing_hint),
            )
            InfoLine(
                AStopIcons.play.outline,
                AppStatusKind.Foreground.color(colors),
                stringResource(R.string.status_foreground),
                stringResource(R.string.onboarding_status_foreground_hint),
            )
            InfoLine(
                AStopIcons.shieldCheck.outline,
                colors.success,
                stringResource(R.string.onboarding_status_exempt_title),
                stringResource(R.string.onboarding_status_exempt_hint),
            )
            InfoLine(
                AStopIcons.pause.outline,
                colors.warning,
                stringResource(R.string.onboarding_status_paused_title),
                stringResource(R.string.onboarding_status_paused_hint),
            )
        }
    }
}

// ---------------------------------------------------------------- 4 外观

@Composable
internal fun AppearancePage() {
    val vm = appViewModel { AppearanceViewModel(it.appearance) }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val a = prefs.appearance
    PageColumn {
        PageHeading(
            stringResource(R.string.onboarding_appearance_title),
            stringResource(R.string.onboarding_appearance_intro),
        )
        if (prefs.probeDowngraded && a.cardStyle != CardStyle.LiquidGlass) {
            NoticeCard(stringResource(R.string.onboarding_appearance_probe_hint))
        }
        GroupCard(title = stringResource(R.string.appearance_card_style)) {
            CardBody {
                listOf(
                        CardStyle.LiquidGlass to R.string.card_liquid_glass,
                        CardStyle.Glass to R.string.card_glass,
                        CardStyle.Material to R.string.card_material,
                    )
                    .forEach { (style, label) ->
                        SelectionItem(
                            title = stringResource(label),
                            selected = a.cardStyle == style,
                            onClick = { vm.setCardStyle(style) },
                        )
                    }
            }
        }
        GroupCard(title = stringResource(R.string.appearance_background)) {
            CardBody {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    SelectionItem(
                        title = stringResource(R.string.bg_ambient),
                        selected = a.background == BackgroundType.Ambient,
                        onClick = vm::setBackgroundAmbient,
                        modifier = Modifier.weight(1f),
                        leading = {
                            IconTile(
                                AStopIcons.palette.outline,
                                TileColors.Purple,
                                size = 32.dp,
                                iconSize = 18.dp,
                            )
                        },
                    )
                    SelectionItem(
                        title = stringResource(R.string.bg_solid),
                        selected = a.background == BackgroundType.Solid,
                        onClick = vm::setBackgroundSolid,
                        modifier = Modifier.weight(1f),
                        leading = {
                            IconTile(
                                AStopIcons.themeMode.outline,
                                TileColors.Gray,
                                size = 32.dp,
                                iconSize = 18.dp,
                            )
                        },
                    )
                }
                Text(
                    stringResource(R.string.onboarding_appearance_later_hint),
                    style = AStopTheme.typography.bodySmall,
                    color = AStopTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 6 授权

@Composable
internal fun LicensePage() {
    // 到这一页才创建：此时守护进程通常已就绪，才读得到购买信息
    val vm = appViewModel { LicenseViewModel(it.client, it.bus) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val lic = state.license
    var purchaseOpen by remember { mutableStateOf(false) }
    val purchaseAnchor = rememberLiquidMorphAnchor()
    PageColumn {
        PageHeading(
            stringResource(R.string.onboarding_license_title),
            stringResource(
                if (lic.authorized) R.string.onboarding_license_authorized_hint
                else R.string.onboarding_license_intro
            ),
        )
        LicenseHero(lic, state.busy, compact = true)
        if (!lic.authorized) {
            GroupCard(title = stringResource(R.string.license_activate)) {
                AStopTextField(
                    value = state.input,
                    onValueChange = { vm.setInput(it.filterNot(Char::isWhitespace)) },
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
                    label = stringResource(R.string.license_input_label),
                    supportingText = stringResource(R.string.license_input_hint),
                    enabled = !state.busy,
                )
                CardBody {
                    CardActions {
                        SecondaryButton(
                            stringResource(R.string.license_trial_action),
                            vm::startTrial,
                            enabled = !state.busy,
                        )
                        SecondaryButton(
                            stringResource(R.string.license_buy),
                            { purchaseOpen = true },
                            Modifier.liquidMorphAnchor(purchaseAnchor, isCircular = true),
                        )
                        PrimaryButton(
                            stringResource(R.string.license_activate_action),
                            vm::activate,
                            enabled = state.input.isNotBlank() && !state.busy,
                        )
                    }
                }
            }
        }
        state.outcome?.let { OutcomeNotice(it) }
    }
    if (purchaseOpen) {
        PurchaseDialog(
            purchase = state.purchase,
            anchor = purchaseAnchor,
            onDismiss = { purchaseOpen = false },
        )
    }
}

/** 激活结果只给一句话；需进一步操作的分支（转移、副设备）留到设置里。 */
@Composable
private fun OutcomeNotice(result: ActivationResult) {
    val c = AStopTheme.colors
    when (result) {
        ActivationResult.Success ->
            NoticeCard(
                stringResource(R.string.outcome_success),
                icon = AStopIcons.checkCircle.outline,
                tint = c.success,
            )
        ActivationResult.NeedIdentityConfirmation ->
            NoticeCard(stringResource(R.string.outcome_need_identity), tint = c.info)
        is ActivationResult.PrimaryElsewhere ->
            NoticeCard(stringResource(R.string.onboarding_license_elsewhere), tint = c.info)
        is ActivationResult.TransferCooldown ->
            NoticeCard(
                stringResource(R.string.outcome_cooldown, rememberDateTime(result.nextAt)),
                icon = AStopIcons.clock.outline,
                tint = c.warning,
            )
        is ActivationResult.OrderPending ->
            NoticeCard(
                stringResource(
                    R.string.outcome_pending,
                    result.orderId,
                    rememberDateTime(result.retryAt),
                ),
                icon = AStopIcons.clock.outline,
                tint = c.warning,
            )
        is ActivationResult.Rejected ->
            NoticeCard(
                rejectText(result),
                icon = AStopIcons.error.outline,
                tint = c.danger,
            )
        ActivationResult.NetworkError ->
            NoticeCard(
                stringResource(R.string.outcome_network_error),
                icon = AStopIcons.wifi.outline,
                tint = c.warning,
            )
    }
}

// ---------------------------------------------------------------- 7 完成

@Composable
internal fun FinishPage(setup: SetupState, recordUsage: Boolean, licensed: Boolean) {
    val colors = AStopTheme.colors
    val envText =
        when (setup) {
            SetupState.READY -> R.string.onboarding_finish_env_ready
            SetupState.DEGRADED -> R.string.onboarding_finish_env_degraded
            else ->
                if (OnboardingRules.envNext(setup) == EnvNext.Later)
                    R.string.onboarding_finish_env_later
                else R.string.onboarding_finish_env_blocked
        }
    PageColumn {
        PageHeading(
            stringResource(R.string.onboarding_finish_title),
            stringResource(R.string.onboarding_finish_intro),
        )
        GroupCard {
            InfoLine(
                if (setup == SetupState.READY) AStopIcons.checkCircle.outline
                else AStopIcons.warning.outline,
                if (setup == SetupState.READY) colors.success else colors.warning,
                stringResource(R.string.onboarding_finish_env),
                stringResource(envText),
            )
            InfoLine(
                AStopIcons.key.outline,
                if (licensed) colors.success else colors.onSurfaceVariant,
                stringResource(R.string.onboarding_finish_license),
                if (licensed) stringResource(R.string.license_active)
                else stringResource(R.string.onboarding_finish_license_none),
            )
            InfoLine(
                AStopIcons.chart.outline,
                TileColors.Indigo,
                stringResource(R.string.onboarding_finish_usage),
                stringResource(
                    if (recordUsage) R.string.onboarding_finish_usage_on
                    else R.string.onboarding_finish_usage_off
                ),
            )
        }
    }
}
