package com.zeaolv.astop.ui.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.BuildConfig
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.AStopCore
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold

private const val URL_DOCS = "https://app.zeaolv.top/astop/"
internal const val URL_CHANGELOG = "https://app.zeaolv.top/astop/changelog"
private const val URL_FEEDBACK = "https://github.com/zeaolv/zeaolv.github.io/issues"
private const val URL_DEVELOPER = "https://github.com/zeaolv"
private const val DEVELOPER_NAME = "zeaolv"

/** 关于页展示的版本信息。 */
internal data class AboutVersions(
    val app: String,
    val code: Int,
    val core: String,
    val android: String,
)

@Composable
fun AboutScreen(onBack: () -> Unit, onOpenUpdates: () -> Unit, onOpenLicenses: () -> Unit) {
    val release =
        stringResource(R.string.home_android_value, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)
    AboutContent(
        versions =
            AboutVersions(
                app = BuildConfig.VERSION_NAME,
                code = BuildConfig.VERSION_CODE,
                core = AStopCore.VERSION,
                android = "Android $release",
            ),
        onBack = onBack,
        onOpenUpdates = onOpenUpdates,
        onOpenLicenses = onOpenLicenses,
    )
}

@Composable
internal fun AboutContent(
    versions: AboutVersions,
    onBack: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val openFailed = stringResource(R.string.about_open_failed)
    val open: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }
            .onFailure { Toast.makeText(context, openFailed, Toast.LENGTH_SHORT).show() }
    }
    PageScaffold(stringResource(R.string.settings_about), onBack = onBack) { padding ->
        PageList(padding, cardGap = Spacing.CardGap) {
            item(key = "hero", contentType = "hero") { Hero(open) }
            item(key = "version", contentType = "card") { VersionCard(versions, onOpenUpdates) }
            item(key = "developer", contentType = "card") { DeveloperSection(open) }
            item(key = "other", contentType = "card") { OtherSection(open, onOpenLicenses) }
        }
    }
}

/** 页头：直接排在页面背景上的图标、名称、鸣谢与链接按钮。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(open: (String) -> Unit) {
    val colors = AStopTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Image(
            painter = painterResource(R.drawable.astop_brand_icon),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(112.dp),
        )
        Text(
            stringResource(R.string.app_name),
            style = AStopTheme.typography.headline.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
        )
        Text(
            stringResource(R.string.about_thanks),
            style = AStopTheme.typography.label,
            color = colors.warning,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            LinkPill(stringResource(R.string.about_docs), AStopIcons.file.outline) {
                open(URL_DOCS)
            }
            LinkPill(stringResource(R.string.about_feedback), AStopIcons.mail.outline) {
                open(URL_FEEDBACK)
            }
        }
    }
}

/** 胶囊链接按钮：视觉高 40 dp，触控区 48 dp。 */
@Composable
private fun LinkPill(text: String, icon: ImageVector, onClick: () -> Unit) {
    val colors = AStopTheme.colors
    Box(
        modifier = Modifier.heightIn(min = Sizes.MinTouch).pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.height(40.dp)
                    .clip(Radii.full)
                    .background(colors.primary.copy(alpha = 0.12f))
                    .padding(horizontal = Spacing.Lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = colors.onSurface,
                modifier = Modifier.size(Sizes.IconSmall),
            )
            Text(text, style = AStopTheme.typography.bodySmall, color = colors.onSurface)
        }
    }
}

@Composable
private fun VersionCard(versions: AboutVersions, onOpenUpdates: () -> Unit) {
    val colors = AStopTheme.colors
    AStopCard(
        modifier = Modifier.fillMaxWidth(),
        shape = Radii.hero,
        contentPadding = PaddingValues(Spacing.Lg),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                Text(
                    stringResource(R.string.about_current_version),
                    style = AStopTheme.typography.label,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    "${versions.app} (${versions.code})",
                    style = AStopTheme.typography.title.tnum(),
                    color = colors.onSurface,
                )
                Text(
                    "core-sdk ${versions.core} · ${versions.android}",
                    style = AStopTheme.typography.label,
                    color = colors.onSurfaceVariant,
                )
            }
            Box(
                modifier =
                    Modifier.size(Sizes.MinTouch)
                        .pressable(onClick = onOpenUpdates)
                        .clip(Radii.medium)
                        .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    AStopIcons.update.outline,
                    contentDescription = stringResource(R.string.updates_check),
                    tint = colors.onPrimary,
                    modifier = Modifier.size(Sizes.IconLarge),
                )
            }
        }
    }
}

@Composable
private fun DeveloperSection(open: (String) -> Unit) {
    val colors = AStopTheme.colors
    Column {
        SectionLabel(stringResource(R.string.about_developer))
        AStopCard(
            modifier = Modifier.fillMaxWidth(),
            shape = Radii.hero,
            contentPadding = PaddingValues(Spacing.Md),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                Box(
                    modifier =
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        DEVELOPER_NAME.take(1).uppercase(),
                        style = AStopTheme.typography.title,
                        color = colors.primary,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        DEVELOPER_NAME,
                        style = AStopTheme.typography.titleSmall,
                        color = colors.onSurface,
                    )
                    Text(
                        stringResource(R.string.about_developer),
                        style = AStopTheme.typography.label,
                        color = colors.onSurfaceVariant,
                    )
                }
                AStopIconButton(
                    AStopIcons.externalLink.outline,
                    "GitHub",
                    { open(URL_DEVELOPER) },
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OtherSection(open: (String) -> Unit, onOpenLicenses: () -> Unit) {
    val padding = PaddingValues(vertical = Spacing.Xs)
    Column {
        SectionLabel(stringResource(R.string.about_other))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AStopCard(
                modifier = Modifier.fillMaxWidth(),
                shape = Radii.segmentTop,
                contentPadding = padding,
            ) {
                ListRow(
                    title = stringResource(R.string.about_changelog),
                    subtitle = stringResource(R.string.about_changelog_subtitle),
                    leadingIcon = AStopIcons.history.outline,
                    iconTint = TileColors.Purple,
                    showChevron = true,
                    onClick = { open(URL_CHANGELOG) },
                )
            }
            AStopCard(
                modifier = Modifier.fillMaxWidth(),
                shape = Radii.segmentBottom,
                contentPadding = padding,
            ) {
                ListRow(
                    title = stringResource(R.string.about_open_source),
                    subtitle = stringResource(R.string.about_open_source_subtitle),
                    leadingIcon = AStopIcons.file.outline,
                    iconTint = TileColors.Blue,
                    showChevron = true,
                    onClick = onOpenLicenses,
                )
            }
        }
    }
}
