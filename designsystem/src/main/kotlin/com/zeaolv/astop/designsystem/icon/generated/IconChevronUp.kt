// 自动生成，勿手改。
// 来源：reicon 1.2.5（MIT），完整性 sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+CXUZszUNA==
// 生成命令：python tools/icons/gen_icons.py
// Reicon 图标：ChevronUp

package com.zeaolv.astop.designsystem.icon.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal fun buildChevronUpOutline(): ImageVector =
    ImageVector.Builder(
        name = "chevronUp.outline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M3.6667 15.3333L12 7L20.3333 15.3333").toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

internal fun buildChevronUpFilled(): ImageVector =
    ImageVector.Builder(
        name = "chevronUp.filled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M 12.7066 6.2933 c -0.3907 -0.3907 -1.024 -0.3907 -1.4147 0 " +
                    "L 2.96 14.6266 c -0.3907 0.3907 -0.3907 1.024 0 1.4147 " +
                    "s 1.024 0.3907 1.4147 0 l 7.6266 -7.6266 7.6266 7.6266 " +
                    "c 0.1947 0.1947 0.4507 0.2933 0.7067 0.2933 " +
                    "s 0.512 -0.0973 0.7067 -0.2933 " +
                    "c 0.3907 -0.3907 0.3907 -1.024 0 -1.4147 l -8.3333 -8.3333 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()
