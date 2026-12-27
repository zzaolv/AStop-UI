package com.zeaolv.astop.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum

/** 轻量 Markdown 块级节点（纯数据模型，便于 JVM 单元测试）。 */
@Immutable
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock

    data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock

    data class NumberedItem(val number: String, val text: String) : MarkdownBlock

    data class Quote(val text: String) : MarkdownBlock

    data object Divider : MarkdownBlock

    data class Paragraph(val text: String) : MarkdownBlock
}

/** 行内样式切片（纯数据模型，便于单测验证解析结果）。 */
@Immutable
sealed interface MarkdownSpan {
    data class Plain(val text: String) : MarkdownSpan

    data class Bold(val text: String) : MarkdownSpan

    data class Italic(val text: String) : MarkdownSpan

    data class Code(val text: String) : MarkdownSpan
}

private val NUMBERED_ITEM_REGEX = Regex("""^(\d+)\.\s+(.*)$""")
private val BULLET_ITEM_REGEX = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val DIVIDER_REGEX = Regex("""^([-*_])\1{2,}$""")
private val INLINE_REGEX = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\*([^*]+)\*""")

/**
 * 将轻量 Markdown 文本解析为块级节点列表（支持标题、无序/有序列表、引用、分隔线与普通段落）。
 *
 * 列表项后紧接的普通行并入该项；连续的引用行合为一条，保留换行。
 */
fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()
    val result = mutableListOf<MarkdownBlock>()
    val paragraphBuffer = StringBuilder()
    // 上一行所属、可以继续追加的列表项或引用；空行与其他块会打断它
    var open: MarkdownBlock? = null

    fun flushParagraph() {
        val text = paragraphBuffer.toString().trim()
        if (text.isNotEmpty()) {
            result.add(MarkdownBlock.Paragraph(text))
        }
        paragraphBuffer.clear()
    }

    for (rawLine in markdown.lines()) {
        val trimmed = rawLine.trim()
        val previous = open
        open = null
        if (trimmed.isEmpty()) {
            flushParagraph()
            continue
        }
        if (DIVIDER_REGEX.matches(trimmed)) {
            flushParagraph()
            result.add(MarkdownBlock.Divider)
            continue
        }
        val headingLevel =
            when {
                trimmed.startsWith("### ") -> 3
                trimmed.startsWith("## ") -> 2
                trimmed.startsWith("# ") -> 1
                else -> 0
            }
        if (headingLevel > 0) {
            flushParagraph()
            result.add(
                MarkdownBlock.Heading(headingLevel, trimmed.substring(headingLevel + 1).trim())
            )
            continue
        }
        if (trimmed.startsWith(">")) {
            flushParagraph()
            val text = trimmed.removePrefix(">").trim()
            val quote =
                if (previous is MarkdownBlock.Quote) {
                    result.removeAt(result.lastIndex)
                    MarkdownBlock.Quote("${previous.text}\n$text".trim())
                } else {
                    MarkdownBlock.Quote(text)
                }
            result.add(quote)
            open = quote
            continue
        }
        val bulletMatch = BULLET_ITEM_REGEX.matchEntire(rawLine)
        if (bulletMatch != null) {
            flushParagraph()
            val leadingSpaces = bulletMatch.groupValues[1].replace("\t", "  ").length
            val level = (leadingSpaces / 2).coerceAtMost(2)
            val item = MarkdownBlock.BulletItem(level, bulletMatch.groupValues[2].trim())
            result.add(item)
            open = item
            continue
        }
        val numberedMatch = NUMBERED_ITEM_REGEX.matchEntire(trimmed)
        if (numberedMatch != null) {
            flushParagraph()
            val item =
                MarkdownBlock.NumberedItem(
                    number = numberedMatch.groupValues[1],
                    text = numberedMatch.groupValues[2].trim(),
                )
            result.add(item)
            open = item
            continue
        }
        val extended =
            when (previous) {
                is MarkdownBlock.BulletItem -> previous.copy(text = "${previous.text} $trimmed")
                is MarkdownBlock.NumberedItem -> previous.copy(text = "${previous.text} $trimmed")
                else -> null
            }
        if (extended != null) {
            result[result.lastIndex] = extended
            open = extended
            continue
        }
        if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(' ')
        paragraphBuffer.append(trimmed)
    }
    flushParagraph()
    return result
}

/** 解析单行中的 `**加粗**`、`*斜体*` 与 `` `行内代码` ``。 */
fun parseInlineMarkdown(text: String): List<MarkdownSpan> {
    if (text.isEmpty()) return emptyList()
    val spans = mutableListOf<MarkdownSpan>()
    var cursor = 0
    for (match in INLINE_REGEX.findAll(text)) {
        if (match.range.first > cursor) {
            spans.add(MarkdownSpan.Plain(text.substring(cursor, match.range.first)))
        }
        when {
            match.groups[1] != null -> spans.add(MarkdownSpan.Bold(match.groups[1]!!.value))
            match.groups[2] != null -> spans.add(MarkdownSpan.Code(match.groups[2]!!.value))
            match.groups[3] != null -> spans.add(MarkdownSpan.Italic(match.groups[3]!!.value))
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        spans.add(MarkdownSpan.Plain(text.substring(cursor)))
    }
    return spans
}

/** 与上一块的间距：标题前最宽、标题后收紧，列表项之间比段落之间紧。 */
private fun gapBefore(previous: MarkdownBlock?, block: MarkdownBlock): Dp =
    when {
        previous == null -> 0.dp
        block is MarkdownBlock.Heading -> Spacing.Lg
        previous is MarkdownBlock.Heading -> Spacing.Sm
        block.isListItem && previous.isListItem -> Spacing.Sm
        else -> Spacing.Md
    }

private val MarkdownBlock.isListItem: Boolean
    get() = this is MarkdownBlock.BulletItem || this is MarkdownBlock.NumberedItem

/** 每级列表的缩进，也是项目符号所占的宽度。 */
private val ListIndent = 16.dp

/** 轻量格式化 Markdown 文本展示组件（适用于更新日志、说明文档与协议摘要）。标题用字号与字重区分层级，引用用强调色竖条突出。 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    color: Color = AStopTheme.colors.onSurface,
    bodyStyle: TextStyle = AStopTheme.typography.body,
) {
    val colors = AStopTheme.colors
    val typography = AStopTheme.typography
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val codeBg =
        if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.onSurface.copy(alpha = 0.06f)
    // 项目符号与首行等高，放大字体时仍对齐
    val lineHeight = with(LocalDensity.current) { bodyStyle.lineHeight.toDp() }
    val inline: (String) -> AnnotatedString = { buildInlineAnnotated(it, colors.primary, codeBg) }

    Column(modifier = modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            val gap = Modifier.padding(top = gapBefore(blocks.getOrNull(index - 1), block))
            when (block) {
                is MarkdownBlock.Heading ->
                    Text(
                        text = inline(block.text),
                        style =
                            when (block.level) {
                                1 -> typography.title
                                2 -> typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                else -> typography.body.copy(fontWeight = FontWeight.SemiBold)
                            },
                        color = color,
                        modifier = gap.semantics { heading() },
                    )
                is MarkdownBlock.BulletItem ->
                    Row(gap.fillMaxWidth().padding(start = ListIndent * block.indentLevel)) {
                        Box(
                            Modifier.size(ListIndent, lineHeight),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier.size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (block.indentLevel == 0) color
                                        else colors.onSurfaceVariant
                                    )
                            )
                        }
                        Text(
                            text = inline(block.text),
                            style = bodyStyle,
                            color = color,
                            modifier = Modifier.weight(1f),
                        )
                    }
                is MarkdownBlock.NumberedItem ->
                    Row(gap.fillMaxWidth()) {
                        Text(
                            text = "${block.number}.",
                            style = bodyStyle.tnum(),
                            color = color,
                            modifier =
                                Modifier.alignByBaseline()
                                    .widthIn(min = ListIndent)
                                    .padding(end = Spacing.Xs),
                        )
                        Text(
                            text = inline(block.text),
                            style = bodyStyle,
                            color = color,
                            modifier = Modifier.weight(1f).alignByBaseline(),
                        )
                    }
                is MarkdownBlock.Quote ->
                    Row(gap.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Box(
                            Modifier.width(4.dp)
                                .fillMaxHeight()
                                .clip(Radii.full)
                                .background(colors.primary)
                        )
                        Text(
                            text = inline(block.text),
                            style = bodyStyle,
                            color = color,
                            modifier =
                                Modifier.weight(1f)
                                    .padding(start = Spacing.Sm, top = 2.dp, bottom = 2.dp),
                        )
                    }
                MarkdownBlock.Divider ->
                    HorizontalDivider(
                        modifier = gap,
                        color = colors.outlineVariant.copy(alpha = 0.45f),
                    )
                is MarkdownBlock.Paragraph ->
                    Text(
                        text = inline(block.text),
                        style = bodyStyle,
                        color = color,
                        modifier = gap,
                    )
            }
        }
    }
}

private fun buildInlineAnnotated(
    text: String,
    accentColor: Color,
    codeBg: Color,
): AnnotatedString = buildAnnotatedString {
    for (span in parseInlineMarkdown(text)) {
        when (span) {
            is MarkdownSpan.Plain -> append(span.text)
            is MarkdownSpan.Bold ->
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(span.text)
                }
            is MarkdownSpan.Italic ->
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
            is MarkdownSpan.Code ->
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 0.9.em,
                        color = accentColor,
                        background = codeBg,
                    )
                ) {
                    append(" ${span.text} ")
                }
        }
    }
}
