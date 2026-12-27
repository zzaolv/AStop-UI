package com.zeaolv.astop.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.SelectionTrigger
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.delay

enum class AppScope {
    ALL,
    THIRD_PARTY,
    SYSTEM,
}

/** 关键应用在列表里的透明度（不可配置，点按仍可查看）。 */
internal const val CRITICAL_ALPHA = 0.6f

/** 每秒更新的时钟；[active] 为 false 时不运行。 */
@Composable
fun rememberTicker(clock: Clock, active: Boolean): State<Instant> {
    val state = remember { mutableStateOf(clock.instant()) }
    LaunchedEffect(active, clock) {
        state.value = clock.instant()
        while (active) {
            delay(1_000)
            state.value = clock.instant()
        }
    }
    return state
}

/** 名称 + 关键应用锁图标 + 分身用户角标（userId ≠ 0）。 */
@Composable
internal fun AppTitleLine(
    label: String,
    critical: Boolean,
    userId: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Text(
            text = label,
            style = AStopTheme.typography.titleSmall,
            color = AStopTheme.colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (critical) {
            Icon(
                imageVector = AStopIcons.lock.outline,
                contentDescription = stringResource(R.string.hold_critical),
                tint = AStopTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconSmall),
            )
        }
        if (userId != 0) UserBadge(userId)
    }
}

@Composable
internal fun UserBadge(userId: Int) {
    StatusBadge(
        text = stringResource(R.string.apps_user_badge, userId),
        color = AStopTheme.colors.primary,
        size = BadgeSize.Small,
    )
}

/** 范围下拉：触发胶囊 + 从它流出的液态融球菜单。 */
@Composable
internal fun ScopeMenu(scope: AppScope, onScopeChange: (AppScope) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberLiquidMorphAnchor()
    val options =
        listOf(
            AppScope.THIRD_PARTY to R.string.running_scope_third_party,
            AppScope.SYSTEM to R.string.running_scope_system,
            AppScope.ALL to R.string.running_scope_all,
        )
    Box {
        SelectionTrigger(
            label = stringResource(options.first { it.first == scope }.second),
            onClick = { expanded = true },
            morphAnchor = anchor,
        )
        GlassDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchor = anchor,
        ) {
            options.forEach { (value, label) ->
                GlassDropdownMenuItem(
                    text = stringResource(label),
                    selected = scope == value,
                    onClick = {
                        expanded = false
                        onScopeChange(value)
                    },
                )
            }
        }
    }
}

@Composable
internal fun SectionHeader(title: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = Sizes.MinTouch)
                .pressable(
                    onClick = onToggle,
                    indication = PressIndication.Highlight,
                    shape = Radii.small,
                )
                .padding(horizontal = Spacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Text(
            text = title,
            style = AStopTheme.typography.titleSmall,
            color = AStopTheme.colors.onSurface,
        )
        Text(
            text = count.toString(),
            style = AStopTheme.typography.bodySmall,
            color = AStopTheme.colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector =
                if (collapsed) AStopIcons.chevronRight.outline else AStopIcons.chevronDown.outline,
            contentDescription = null,
            tint = AStopTheme.colors.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconMedium),
        )
    }
}
