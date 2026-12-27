// 自动生成，勿手改。
// 来源：reicon 1.2.5（MIT），完整性 sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+CXUZszUNA==
// 生成命令：python tools/icons/gen_icons.py
// Reicon 图标：Xmark

package com.zeaolv.astop.designsystem.icon.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal fun buildCloseOutline(): ImageVector =
    ImageVector.Builder(
        name = "close.outline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M18.6666 5.3333L5.3333 18.6666").toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = PathParser().parsePathString("M5.3333 5.3333L18.6666 18.6666").toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

internal fun buildCloseFilled(): ImageVector =
    ImageVector.Builder(
        name = "close.filled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M 5.3333 19.6666 " +
                    "c -0.256 0 -0.512 -0.0973 -0.7067 -0.2933 -0.3907 -0.3907 -0.3907 -1.024 0 -1.4147 " +
                    "L 17.96 4.6267 c 0.3907 -0.3907 1.024 -0.3907 1.4147 0 " +
                    "s 0.3907 1.024 0 1.4147 L 6.04 19.3733 " +
                    "c -0.1947 0.1947 -0.4507 0.2933 -0.7067 0.2933 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            pathData = PathParser().parsePathString("M 18.6666 19.6666 c -0.256 0 -0.512 -0.0973 -0.7067 -0.2933 " +
                    "L 4.6267 6.04 c -0.3907 -0.3907 -0.3907 -1.024 0 -1.4147 " +
                    "s 1.024 -0.3907 1.4147 0 L 19.3733 17.96 " +
                    "c 0.3907 0.3907 0.3907 1.024 0 1.4147 -0.1947 0.1947 -0.4507 0.2933 -0.7067 0.2933 " +
                    "Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()
