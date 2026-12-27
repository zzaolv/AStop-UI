// 自动生成，勿手改。
// 来源：reicon 1.2.5（MIT），完整性 sha512-2I7zqhdNftyIO4FFv8Txy168gFIvy5qOO56zHlLNl1cyBmt6fy41LM8k+566epgcJN2pJd1Wk9TA+CXUZszUNA==
// 生成命令：python tools/icons/gen_icons.py
// Reicon 图标：ClockCircle

package com.zeaolv.astop.designsystem.icon.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal fun buildClockOutline(): ImageVector =
    ImageVector.Builder(
        name = "clock.outline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M12 2.75C6.89137 2.75 2.75 6.89137 2.75 12" +
                    "C2.75 17.1086 6.89137 21.25 12 21.25" +
                    "C17.1086 21.25 21.25 17.1086 21.25 12" +
                    "C21.25 6.89137 17.1086 2.75 12 2.75ZM1.25 12" +
                    "C1.25 6.06294 6.06294 1.25 12 1.25" +
                    "C17.9371 1.25 22.75 6.06294 22.75 12" +
                    "C22.75 17.9371 17.9371 22.75 12 22.75" +
                    "C6.06294 22.75 1.25 17.9371 1.25 12ZM12 7.25" +
                    "C12.4142 7.25 12.75 7.58579 12.75 8V11.6893L15.0303 13.9697" +
                    "C15.3232 14.2626 15.3232 14.7374 15.0303 15.0303" +
                    "C14.7374 15.3232 14.2626 15.3232 13.9697 15.0303L11.4697 12.5303" +
                    "C11.329 12.3897 11.25 12.1989 11.25 12V8" +
                    "C11.25 7.58579 11.5858 7.25 12 7.25Z").toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        )
        .build()

internal fun buildClockFilled(): ImageVector =
    ImageVector.Builder(
        name = "clock.filled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .addPath(
            pathData = PathParser().parsePathString("M22 12C22 17.5228 17.5228 22 12 22C6.47715 22 2 17.5228 2 12" +
                    "C2 6.47715 6.47715 2 12 2C17.5228 2 22 6.47715 22 12Z").toNodes(),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            pathData = PathParser().parsePathString("M12 7.25C12.4142 7.25 12.75 7.58579 12.75 8V11.6893" +
                    "L15.0303 13.9697C15.3232 14.2626 15.3232 14.7374 15.0303 15.0303" +
                    "C14.7374 15.3232 14.2626 15.3232 13.9697 15.0303L11.4697 12.5303" +
                    "C11.329 12.3897 11.25 12.1989 11.25 12V8" +
                    "C11.25 7.58579 11.5858 7.25 12 7.25Z").toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        )
        .build()
