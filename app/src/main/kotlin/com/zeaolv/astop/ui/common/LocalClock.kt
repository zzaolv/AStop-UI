package com.zeaolv.astop.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import java.time.Clock

/** 组合内读"当前时间"的时钟；默认系统时钟，截图测试换成固定时钟以便复现。 */
val LocalClock = staticCompositionLocalOf<Clock> { Clock.systemUTC() }
