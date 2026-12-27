package com.zeaolv.astop.ui.license

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.LicenseCredentials
import com.zeaolv.astop.sdk.SecondarySlot
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import kotlin.math.roundToInt

/** 凭证卡：设备指纹与认证凭证（掩码，点按复制完整值）；已授权时带"更换 / 重置授权码"按钮。 */
@Composable
internal fun CredentialsCard(
    credentials: LicenseCredentials?,
    authorized: Boolean,
    busy: Boolean,
    onCopy: (String, String) -> Unit,
    onReset: () -> Unit,
) {
    val fingerprintLabel = stringResource(R.string.license_device_fingerprint)
    val tokenLabel = stringResource(R.string.license_auth_token)
    GroupCard(title = stringResource(R.string.license_credentials)) {
        credentials?.let { c ->
            InfoRow(
                fingerprintLabel,
                maskCredential(c.deviceFingerprint),
                Modifier.clickable { onCopy(fingerprintLabel, c.deviceFingerprint) },
            )
            c.token?.let { token ->
                InfoRow(
                    tokenLabel,
                    maskCredential(token),
                    Modifier.clickable { onCopy(tokenLabel, token) },
                )
            }
        }
        if (authorized) {
            CardBody {
                CardActions {
                    SecondaryButton(
                        stringResource(R.string.license_reset_action),
                        onReset,
                        enabled = !busy,
                    )
                }
            }
        }
    }
}

/** 副设备额度：90dp 环形进度（剩余 / 总计）+ 按天的剩余 / 已用 / 总计 + 未过期设备数。 */
@Composable
internal fun SlotQuotaBlock(slot: SecondarySlot) {
    val quota = slotQuota(slot)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Lg),
        ) {
            QuotaRing(quota.fraction)
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                QuotaLine(R.string.license_quota_remaining, quota.remainingDays)
                QuotaLine(R.string.license_quota_used, quota.usedDays)
                QuotaLine(R.string.license_quota_total, quota.totalDays)
            }
        }
        Text(
            stringResource(
                R.string.license_quota_active_devices,
                slot.activeDeviceCount,
                slot.maxActiveDevices,
            ),
            style = AStopTheme.typography.body,
            color = AStopTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun QuotaLine(label: Int, days: Long) {
    Text(
        stringResource(label, stringResource(R.string.license_quota_days, days)),
        style = AStopTheme.typography.body,
        color = AStopTheme.colors.onSurface,
    )
}

/** 环形进度，中间显示百分比；动画遵守系统"移除动画"。 */
@Composable
private fun QuotaRing(fraction: Float) {
    val colors = AStopTheme.colors
    val animated by
        animateFloatAsState(
            targetValue = fraction,
            animationSpec = tween(if (AStopTheme.motion.reduced) 0 else 800),
            label = "quota-ring",
        )
    val percent = (fraction * 100).roundToInt()
    val description = stringResource(R.string.license_quota_ring_description, percent)
    Box(
        Modifier.size(90.dp).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val track = colors.outlineVariant
        val progress = colors.primary
        Canvas(Modifier.size(90.dp)) {
            val width = 8.dp.toPx()
            val inset = width / 2f
            val arcSize = Size(size.width - width, size.height - width)
            drawArc(
                track,
                0f,
                360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width),
            )
            drawArc(
                progress,
                -90f,
                360f * animated,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width, cap = StrokeCap.Round),
            )
        }
        Text(
            "$percent%",
            style = AStopTheme.typography.titleSmall,
            color = colors.onSurface,
        )
    }
}
