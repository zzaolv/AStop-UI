package com.zeaolv.astop.ui.common

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.zeaolv.astop.designsystem.theme.BackgroundType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 图片 / 视频背景，由 `AStopPage` 的 `mediaBackground` 插槽调用，位于唯一取样层内。
 * - 图片：后台线程按屏幕尺寸解码（`inSampleSize`），不整张读入内存；
 * - 视频：ExoPlayer + `TextureView`（帧进入视图渲染管线才能被 backdrop 取样），播放器随页面生命周期创建与释放，`ON_STOP` 立即暂停。
 */
@Composable
fun MediaBackground(type: BackgroundType, modifier: Modifier) {
    when (type) {
        BackgroundType.Ambient,
        BackgroundType.Solid -> Unit
        is BackgroundType.Image -> ImageBackground(type.uri, modifier)
        is BackgroundType.Video -> VideoBackground(type.uri, modifier)
    }
}

@Composable
private fun ImageBackground(uri: String, modifier: Modifier) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? by
        produceState<ImageBitmap?>(null, uri) {
            value = withContext(Dispatchers.IO) { decodeScaled(context, uri) }
        }
    val b = bitmap
    if (b != null) {
        Image(
            bitmap = b,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

/** 先读边界，再用 2 的幂次 `inSampleSize` 缩小到屏幕尺寸；失败返回 null。 */
internal fun decodeScaled(context: Context, uri: String): ImageBitmap? =
    try {
        val resolver = context.contentResolver
        val parsed = Uri.parse(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val metrics = context.resources.displayMetrics
        val sample =
            sampleSizeFor(
                bounds.outWidth,
                bounds.outHeight,
                metrics.widthPixels,
                metrics.heightPixels,
            )
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver
            .openInputStream(parsed)
            ?.use { BitmapFactory.decodeStream(it, null, options) }
            ?.asImageBitmap()
    } catch (_: Exception) {
        null
    }

/** 缩小倍数，保证解码后尺寸不小于目标尺寸。 */
internal fun sampleSizeFor(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Int {
    if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return 1
    var sample = 1
    while (srcW / (sample * 2) >= dstW && srcH / (sample * 2) >= dstH) sample *= 2
    return sample
}

@Composable
private fun VideoBackground(uri: String, modifier: Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player =
        remember(uri) {
            val metrics = context.resources.displayMetrics
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(uri))
                repeatMode = Player.REPEAT_MODE_ALL
                volume = 0f
                // 按屏幕分辨率解码，不为背景多耗解码与内存
                trackSelectionParameters =
                    trackSelectionParameters
                        .buildUpon()
                        .setMaxVideoSize(metrics.widthPixels, metrics.heightPixels)
                        .build()
                prepare()
            }
        }
    DisposableEffect(player, owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> player.play()
                Lifecycle.Event.ON_STOP -> player.pause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) player.play()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    AndroidView(
        factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
        modifier = modifier,
        onRelease = { player.clearVideoTextureView(it) },
    )
}
