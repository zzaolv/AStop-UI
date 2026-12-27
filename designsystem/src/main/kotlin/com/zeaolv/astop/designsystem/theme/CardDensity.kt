package com.zeaolv.astop.designsystem.theme

import androidx.compose.runtime.compositionLocalOf

/** 卡片与信息行密度档位：高信息密度页（内存管理、ZRAM、应用详情等）切换到 [Compact]。 */
enum class CardDensity {
    Standard,
    Compact,
}

/** 当前子树内的卡片密度，默认 [CardDensity.Standard]。 */
val LocalCardDensity = compositionLocalOf { CardDensity.Standard }
