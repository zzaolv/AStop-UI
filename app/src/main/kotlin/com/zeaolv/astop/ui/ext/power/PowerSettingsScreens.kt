package com.zeaolv.astop.ui.ext.power

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.sdk.PowerCalibration
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardActions
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.ChoiceRow
import com.zeaolv.astop.ui.common.ClampedCard
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.DoubleField
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.InfoRow
import com.zeaolv.astop.ui.common.LoadingBox
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold

/** 配置键的取值范围（与扩展的 `config.rs` 一致，超出会被扩展夹取）。 */
private val RETENTION_CHOICES = listOf(7, 14, 30, 60, 90, 180, 365)
private val DAILY_RETENTION_CHOICES = listOf(30, 90, 180, 365, 730)

@Composable
fun PowerSettingsScreen(
    state: PowerSettingsState,
    onBack: () -> Unit,
    onRetention: (Int) -> Unit,
    onDailyRetention: (Int) -> Unit,
    onApplyCalibration: (dualCell: Boolean, voltage: Double, current: Double) -> Unit,
    onRelearn: () -> Unit,
    onMessageDismiss: () -> Unit,
    onClampedDismiss: () -> Unit,
) {
    PageScaffold(
        title = stringResource(R.string.ext_power_settings_title),
        onBack = onBack,
        message = state.message,
        onMessageDismiss = onMessageDismiss,
    ) { padding ->
        PageList(padding) {
            if (state.loading) {
                item(key = "loading", contentType = "loading") { LoadingBox() }
                return@PageList
            }
            if (state.clamped.isNotEmpty())
                item(key = "clamped", contentType = "card") {
                    ClampedCard(state.clamped, onClampedDismiss)
                }
            item(key = "sampling", contentType = "card") {
                val c = state.config
                GroupCard(title = stringResource(R.string.ext_power_settings_sampling)) {
                    ChoiceRow(
                        title = stringResource(R.string.ext_power_set_retention),
                        value = c.retentionDays,
                        options = daysOptions(RETENTION_CHOICES, c.retentionDays),
                        onSelect = onRetention,
                        enabled = !state.busy,
                    )
                    ChoiceRow(
                        title = stringResource(R.string.ext_power_set_daily_retention),
                        value = c.dailyRetentionDays,
                        options = daysOptions(DAILY_RETENTION_CHOICES, c.dailyRetentionDays),
                        onSelect = onDailyRetention,
                        enabled = !state.busy,
                    )
                }
            }
            val cal = state.calibration
            if (cal != null) {
                item(key = "calibration", contentType = "card") {
                    CalibrationCard(cal, state.busy, onApplyCalibration, onRelearn)
                }
            }
        }
    }
}

@Composable
private fun daysOptions(choices: List<Int>, current: Int): List<Pair<Int, String>> =
    (choices + current).distinct().sorted().map {
        it to stringResource(R.string.ext_power_days_value, it)
    }

/** 校准卡片：双电芯开关、乘数输入（0 为自动）、已学习 / 生效乘数、重新学习。 */
@Composable
private fun CalibrationCard(
    cal: PowerCalibration,
    busy: Boolean,
    onApply: (Boolean, Double, Double) -> Unit,
    onRelearn: () -> Unit,
) {
    // 保存成功后 cal 变化，草稿随之重置。
    var dual by remember(cal) { mutableStateOf(cal.dualCell) }
    var voltage by remember(cal) { mutableStateOf(cal.voltageMultiplier) }
    var current by remember(cal) { mutableStateOf(cal.currentMultiplier) }
    var confirmRelearn by remember { mutableStateOf(false) }
    val dirty =
        dual != cal.dualCell || voltage != cal.voltageMultiplier || current != cal.currentMultiplier
    val valid = voltage >= 0 && current >= 0
    GroupCard(title = stringResource(R.string.ext_power_cal_title)) {
        SwitchRow(
            title = stringResource(R.string.ext_power_cal_dual),
            subtitle = stringResource(R.string.ext_power_cal_dual_hint),
            checked = dual,
            onCheckedChange = { dual = it },
            enabled = !busy,
        )
        DoubleField(
            value = voltage,
            onValid = { voltage = it },
            label = stringResource(R.string.ext_power_cal_voltage),
        )
        DoubleField(
            value = current,
            onValid = { current = it },
            label = stringResource(R.string.ext_power_cal_current),
        )
        CardBody {
            BodyText(stringResource(R.string.ext_power_cal_hint))
            CardActions {
                SecondaryButton(
                    text = stringResource(R.string.ext_power_cal_apply),
                    onClick = { onApply(dual, voltage, current) },
                    enabled = dirty && valid && !busy,
                )
            }
        }
        InfoRow(
            stringResource(R.string.ext_power_cal_learned),
            multiplierText(cal.learnedVoltageMultiplier, cal.learnedCurrentMultiplier),
        )
        InfoRow(
            stringResource(R.string.ext_power_cal_effective),
            multiplierText(cal.effectiveVoltageMultiplier, cal.effectiveCurrentMultiplier),
        )
        TextButton(
            stringResource(R.string.ext_power_cal_relearn),
            { confirmRelearn = true },
            enabled = !busy,
        )
    }
    if (confirmRelearn) {
        ConfirmDialog(
            title = stringResource(R.string.ext_power_cal_relearn_title),
            text = stringResource(R.string.ext_power_cal_relearn_text),
            confirmText = stringResource(R.string.ext_power_cal_relearn),
            onConfirm = {
                confirmRelearn = false
                onRelearn()
            },
            onDismiss = { confirmRelearn = false },
        )
    }
}

/** 两个乘数都为 0 表示尚未确定。 */
@Composable
private fun multiplierText(voltage: Double, current: Double): String =
    if (voltage == 0.0 && current == 0.0) stringResource(R.string.ext_power_cal_unset)
    else
        stringResource(
            R.string.ext_power_cal_value,
            formatMultiplier(voltage),
            formatMultiplier(current),
        )
