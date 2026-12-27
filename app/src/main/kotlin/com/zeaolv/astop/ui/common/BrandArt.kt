package com.zeaolv.astop.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.core.view.WindowCompat
import com.zeaolv.astop.R

/** 品牌插画，完整显示、不裁切。 */
@Composable
internal fun BrandArt(contentDescription: String?, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.astop_splash_full),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}

/** 品牌插画的模糊底图，铺满插画四周的留白。 */
@Composable
internal fun BrandBackdrop(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.astop_splash_backdrop),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier.fillMaxSize(),
    )
}

/** [active] 期间状态栏与导航栏用浅色图标，结束后还原。 */
@Composable
internal fun LightSystemBarIcons(active: Boolean = true) {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(active, view, context) {
        val window = if (active) context.findActivity()?.window else null
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val status = controller?.isAppearanceLightStatusBars
        val navigation = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (status != null) controller.isAppearanceLightStatusBars = status
            if (navigation != null) controller.isAppearanceLightNavigationBars = navigation
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
