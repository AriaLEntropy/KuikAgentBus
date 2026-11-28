package com.kuikagentbus.ui.rendering

import com.tencent.kuiklybase.parser.parseMarkdown
import org.intellij.markdown.MarkdownElementTypes
import kotlin.test.Test
import kotlin.test.assertEquals

class DshCodeCopyTest {
    @Test
    fun codeLineWidthReservesFullWidthForCjkCharacters() {
        assertEquals(104f, dshCodeLineWidth("中文代码", 13f))
    }

    @Test
    fun codeLineWidthExpandsTabsToFourColumns() {
        assertEquals(78f, dshCodeLineWidth("a\tb", 13f))
    }

    @Test
    fun codeFenceKeepsEverySourceLine() {
        val markdown = "```kotlin\nval veryLongLine = \"FR-6.2 markdown code fence horizontal scrolling and copy\"\nprintln(veryLongLine)\n```"
        val parsed = parseMarkdown(markdown)
        val fence = parsed.node.children.first { it.type == MarkdownElementTypes.CODE_FENCE }

        assertEquals(
            "val veryLongLine = \"FR-6.2 markdown code fence horizontal scrolling and copy\"\nprintln(veryLongLine)\n",
            dshCodeFenceSource(markdown, fence),
        )
    }

    @Test
    fun displayedCodeKeepsSourceLinesWithoutTrailingBlankLine() {
        val markdown = "```kotlin\nval veryLongLine = \"FR-6.2 markdown code fence horizontal scrolling and copy\"\nprintln(veryLongLine)\n```"
        val parsed = parseMarkdown(markdown)
        val fence = parsed.node.children.first { it.type == MarkdownElementTypes.CODE_FENCE }

        assertEquals(
            "val veryLongLine = \"FR-6.2 markdown code fence horizontal scrolling and copy\"\nprintln(veryLongLine)",
            dshCodeFenceDisplaySource(markdown, fence),
        )
    }
}
