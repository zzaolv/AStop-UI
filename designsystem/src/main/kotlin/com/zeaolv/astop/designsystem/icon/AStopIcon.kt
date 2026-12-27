package com.zeaolv.astop.designsystem.icon

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 一个语义图标的 Outline / Filled 两个版本，默认用 [outline]，选中与激活用 [filled]。 向量首次使用时才解析构建，引用 `AStopIcons`
 * 不会一次性解析全部图标。
 */
@Stable
class AStopIcon(
    /** 语义名，与 `tools/icons/icons.toml` 一致。 */
    val name: String,
    outlineBuilder: () -> ImageVector,
    filledBuilder: () -> ImageVector,
) {
    val outline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION, outlineBuilder)

    val filled: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION, filledBuilder)

    fun vector(selected: Boolean): ImageVector = if (selected) filled else outline

    override fun toString(): String = "AStopIcon($name)"
}
