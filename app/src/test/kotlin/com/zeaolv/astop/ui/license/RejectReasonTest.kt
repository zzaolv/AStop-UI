package com.zeaolv.astop.ui.license

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.sdk.ActivationResult
import com.zeaolv.astop.sdk.PendingOrder
import com.zeaolv.astop.sdk.RejectKind
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 订单被驳回时向用户显示原因。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h800dp")
class RejectReasonTest {
    @get:Rule val compose = createComposeRule()

    private fun res(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test
    fun stoppedOrderShowsStatusAndReason() {
        val reason = "订单未通过核对：付款未到账。"
        compose.setContent {
            AStopTheme {
                Column {
                    PendingOrderRow(PendingOrder("2026000001", Instant.EPOCH, null, reason)) {}
                }
            }
        }
        compose.onNodeWithText(res(R.string.license_pending_stopped)).assertIsDisplayed()
        compose.onNodeWithText(reason).assertIsDisplayed()
        compose.onNodeWithText(res(R.string.license_pending_hint)).assertDoesNotExist()
    }

    @Test
    fun waitingOrderShowsNoRejection() {
        compose.setContent {
            AStopTheme {
                Column { PendingOrderRow(PendingOrder("2026000002", Instant.EPOCH, null)) {} }
            }
        }
        compose.onNodeWithText(res(R.string.license_pending_hint)).assertIsDisplayed()
        compose.onNodeWithText(res(R.string.license_pending_stopped)).assertDoesNotExist()
    }

    @Test
    fun rejectTextPrefersServerReasonForRejectedOrders() {
        compose.setContent {
            AStopTheme {
                Column {
                    Text(rejectText(ActivationResult.Rejected(RejectKind.ORDER_REJECTED, "金额不符")))
                    Text(rejectText(ActivationResult.Rejected(RejectKind.ORDER_REJECTED, null)))
                    Text(rejectText(ActivationResult.Rejected(RejectKind.DEVICE_MISMATCH, "原始说明")))
                }
            }
        }
        compose.onNodeWithText("金额不符").assertIsDisplayed()
        compose.onNodeWithText(res(R.string.reject_order_rejected)).assertIsDisplayed()
        compose.onNodeWithText(res(R.string.reject_device_mismatch)).assertIsDisplayed()
        compose.onNodeWithText("原始说明").assertDoesNotExist()
    }
}
