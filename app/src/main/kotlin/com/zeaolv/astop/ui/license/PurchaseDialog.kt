package com.zeaolv.astop.ui.license

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.AStopIconButton
import com.zeaolv.astop.designsystem.components.AnchoredDialog
import com.zeaolv.astop.designsystem.components.BadgeSize
import com.zeaolv.astop.designsystem.components.InsetPanel
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.StatusBadge
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.morph.LiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.PurchaseInfo
import com.zeaolv.astop.ui.account.copyCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ALIPAY_BRAND = Color(0xFF1677FF)
private val WECHAT_BRAND = Color(0xFF07C160)
private const val SUPPORT_EMAIL = "zeaolv@gmail.com"
private const val DEFAULT_PRICE = "￥19.9"
private const val DEFAULT_ORIGINAL_PRICE = "￥30"

/**
 * 液态玻璃居中「购买授权」弹窗（支持从触发按钮锚点液态流出）：
 * 1. 套餐定价 Hero 卡（黄金比例居中、等宽现价、删除线原价与永久授权标识）；
 * 2. 支付宝 / 微信支付平滑双通道切换 + 恒定纯白高清收款码底板 + 一键「保存收款码到相册」；
 * 3. 分步骤激活说明 + 一键复制联系邮箱。
 */
@Composable
internal fun PurchaseDialog(
    purchase: PurchaseInfo?,
    onDismiss: () -> Unit,
    anchor: LiquidMorphAnchor? = null,
) {
    val colors = AStopTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedPayment by remember { mutableIntStateOf(0) } // 0 = 支付宝, 1 = 微信支付
    var savingQr by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(2_400L)
            feedback = null
        }
    }

    val priceText = purchase?.price?.takeIf { it.isNotBlank() } ?: DEFAULT_PRICE
    val originalPriceText =
        purchase?.originalPrice?.takeIf { it.isNotBlank() } ?: DEFAULT_ORIGINAL_PRICE

    val savedToast = stringResource(R.string.purchase_qr_saved)
    val saveFailToast = stringResource(R.string.purchase_qr_save_failed)
    val emailCopiedToast = stringResource(R.string.purchase_email_copied)

    AnchoredDialog(
        onDismissRequest = onDismiss,
        anchor = anchor,
        contentPadding = PaddingValues(0.dp),
        minWidth = 300.dp,
        maxWidth = 420.dp,
        maxHeightFraction = 0.86f,
    ) {
        // 顶栏
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(
                        start = Spacing.Lg,
                        end = Spacing.Xs,
                        top = Spacing.Sm,
                        bottom = Spacing.Xs,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                Icon(
                    imageVector = AStopIcons.store.outline,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.purchase_title),
                    style = AStopTheme.typography.title.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
            }
            AStopIconButton(
                icon = AStopIcons.close.outline,
                contentDescription = stringResource(R.string.action_dismiss),
                onClick = onDismiss,
                tint = colors.onSurfaceVariant,
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Spacing.Lg),
            color = colors.outlineVariant.copy(alpha = 0.35f),
        )

        // 可滚动三段主体
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.Lg, vertical = Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            PricingHeroCard(price = priceText, originalPrice = originalPriceText)

            PaymentQrSection(
                selectedPayment = selectedPayment,
                onSelect = { selectedPayment = it },
                saving = savingQr,
                onSaveToGallery = {
                    if (savingQr) return@PaymentQrSection
                    savingQr = true
                    val resId =
                        if (selectedPayment == 0) R.drawable.pay_alipay
                        else R.drawable.pay_wechatpay
                    val fileName =
                        if (selectedPayment == 0) "AStop_Alipay_QR.png"
                        else "AStop_WeChatPay_QR.png"
                    scope.launch {
                        val ok = saveDrawableToGallery(context, resId, fileName)
                        savingQr = false
                        feedback = if (ok) savedToast else saveFailToast
                    }
                },
            )

            ActivationGuideSection(
                onCopyEmail = {
                    if (copyCredential(context, SUPPORT_EMAIL, SUPPORT_EMAIL)) {
                        feedback = emailCopiedToast
                    }
                }
            )

            feedback?.let { msg ->
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(Radii.small)
                            .background(
                                colors.success.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
                            )
                            .padding(horizontal = Spacing.Md, vertical = Spacing.Sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = msg,
                        style =
                            AStopTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.success,
                    )
                }
            }
        }
    }
}

@Composable
private fun PricingHeroCard(price: String, originalPrice: String?) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val trimmed = price.trim()
    val hasSymbol = trimmed.startsWith("￥") || trimmed.startsWith("¥") || trimmed.startsWith("$")
    val currency = if (hasSymbol) trimmed.take(1) else ""
    val number = if (hasSymbol) trimmed.drop(1) else trimmed

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(Radii.medium)
                .background(colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                .border(1.dp, colors.primary.copy(alpha = 0.22f), Radii.medium)
                .padding(horizontal = Spacing.Lg, vertical = Spacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Text(
                text = stringResource(R.string.purchase_pricing_title),
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
            )
            StatusBadge(
                text = stringResource(R.string.purchase_badge_lifetime),
                color = colors.primary,
                size = BadgeSize.Small,
            )
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (currency.isNotEmpty()) {
                Text(
                    text = currency,
                    style =
                        typography.title.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Text(
                text = number,
                style =
                    typography.display.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold).tnum(),
                color = colors.primary,
                modifier = Modifier.alignByBaseline(),
            )
            if (!originalPrice.isNullOrBlank()) {
                Spacer(Modifier.width(Spacing.Sm))
                Text(
                    text =
                        buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    textDecoration = TextDecoration.LineThrough,
                                    color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                            ) {
                                append(originalPrice)
                            }
                        },
                    style = typography.body.tnum(),
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Text(
            text = stringResource(R.string.purchase_no_refund_hint),
            style = typography.bodySmall.copy(fontSize = 12.sp),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PaymentQrSection(
    selectedPayment: Int,
    onSelect: (Int) -> Unit,
    saving: Boolean,
    onSaveToGallery: () -> Unit,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val motion = AStopTheme.motion

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.purchase_payment_title),
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.purchase_payment_hint),
                style = typography.bodySmall.copy(fontSize = 12.sp),
                color = colors.onSurfaceVariant,
            )
        }

        // 双通道支付方式切换
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            PaymentTabChip(
                label = stringResource(R.string.purchase_method_alipay),
                selected = selectedPayment == 0,
                accent = ALIPAY_BRAND,
                onClick = { onSelect(0) },
                modifier = Modifier.weight(1f),
            )
            PaymentTabChip(
                label = stringResource(R.string.purchase_method_wechat),
                selected = selectedPayment == 1,
                accent = WECHAT_BRAND,
                onClick = { onSelect(1) },
                modifier = Modifier.weight(1f),
            )
        }

        // 恒定纯白二维码底板（保障深浅色主题 100% 扫码识别）
        AnimatedContent(
            targetState = selectedPayment,
            transitionSpec = {
                (fadeIn(motion.normal()) +
                    slideInHorizontally(motion.normal()) {
                        if (targetState > initialState) it / 4 else -it / 4
                    }) togetherWith
                    (fadeOut(motion.fast()) +
                        slideOutHorizontally(motion.fast()) {
                            if (targetState > initialState) -it / 4 else it / 4
                        })
            },
            label = "paymentQr",
        ) { payment ->
            val isAlipay = payment == 0
            Surface(
                shape = Radii.medium,
                color = Color.White,
                border =
                    BorderStroke(
                        1.dp,
                        (if (isAlipay) ALIPAY_BRAND else WECHAT_BRAND).copy(alpha = 0.24f),
                    ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(vertical = Spacing.Md, horizontal = Spacing.Lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    Image(
                        painter =
                            painterResource(
                                if (isAlipay) R.drawable.pay_alipay else R.drawable.pay_wechatpay
                            ),
                        contentDescription =
                            stringResource(
                                R.string.purchase_qr_description,
                                stringResource(
                                    if (isAlipay) R.string.purchase_method_alipay
                                    else R.string.purchase_method_wechat
                                ),
                            ),
                        modifier = Modifier.size(212.dp).clip(Radii.small),
                        contentScale = ContentScale.Fit,
                    )
                    Text(
                        text =
                            stringResource(
                                if (isAlipay) R.string.purchase_scan_alipay
                                else R.string.purchase_scan_wechat
                            ),
                        style = typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isAlipay) Color(0xFF0E53B8) else Color(0xFF068642),
                    )
                }
            }
        }

        SecondaryButton(
            text = stringResource(R.string.purchase_save_qr),
            onClick = onSaveToGallery,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            enabled = !saving,
            icon = AStopIcons.download.outline,
        )
    }
}

@Composable
private fun PaymentTabChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AStopTheme.colors
    val fill =
        if (selected) accent.copy(alpha = if (colors.isDark) 0.20f else 0.12f)
        else colors.onSurface.copy(alpha = if (colors.isDark) 0.06f else 0.04f)
    val borderColor = if (selected) accent else colors.outlineVariant.copy(alpha = 0.35f)
    Box(
        modifier =
            modifier
                .clip(Radii.small)
                .background(fill)
                .border(if (selected) 1.5.dp else 1.dp, borderColor, Radii.small)
                .pressable(onClick = onClick, pressedScale = 0.97f)
                .padding(vertical = 9.dp, horizontal = Spacing.Md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style =
                AStopTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
            color = if (selected) accent else colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ActivationGuideSection(onCopyEmail: () -> Unit) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
        Text(
            text = stringResource(R.string.purchase_how_to_activate),
            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
        )
        InsetPanel(contentPadding = PaddingValues(Spacing.Md)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                StepRow(
                    index = "1",
                    title = stringResource(R.string.purchase_step_1_title),
                    body = stringResource(R.string.purchase_step_1_body),
                )
                StepRow(
                    index = "2",
                    title = stringResource(R.string.purchase_step_2_title),
                    body = stringResource(R.string.purchase_step_2_body, SUPPORT_EMAIL),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = stringResource(R.string.purchase_copy_email),
                        onClick = onCopyEmail,
                        icon = AStopIcons.copy.outline,
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepRow(index: String, title: String, body: String) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier =
                Modifier.padding(top = 1.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = index,
                style =
                    typography.label.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold).tnum(),
                color = colors.primary,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
            )
            Text(
                text = body,
                style = typography.bodySmall.copy(fontSize = 12.sp),
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** 将内置收款码原图写入系统相册 `Pictures/AStop`（Android 10+ 零存储权限）。 */
@SuppressLint("ResourceType") // openRawResource 支持读取 drawable-nodpi PNG 原字节，实现无损保存
private suspend fun saveDrawableToGallery(
    context: Context,
    @DrawableRes drawableRes: Int,
    displayName: String,
): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
                val resolver = context.contentResolver
                val values =
                    ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/AStop",
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                val uri =
                    resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching false
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        context.resources.openRawResource(drawableRes).use { input ->
                            input.copyTo(out)
                        }
                    } ?: return@runCatching false
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
            }
            .getOrDefault(false)
    }
