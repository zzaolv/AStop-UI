package com.zeaolv.astop.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopDetailDialog
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.MarkdownText
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.sdk.UpdateInfo
import com.zeaolv.astop.ui.common.formatBytes

/** 新版本提醒：去更新、稍后（点弹窗外相同，只关掉这一次）、不再提醒这个版本；右上角在浏览器里看完整的版本历史。 */
@Composable
internal fun UpdateDialog(
    info: UpdateInfo,
    onUpdate: () -> Unit,
    onIgnore: () -> Unit,
    onDismiss: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val size = info.sizeBytes?.let { formatBytes(LocalContext.current, it) }
    val notes = info.releaseNotes?.takeIf { it.isNotBlank() }
    AStopDetailDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.updates_badge_new),
        subtitle = listOfNotNull(info.latestVersion, size).joinToString(" - "),
        action = {
            AStopIconButton(
                AStopIcons.externalLink.outline,
                stringResource(R.string.about_changelog_subtitle),
                onOpenHistory,
            )
        },
        confirmButton = { PrimaryButton(stringResource(R.string.updates_go), onUpdate) },
        secondaryButtons =
            listOf(
                { TextButton(stringResource(R.string.updates_ignore), onIgnore) },
                { TextButton(stringResource(R.string.updates_later), onDismiss) },
            ),
        content = notes?.let { { MarkdownText(it) } },
    )
}
