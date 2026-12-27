package com.zeaolv.astop.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.Clamped
import com.zeaolv.astop.ui.apps.clampFieldRes

/** 写操作被夹取时逐项提示；用户确认后清除。 */
@Composable
fun ClampedCard(clamped: List<Clamped>, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    GroupCard(modifier, title = stringResource(R.string.clamped_title)) {
        clamped.forEach { c ->
            ListRow(
                title = stringResource(clampFieldRes(c.field)),
                subtitle = stringResource(R.string.clamped_item, c.requested, c.applied),
                leadingIcon = AStopIcons.warning.outline,
            )
        }
        TextButton(
            stringResource(R.string.action_got_it),
            onDismiss,
            Modifier.padding(horizontal = Spacing.Sm),
        )
    }
}
