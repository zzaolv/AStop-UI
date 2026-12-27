// 自动生成，勿手改。
// 来源：reicon 1.2.5（MIT），完整性 sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+CXUZszUNA==
// 生成命令：python tools/icons/gen_icons.py
// Reicon 图标：DarkLight

package com.zeaolv.astop.designsystem.icon.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal fun buildThemeModeOutline(): ImageVector =
    ImageVector.Builder(
        name = "themeMode.outline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M 12 8 v 8 c 2.2093 0 4 -1.7907 4 -4 s -1.7907 -4 -4 -4 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            pathData = PathParser().parsePathString("M 12 16 c -2.2093 0 -4 -1.7907 -4 -4 s 1.7907 -4 4 -4 V 2.3333 " +
                    "C 6.6613 2.3333 2.3333 6.6613 2.3333 12 " +
                    "s 4.328 9.6666 9.6666 9.6666 v -5.6667 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            pathData = PathParser().parsePathString("M2.3334 12A9.6666 9.6666 0 1 0 21.6666 12" +
                    "A9.6666 9.6666 0 1 0 2.3334 12Z").toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

internal fun buildThemeModeFilled(): ImageVector =
    ImageVector.Builder(
        name = "themeMode.filled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M 12 16 V 8 c -2.2093 0 -4 1.7907 -4 4 s 1.7907 4 4 4 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            pathData = PathParser().parsePathString("M 12 8 c 2.2093 0 4 1.7907 4 4 s -1.7907 4 -4 4 v 5.6667 " +
                    "c 5.3387 0 9.6666 -4.328 9.6666 -9.6666 " +
                    "S 17.3386 2.3333 12 2.3333 V 8 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            pathData = PathParser().parsePathString("M 12 1.3333 c 5.8813 0 10.6666 4.7853 10.6666 10.6666 " +
                    "s -4.7853 10.6666 -10.6666 10.6666 " +
                    "S 1.3333 17.8813 1.3333 12 6.1187 1.3333 12 1.3333 Z " +
                    "m 0 19.3333 c 4.7787 0 8.6666 -3.888 8.6666 -8.6666 " +
                    "s -3.888 -8.6666 -8.6666 -8.6666 S 3.3333 7.2213 3.3333 12 " +
                    "s 3.888 8.6666 8.6666 8.6666 Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()
