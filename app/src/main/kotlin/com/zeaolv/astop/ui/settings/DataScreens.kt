package com.zeaolv.astop.ui.settings

import android.graphics.RuntimeShader
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.BuildConfig
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.CollapsibleSection
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.MarkdownText
import com.zeaolv.astop.designsystem.components.SearchField
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.interaction.touchOutset
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.UsageCategories
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.CheckRow
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ClampedCard
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.EmptyHint
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.NoticeCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.formatBytes
import com.zeaolv.astop.ui.common.rememberAmbientSeconds
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// 使用数据

private val RETENTION_CHOICES = listOf(7, 14, 30, 90, 180, 365, 730)

@Composable
fun UsageSettingsScreen(vm: UsageSettingsViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val s = state.settings
    var confirmDelete by remember { mutableStateOf(false) }
    var hashPackages by remember { mutableStateOf(true) }
    val exporter =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { uri ->
            if (uri != null) vm.export(uri, hashPackages)
        }
    PageScaffold(
        stringResource(R.string.settings_usage),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        PageList(padding) {
            item(key = "card-1", contentType = "card") {
                NoticeCard(stringResource(R.string.usage_privacy_note))
            }
            if (state.clamped.isNotEmpty())
                item(key = "card-2", contentType = "card") {
                    ClampedCard(state.clamped, vm::dismissClamped)
                }
            item(key = "card-3", contentType = "card") {
                GroupCard {
                    SwitchRow(
                        stringResource(R.string.usage_enabled),
                        s.enabled,
                        vm::setEnabled,
                        help = stringResource(R.string.usage_enabled_hint),
                        leadingIcon = AStopIcons.chart.outline,
                        iconTint = TileColors.Orange,
                    )
                }
            }
            item(key = "card-4", contentType = "card") {
                val c = s.categories
                GroupCard(title = stringResource(R.string.usage_categories)) {
                    fun cat(
                        label: Int,
                        value: Boolean,
                        change: (UsageCategories) -> UsageCategories,
                    ) = Triple(label, value, change)
                    listOf(
                            cat(R.string.usage_cat_session, c.appSession) {
                                it.copy(appSession = !c.appSession)
                            },
                            cat(R.string.usage_cat_screen, c.screen) {
                                it.copy(screen = !c.screen)
                            },
                            cat(R.string.usage_cat_power, c.power) { it.copy(power = !c.power) },
                            cat(R.string.usage_cat_network, c.network) {
                                it.copy(network = !c.network)
                            },
                            cat(R.string.usage_cat_notification, c.notification) {
                                it.copy(notification = !c.notification)
                            },
                            cat(R.string.usage_cat_launch, c.appLaunch) {
                                it.copy(appLaunch = !c.appLaunch)
                            },
                            cat(R.string.usage_cat_media, c.media) { it.copy(media = !c.media) },
                            cat(R.string.usage_cat_freeze, c.freeze) {
                                it.copy(freeze = !c.freeze)
                            },
                            cat(R.string.usage_cat_wake_blocked, c.wakeBlocked) {
                                it.copy(wakeBlocked = !c.wakeBlocked)
                            },
                        )
                        .forEach { (label, value, change) ->
                            SwitchRow(
                                stringResource(label),
                                value,
                                { vm.setCategories(change(c)) },
                                enabled = s.enabled,
                            )
                        }
                }
            }
            item(key = "card-5", contentType = "card") {
                val r = s.retention
                GroupCard(title = stringResource(R.string.usage_retention)) {
                    retentionRow(R.string.usage_retention_event, r.eventDays) {
                        vm.setRetention(r.copy(eventDays = it))
                    }
                    retentionRow(R.string.usage_retention_session, r.sessionDays) {
                        vm.setRetention(r.copy(sessionDays = it))
                    }
                    retentionRow(R.string.usage_retention_daily, r.dailyDays) {
                        vm.setRetention(r.copy(dailyDays = it))
                    }
                }
            }
            item(key = "card-6", contentType = "card") {
                GroupCard(title = stringResource(R.string.usage_data)) {
                    CheckRow(
                        stringResource(R.string.usage_export_hash),
                        hashPackages,
                        { hashPackages = it },
                    )
                    CardBody {
                        CardActions {
                            DangerButton(
                                stringResource(R.string.usage_delete),
                                { confirmDelete = true },
                                enabled = !state.busy,
                            )
                            SecondaryButton(
                                stringResource(R.string.usage_export),
                                { exporter.launch("astop-usage.zip") },
                                enabled = !state.busy,
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.usage_delete_title),
            text = stringResource(R.string.usage_delete_text),
            confirmText = stringResource(R.string.action_delete),
            danger = true,
            onConfirm = {
                confirmDelete = false
                vm.deleteAll()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun retentionRow(label: Int, days: Int, onChange: (Int) -> Unit) {
    val choices = (RETENTION_CHOICES + days).distinct().sorted()
    ChoiceRow(
        title = stringResource(label),
        value = days,
        options = choices.map { it to pluralStringResource(R.plurals.days_count, it, it) },
        onSelect = onChange,
    )
}

// 检查更新（AGSL 流体 Hero 卡 + 状态行 + 轻量 Markdown 更新日志 + 一体化下载按钮）

private val CHECK_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private const val UPDATE_HERO_AGSL =
    """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float4 uColorA;
    uniform float4 uColorB;
    uniform float4 uColorC;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(iResolution, float2(1.0));
        float t = iTime * 0.42;
        float w1 = sin(uv.x * 3.1 + t + cos(uv.y * 2.4 - t * 0.7)) * 0.5 + 0.5;
        float w2 = cos(uv.y * 3.4 - t * 0.85 + sin(uv.x * 2.6 + t * 0.5)) * 0.5 + 0.5;
        float glow = smoothstep(0.95, 0.15, length(uv - float2(0.76 + 0.08 * sin(t), 0.28 + 0.08 * cos(t))));
        float4 base = mix(uColorA, uColorB, clamp(w1 * 0.65 + w2 * 0.35, 0.0, 1.0));
        float4 col = mix(base, uColorC, clamp(glow * 0.55 + w2 * 0.25, 0.0, 1.0));
        return half4(col.rgb, 1.0);
    }
    """

@Composable
fun UpdatesScreen(vm: UpdatesViewModel, onBack: () -> Unit, onOpenExtensions: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val info = state.info
    var changelogExpanded by remember(info?.available) { mutableStateOf(info?.available == true) }

    LaunchedEffect(state.official) {
        if (state.official && !state.checking) {
            vm.check(manual = false)
        }
    }

    PageScaffold(
        title = stringResource(R.string.settings_updates),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = vm::messageShown,
    ) { padding ->
        CompositionLocalProvider(LocalCardDensity provides CardDensity.Compact) {
            PageList(padding, cardGap = Spacing.CardGap) {
                item(key = "version", contentType = "hero") { UpdateVersionCard(state) }
                if (state.official) {
                    if (info?.daemonUpdatePending == true) {
                        item(key = "daemon-pending", contentType = "notice") {
                            NoticeCard(
                                text = stringResource(R.string.updates_daemon_pending_hint),
                                icon = AStopIcons.update.outline,
                                tint = AStopTheme.colors.warning,
                                actionText = stringResource(R.string.updates_daemon_now),
                                onAction = vm::applyDaemonUpdate,
                            )
                        }
                    }
                    val notes = info?.releaseNotes?.takeIf { it.isNotBlank() }
                    if (notes != null) {
                        item(key = "changelog", contentType = "card") {
                            AStopCard(Modifier.fillMaxWidth()) {
                                CollapsibleSection(
                                    title = stringResource(R.string.updates_changelog_title),
                                    subtitle = info.latestVersion,
                                    expanded = changelogExpanded,
                                    onToggle = { changelogExpanded = !changelogExpanded },
                                ) {
                                    MarkdownText(notes, Modifier.padding(top = Spacing.Sm))
                                    TextButton(
                                        stringResource(R.string.about_changelog_subtitle),
                                        {
                                            runCatching { uriHandler.openUri(URL_CHANGELOG) }
                                        },
                                        Modifier.align(Alignment.CenterHorizontally),
                                        icon = AStopIcons.externalLink.outline,
                                        compact = true,
                                    )
                                }
                            }
                        }
                    }
                    item(key = "action", contentType = "action") {
                        DownloadProgressButton(
                            state = state,
                            onCheck = { vm.check() },
                            onDownload = vm::download,
                            onInstall = vm::install,
                        )
                    }
                } else {
                    item(key = "third-party", contentType = "notice") {
                        NoticeCard(
                            text = stringResource(R.string.updates_third_party),
                            icon = AStopIcons.info.outline,
                        )
                    }
                }
                if (state.extensionsWaiting.isNotEmpty()) {
                    item(key = "extensions", contentType = "card") {
                        GroupCard(title = stringResource(R.string.updates_extensions)) {
                            state.extensionsWaiting.forEach { ext ->
                                ListRow(
                                    stringResource(
                                        com.zeaolv.astop.ui.apps.extensionNameRes(ext.id)
                                    ),
                                    subtitle = stringResource(R.string.ext_waiting_update_hint),
                                    showChevron = true,
                                    onClick = onOpenExtensions,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val HERO_SUCCESS = Color(0xFF6DD58C)
private val HERO_WARNING = Color(0xFFFFB74D)

/** 更新状态的圆点颜色与文字；始终画在深色渐变上，不随主题变色。 */
@Composable
private fun updateStatus(state: UpdatesState): Pair<Color, String> {
    val info = state.info
    return when {
        !state.official -> Color.White to stringResource(R.string.updates_status_unofficial)
        state.checking -> Color.White to stringResource(R.string.updates_checking)
        state.checkFailed -> HERO_WARNING to stringResource(R.string.updates_check_failed)
        info?.available == true -> Color.White to stringResource(R.string.updates_badge_new)
        info?.daemonUpdatePending == true || state.probeOutdated == true ->
            HERO_WARNING to stringResource(R.string.updates_status_daemon_pending)
        info != null -> HERO_SUCCESS to stringResource(R.string.updates_latest)
        else -> Color.White to stringResource(R.string.updates_not_checked)
    }
}

/**
 * 版本卡：图标右侧三行，依次为应用与机型、更新状态与新版本、当前版本与检查时间，补充信息用小字写在括号里。
 *
 * 背景为流体渐变：API 33+ 运行 AGSL 着色器，API 31/32 回退柔光渐变。
 */
@Composable
private fun UpdateVersionCard(state: UpdatesState) {
    val context = LocalContext.current
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val info = state.info
    val hasUpdate = info?.available == true
    val (dotColor, statusText) = updateStatus(state)
    val seconds =
        rememberAmbientSeconds(enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)

    val colorA =
        when {
            hasUpdate -> Color(0xFF1A56DB)
            colors.isDark -> Color(0xFF14243A)
            else -> Color(0xFF3B82F6)
        }
    val colorB =
        when {
            hasUpdate -> Color(0xFF0EA5E9)
            colors.isDark -> Color(0xFF1D3B5C)
            else -> Color(0xFF60A5FA)
        }
    val colorC =
        when {
            hasUpdate -> Color(0xFF7DD3FC)
            colors.isDark -> Color(0xFF38BDF8)
            else -> Color(0xFFA5F3FC)
        }

    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(UPDATE_HERO_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val fallbackBrush =
        remember(colorA, colorB, colorC) {
            Brush.linearGradient(listOf(colorA, colorB, colorC))
        }

    AStopCard(
        Modifier.fillMaxWidth(),
        shape = Radii.hero,
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .drawBehind {
                        if (
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                runtimeShader != null
                        ) {
                            runtimeShader.setFloatUniform("iResolution", size.width, size.height)
                            runtimeShader.setFloatUniform("iTime", seconds.floatValue)
                            runtimeShader.setFloatUniform(
                                "uColorA",
                                colorA.red,
                                colorA.green,
                                colorA.blue,
                                1f,
                            )
                            runtimeShader.setFloatUniform(
                                "uColorB",
                                colorB.red,
                                colorB.green,
                                colorB.blue,
                                1f,
                            )
                            runtimeShader.setFloatUniform(
                                "uColorC",
                                colorC.red,
                                colorC.green,
                                colorC.blue,
                                1f,
                            )
                            drawRect(ShaderBrush(runtimeShader))
                        } else {
                            drawRect(fallbackBrush)
                        }
                        // 底部轻暗角，确保白色文字在任意帧都具备高对比度
                        drawRect(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.53f),
                                    Color.Black.copy(alpha = 0.35f),
                                )
                            )
                        )
                    }
                    .padding(Spacing.Lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            Image(
                painter = painterResource(R.drawable.astop_brand_icon),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(48.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                VersionLine(
                    stringResource(R.string.app_name),
                    "${Build.MANUFACTURER} ${Build.MODEL}",
                    typography.title.copy(fontWeight = FontWeight.SemiBold),
                )
                // 圆点与第一行文字居中对齐，括号部分换行时不跟着下移
                val textCenter =
                    with(LocalDensity.current) { typography.titleSmall.fontSize.toPx() * 0.36f }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier.alignBy { it.measuredHeight / 2 + textCenter.roundToInt() }
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    VersionLine(
                        statusText,
                        info
                            ?.takeIf { hasUpdate }
                            ?.let {
                                listOfNotNull(
                                        it.latestVersion,
                                        it.sizeBytes?.let { bytes -> formatBytes(context, bytes) },
                                    )
                                    .joinToString(" - ")
                            },
                        typography.titleSmall,
                        Modifier.alignByBaseline(),
                    )
                }
                VersionLine(
                    stringResource(R.string.updates_current_compare, BuildConfig.VERSION_NAME),
                    state.lastCheckedAt?.let {
                        val time = CHECK_TIME_FMT.format(it.atZone(ZoneId.systemDefault()))
                        stringResource(R.string.updates_last_checked, time)
                    },
                    typography.bodySmall,
                )
            }
        }
    }
}

/** 一行主文字，后接括号里的小字；放不下时括号部分整体换到下一行。 */
@Composable
private fun VersionLine(
    text: String,
    detail: String?,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
        Text(text, Modifier.alignByBaseline(), color = Color.White, style = style.tnum())
        if (detail != null) {
            Text(
                "($detail)",
                Modifier.alignByBaseline(),
                color = Color.White.copy(alpha = 0.85f),
                style = AStopTheme.typography.label.tnum(),
            )
        }
    }
}

/** 一体化进度胶囊按钮：支持检查更新 / 下载更新 / 下载中内嵌进度条 / 安装更新。 */
@Composable
private fun DownloadProgressButton(
    state: UpdatesState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
) {
    val colors = AStopTheme.colors
    val download = state.download
    val isDownloading = download != null && !state.downloaded
    val progress =
        if (download != null && (download.totalBytes ?: 0L) > 0L) {
            (download.downloadedBytes.toFloat() / download.totalBytes!!.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    val (label, icon, enabled, action) =
        when {
            state.downloaded ->
                Quad(
                    stringResource(R.string.updates_install),
                    AStopIcons.checkCircle.outline,
                    true,
                    onInstall,
                )
            isDownloading ->
                Quad(
                    stringResource(R.string.updates_downloading, (progress * 100f).roundToInt()),
                    AStopIcons.download.outline,
                    false,
                    {},
                )
            !state.checkFailed && state.info?.available == true ->
                Quad(
                    stringResource(R.string.updates_download),
                    AStopIcons.download.outline,
                    !state.checking,
                    onDownload,
                )
            else ->
                Quad(
                    stringResource(
                        if (state.checking) R.string.updates_checking else R.string.updates_check
                    ),
                    AStopIcons.refresh.outline,
                    !state.checking,
                    onCheck,
                )
        }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier.touchOutset(Sizes.ButtonTouchOutset)
                    .pressable(onClick = action, enabled = enabled)
                    .padding(Sizes.ButtonTouchOutset)
                    .sizeIn(minWidth = DOWNLOAD_BUTTON_MIN_WIDTH, minHeight = Sizes.ButtonRegular)
                    .alpha(if (enabled || isDownloading) 1f else 0.55f)
                    .clip(Radii.full)
                    .background(
                        if (isDownloading) colors.primary.copy(alpha = 0.16f) else colors.primary
                    ),
            contentAlignment = Alignment.Center,
        ) {
            DownloadLabel(label, icon, if (isDownloading) colors.primary else colors.onPrimary)
            if (isDownloading) {
                // 已下载的部分填满主色，文字在分界处换成反色
                Box(
                    modifier =
                        Modifier.matchParentSize()
                            .clearAndSetSemantics {}
                            .drawWithContent {
                                clipRect(right = size.width * progress) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                            .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    DownloadLabel(label, icon, colors.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun DownloadLabel(text: String, icon: ImageVector, color: Color) {
    Row(
        modifier = Modifier.padding(horizontal = Spacing.Xl, vertical = Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Icon(icon, contentDescription = null, Modifier.size(Sizes.IconMedium), tint = color)
        Text(
            text = text,
            style = AStopTheme.typography.titleSmall.tnum(),
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private val DOWNLOAD_BUTTON_MIN_WIDTH = 200.dp

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

// 开源许可

/** 结构化第三方许可声明；长协议全文按需查看，不在列表平铺撑高。 */
private data class LicenseNotice(
    val name: String,
    val coordinate: String,
    val author: String,
    val license: String,
    val noteRes: Int? = null,
    val assetPath: String? = null,
)

private val LICENSE_NOTICES =
    listOf(
        LicenseNotice(
            name = "AStop",
            coordinate = "com.zeaolv.astop:app",
            author = "Zeaolv",
            license = "Apache-2.0",
            noteRes = R.string.licenses_app_note,
        ),
        LicenseNotice(
            name = "AStop core-sdk",
            coordinate = "com.zeaolv.astop:core-sdk",
            author = "Zeaolv",
            license = "Proprietary",
            noteRes = R.string.licenses_core_note,
        ),
        LicenseNotice(
            name = "Backdrop & Shapes",
            coordinate = "io.github.kyant0:backdrop / capsule",
            author = "Kyant0",
            license = "Apache-2.0",
            noteRes = R.string.licenses_backdrop_note,
        ),
        LicenseNotice(
            name = "Reicon",
            coordinate = "reicon@1.2.5",
            author = "Reicon Authors",
            license = "MIT",
            noteRes = R.string.licenses_reicon_note,
            assetPath = "licenses/reicon-LICENSE.txt",
        ),
        LicenseNotice(
            name = "AndroidX / Jetpack Compose / Media3",
            coordinate = "androidx.* / androidx.media3:*",
            author = "The Android Open Source Project",
            license = "Apache-2.0",
            noteRes = R.string.licenses_androidx_note,
        ),
        LicenseNotice(
            name = "Kotlin & Coroutines",
            coordinate = "org.jetbrains.kotlin / kotlinx-coroutines",
            author = "JetBrains s.r.o.",
            license = "Apache-2.0",
            noteRes = R.string.licenses_kotlin_note,
        ),
    )

/** 规范化开源许可页：支持关键词搜索、协议类型筛选胶囊与按需弹窗查看完整许可全文。 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = AStopTheme.colors
    var query by remember { mutableStateOf("") }
    var selectedLicense by remember { mutableStateOf<String?>(null) }
    var viewingFullText by remember { mutableStateOf<Pair<String, String>?>(null) }

    val licenseGroups = remember {
        LICENSE_NOTICES.groupBy { it.license }.mapValues { it.value.size }
    }
    val filtered =
        remember(query, selectedLicense) {
            val q = query.trim()
            LICENSE_NOTICES.filter { item ->
                val matchLicense = selectedLicense == null || item.license == selectedLicense
                val matchQuery =
                    q.isEmpty() ||
                        item.name.contains(q, ignoreCase = true) ||
                        item.coordinate.contains(q, ignoreCase = true) ||
                        item.author.contains(q, ignoreCase = true) ||
                        item.license.contains(q, ignoreCase = true)
                matchLicense && matchQuery
            }
        }

    PageScaffold(
        title = stringResource(R.string.about_open_source),
        onBack = onBack,
        actions = {
            StatusBadge(
                text = filtered.size.toString(),
                color = colors.primary,
                size = BadgeSize.Small,
                modifier = Modifier.padding(end = Spacing.Sm),
            )
        },
    ) { padding ->
        PageList(padding, cardGap = Spacing.CardGapCompact) {
            item(key = "controls", contentType = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                    SearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = stringResource(R.string.licenses_search_hint),
                        onClear = { query = "" },
                        clearContentDescription = stringResource(R.string.action_clear),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        LicenseFilterChip(
                            label =
                                "${stringResource(R.string.filter_all)} (${LICENSE_NOTICES.size})",
                            selected = selectedLicense == null,
                            onClick = { selectedLicense = null },
                        )
                        licenseGroups.forEach { (lic, count) ->
                            LicenseFilterChip(
                                label = "$lic ($count)",
                                selected = selectedLicense == lic,
                                onClick = {
                                    selectedLicense = if (selectedLicense == lic) null else lic
                                },
                            )
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    EmptyHint(stringResource(R.string.licenses_empty))
                }
            } else {
                items(filtered, key = { it.name }, contentType = { "notice" }) { item ->
                    val licenseTint =
                        when (item.license) {
                            "Apache-2.0" -> colors.primary
                            "MIT" -> colors.success
                            else -> colors.warning
                        }
                    AStopCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(Spacing.CardPaddingCompactHorizontal),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                            ) {
                                Text(
                                    text = item.name,
                                    style =
                                        AStopTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusBadge(
                                    text = item.license,
                                    color = licenseTint,
                                    size = BadgeSize.Small,
                                )
                            }
                            InsetPanel(
                                contentPadding =
                                    PaddingValues(horizontal = Spacing.Sm, vertical = 6.dp)
                            ) {
                                Text(
                                    text = item.coordinate,
                                    style =
                                        AStopTheme.typography.label.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = stringResource(R.string.licenses_author, item.author),
                                style = AStopTheme.typography.label,
                                color = colors.onSurfaceVariant,
                            )
                            item.noteRes?.let { res ->
                                Text(
                                    text = stringResource(res),
                                    style = AStopTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            if (item.assetPath != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(
                                        text = stringResource(R.string.licenses_view_full),
                                        onClick = {
                                            val text = runCatching {
                                                context.assets
                                                    .open(item.assetPath)
                                                    .bufferedReader()
                                                    .use { it.readText() }
                                            }
                                                .getOrNull()
                                            if (text != null) {
                                                viewingFullText = item.name to text
                                            }
                                        },
                                        compact = true,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    viewingFullText?.let { (libName, fullText) ->
        AStopDialog(
            onDismissRequest = { viewingFullText = null },
            title = libName,
            confirmButton = {
                TextButton(
                    stringResource(R.string.action_dismiss),
                    { viewingFullText = null },
                    compact = true,
                )
            },
            text = {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = fullText,
                        style =
                            AStopTheme.typography.label.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 16.sp,
                            ),
                        color = colors.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

@Composable
private fun LicenseFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = AStopTheme.colors
    val bg =
        if (selected) colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
        else colors.onSurface.copy(alpha = if (colors.isDark) 0.08f else 0.05f)
    val border =
        if (selected) colors.primary.copy(alpha = 0.55f)
        else colors.outlineVariant.copy(alpha = 0.30f)
    Box(
        modifier =
            Modifier.clip(Radii.full)
                .background(bg)
                .border(1.dp, border, Radii.full)
                .pressable(onClick = onClick, pressedScale = 0.96f)
                .padding(horizontal = Spacing.Md, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style =
                AStopTheme.typography.label.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}
