// 自动生成，勿手改。
// 来源：reicon 1.2.5（MIT），完整性 sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+CXUZszUNA==
// 生成命令：python tools/icons/gen_icons.py
// Reicon 图标：Minus

package com.zeaolv.astop.designsystem.icon.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal fun buildRemoveOutline(): ImageVector =
    ImageVector.Builder(
        name = "remove.outline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M20.75 12C20.75 12.4142 20.4142 12.75 20 12.75H4" +
                    "C3.58579 12.75 3.25 12.4142 3.25 12" +
                    "C3.25 11.5858 3.58579 11.25 4 11.25H20" +
                    "C20.4142 11.25 20.75 11.5858 20.75 12Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()

internal fun buildRemoveFilled(): ImageVector =
    ImageVector.Builder(
        name = "remove.filled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M21 12C21 12.5523 20.5523 13 20 13H4C3.44771 13 3 12.5523 3 12" +
                    "C3 11.4477 3.44771 11 4 11H20C20.5523 11 21 11.4477 21 12Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .build()
