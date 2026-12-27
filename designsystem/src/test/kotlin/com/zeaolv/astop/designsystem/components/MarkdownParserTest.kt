package com.zeaolv.astop.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 轻量 Markdown 块级与行内解析器的纯函数单元测试。 */
class MarkdownParserTest {
    @Test
    fun parsesHeadingsListsQuotesDividersAndParagraphs() {
        val md =
            """
            # AStop 2.4.0
            ## 新增特性
            ### 界面更新
            - 第一项变更
              - 嵌套说明
            1. 步骤一
            2. 步骤二
            > 提示：请重启以完成探针生效
            ---
            普通说明第一行
            同一段落第二行
            """
                .trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "AStop 2.4.0"),
                MarkdownBlock.Heading(2, "新增特性"),
                MarkdownBlock.Heading(3, "界面更新"),
                MarkdownBlock.BulletItem(0, "第一项变更"),
                MarkdownBlock.BulletItem(1, "嵌套说明"),
                MarkdownBlock.NumberedItem("1", "步骤一"),
                MarkdownBlock.NumberedItem("2", "步骤二"),
                MarkdownBlock.Quote("提示：请重启以完成探针生效"),
                MarkdownBlock.Divider,
                MarkdownBlock.Paragraph("普通说明第一行 同一段落第二行"),
            ),
            blocks,
        )
    }

    @Test
    fun joinsContinuationLinesOfListItemsAndQuotes() {
        val md =
            """
            > 服务接口已更新
            > 建议尽快升级

            > 另一条提示
            - 第一项
              的后半句
            1. 步骤一
            补充说明

            新段落
            """
                .trimIndent()
        assertEquals(
            listOf(
                MarkdownBlock.Quote("服务接口已更新\n建议尽快升级"),
                MarkdownBlock.Quote("另一条提示"),
                MarkdownBlock.BulletItem(0, "第一项 的后半句"),
                MarkdownBlock.NumberedItem("1", "步骤一 补充说明"),
                MarkdownBlock.Paragraph("新段落"),
            ),
            parseMarkdownBlocks(md),
        )
    }

    @Test
    fun blankInputReturnsEmptyList() {
        assertTrue(parseMarkdownBlocks("   \n\t  ").isEmpty())
        assertTrue(parseInlineMarkdown("").isEmpty())
    }

    @Test
    fun parsesInlineBoldItalicAndCodeSpans() {
        val spans = parseInlineMarkdown("支持 **加粗**、*斜体* 与 `eBPF` 状态展示。")
        assertEquals(
            listOf(
                MarkdownSpan.Plain("支持 "),
                MarkdownSpan.Bold("加粗"),
                MarkdownSpan.Plain("、"),
                MarkdownSpan.Italic("斜体"),
                MarkdownSpan.Plain(" 与 "),
                MarkdownSpan.Code("eBPF"),
                MarkdownSpan.Plain(" 状态展示。"),
            ),
            spans,
        )
    }
}
