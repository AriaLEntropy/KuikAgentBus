package com.kuikagentbus.ui.rendering

import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexJustifyContent
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.KRNestedScrollMode
import com.tencent.kuikly.core.views.Scroller
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.View
import com.tencent.kuiklybase.components.MarkdownComponentModel
import com.tencent.kuiklybase.config.FontWeight
import com.tencent.kuiklybase.config.MarkdownConfig
import com.tencent.kuiklybase.config.TextStyleConfig
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode

/** Extract from the existing parser AST, retaining blank lines/indentation and excluding fences/language. */
fun dshCodeFenceSource(content: String, node: ASTNode): String = buildString {
    var body = false
    for (child in node.children) {
        if (child.type == MarkdownTokenTypes.CODE_FENCE_END) break
        if (body && (child.type == MarkdownTokenTypes.CODE_FENCE_CONTENT || child.type == MarkdownTokenTypes.EOL)) {
            append(child.getTextInNode(content))
        }
        if (child.type == MarkdownTokenTypes.EOL) body = true
    }
}

/** 显示与复制共用 AST 提取口径，只去掉围栏末尾不参与排版的空行 */
fun dshCodeFenceDisplaySource(content: String, node: ASTNode): String =
    dshCodeFenceSource(content, node).trimEnd('\n')

/**
 * 代码围栏容器：头部左侧为语言标签、最右侧为复制图标，下方依次是分割线与代码正文
 * 复制入口由容器上方的独立行移入容器头部，避免额外占用正文垂直空间。
 */
fun ViewContainer<*, *>.dshCodeFenceBlock(
    model: MarkdownComponentModel,
    maxWidth: Float,
    onCopy: (String) -> Unit,
) {
    val config = model.config
    val style = model.typography.code
    val language = model.node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)
        ?.getTextInNode(model.content)?.toString()
    val code = dshCodeFenceDisplaySource(model.content, model.node)
    val copySource = dshCodeFenceSource(model.content, model.node)

    View {
        attr {
            flexDirectionColumn()
            backgroundColor(config.colors.codeBackground)
            borderRadius(config.dimens.codeBackgroundCornerSize)
            if (maxWidth > 0f) width(maxWidth)
            val p = config.padding.codeBlock
            padding(p, p, p, p)
        }
        View {
            attr {
                flexDirectionRow()
                alignItemsCenter()
                justifyContent(FlexJustifyContent.SPACE_BETWEEN)
                marginBottom(4f)
            }
            Text {
                attr {
                    text(language.orEmpty())
                    fontSize(style.fontSize * 0.85f)
                    color(config.colors.codeText)
                    if (style.fontWeight == FontWeight.Bold) {
                        fontWeightBold()
                    }
                }
            }
            View {
                attr { size(20f, 20f); allCenter() }
                Image {
                    attr {
                        src(ImageUri.commonAssets("copy.svg"))
                        size(16f, 16f)
                        tintColor(Color(config.colors.codeText))
                    }
                }
                event { click { onCopy(copySource) } }
            }
        }
        if (!language.isNullOrBlank()) {
            View {
                attr {
                    height(0.5f)
                    backgroundColor(config.colors.dividerColor)
                    marginBottom(8f)
                }
            }
        }
        dshCodeText(code, style, config, maxWidth)
    }
}

/** 按全角字符占两个 ASCII 位的保守口径估宽，避免中文代码行被定宽裁掉 */
internal fun dshCodeLineWidth(line: String, fontSize: Float): Float {
    var units = 0
    for (char in line) {
        val code = char.code
        val fullWidth = code in 0x1100..0x115F ||
            code in 0x2E80..0xA4CF ||
            code in 0xAC00..0xD7A3 ||
            code in 0xF900..0xFAFF ||
            code in 0xFE10..0xFE19 ||
            code in 0xFE30..0xFE6F ||
            code in 0xFF00..0xFF60 ||
            code in 0xFFE0..0xFFE6
        units += when {
            char == '\t' -> 4
            fullWidth -> 2
            else -> 1
        }
    }
    return maxOf(1, units) * fontSize
}

/** 代码正文：长行在代码块内横向滚动 */
private fun ViewContainer<*, *>.dshCodeText(
    code: String,
    style: TextStyleConfig,
    config: MarkdownConfig,
    maxWidth: Float,
) {
    val lineHeight = style.lineHeight ?: style.fontSize * 1.5f
    val codeWidth = code.lineSequence().maxOfOrNull { dshCodeLineWidth(it, style.fontSize) } ?: style.fontSize
    val codeHeight = lineHeight * (code.count { it == '\n' } + 1)

    Scroller {
        attr {
            flexDirection(FlexDirection.ROW)
            alignSelfStretch()
            if (maxWidth > 0f) width(maxWidth - config.padding.codeBlock * 2)
            height(codeHeight)
            showScrollerIndicator(false)
            scrollWithParent(false)
            nestedScroll(KRNestedScrollMode.SELF_ONLY, KRNestedScrollMode.SELF_ONLY)
        }
        Text {
            attr {
                width(codeWidth)
                height(codeHeight)
                text(code.replace("\t", "    "))
                fontSize(style.fontSize)
                color(config.colors.codeText)
                lines(Int.MAX_VALUE)
                style.lineHeight?.let { lineHeight(it) }
            }
        }
    }
}
