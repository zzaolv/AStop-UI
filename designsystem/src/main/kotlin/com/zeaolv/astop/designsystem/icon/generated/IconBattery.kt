// 自动生成，勿手改。
// 来源：reicon 1.2.5（MIT），完整性 sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+CXUZszUNA==
// 生成命令：python tools/icons/gen_icons.py
// Reicon 图标：Battery

package com.zeaolv.astop.designsystem.icon.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal fun buildBatteryOutline(): ImageVector =
    ImageVector.Builder(
        name = "battery.outline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M5 5.6667H18.3332A2.6667 2.6667 0 0 1 20.9999 8.3334V15.6666" +
                    "A2.6667 2.6667 0 0 1 18.3332 18.3333H5" +
                    "A2.6667 2.6667 0 0 1 2.3333 15.6666V8.3334" +
                    "A2.6667 2.6667 0 0 1 5 5.6667Z").toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(
            pathData = PathParser().parsePathString("M20.9999 10.3333H22.9999V13.6666H20.9999Z").toNodes(),
            fill = SolidColor(Color.Black),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

internal fun buildBatteryFilled(): ImageVector =
    ImageVector.Builder(
        name = "battery.filled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M 22.9999 9.3333 h -1 v -1 " +
                    "c 0 -2.0227 -1.644 -3.6667 -3.6667 -3.6667 H 5 " +
                    "c -2.0227 0 -3.6667 1.644 -3.6667 3.6667 v 7.3333 " +
                    "c 0 2.0227 1.644 3.6667 3.6667 3.6667 H 18.3333 " +
                    "c 2.0227 0 3.6667 -1.644 3.6667 -3.6667 v -1 h 1 " +
                    "c 0.552 0 1 -0.448 1 -1 v -3.3333 c 0 -0.552 -0.448 -1 -1 -1 Z " +
                    "m -3 6.3333 c 0 0.9187 -0.748 1.6667 -1.6667 1.6667 H 5 " +
                    "c -0.9187 0 -1.6667 -0.748 -1.6667 -1.6667 V 8.3333 " +
                    "c 0 -0.9187 0.748 -1.6667 1.6667 -1.6667 H 18.3333 " +
                    "c 0.9187 0 1.6667 0.748 1.6667 1.6667 v 7.3333 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()
