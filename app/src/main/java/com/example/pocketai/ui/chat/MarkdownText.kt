package com.example.pocketai.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.withLink
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import org.commonmark.node.BlockQuote
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListBlock
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

private val parser by lazy { Parser.builder().build() }

internal fun markdownText(source: String, codeBackground: Color): AnnotatedString {
    val root = parser.parse(source)
    val codeStyle = SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)
    return buildAnnotatedString {
        fun render(node: Node, depth: Int = 0) {
            if (depth > 64) throw IllegalArgumentException("Markdown nesting limit")
            fun children() {
                var child = node.firstChild
                while (child != null) {
                    render(child, depth + 1)
                    child = child.next
                }
            }

            when (node) {
                is Text -> append(node.literal)
                is HardLineBreak, is SoftLineBreak -> append('\n')
                is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children() }
                is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
                is Heading -> {
                    val size = when (node.level) {
                        1 -> 1.4.em
                        2 -> 1.25.em
                        else -> 1.1.em
                    }
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = size)) { children() }
                }
                is Code -> withStyle(codeStyle) { append(node.literal) }
                is FencedCodeBlock -> withStyle(codeStyle) { append(node.literal.removeSuffix("\n")) }
                is IndentedCodeBlock -> withStyle(codeStyle) { append(node.literal.removeSuffix("\n")) }
                is BlockQuote -> {
                    append("│ ")
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
                }
                is ListBlock -> {
                    var number = (node as? OrderedList)?.markerStartNumber ?: 1
                    var item = node.firstChild
                    while (item != null) {
                        if (item.previous != null) append('\n')
                        append("  ".repeat((depth - 1).coerceAtLeast(0) / 2))
                        append(if (node is OrderedList) "${number++}. " else "• ")
                        render(item, depth + 1)
                        item = item.next
                    }
                }
                is Link -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { children() }
                    if ((node.firstChild as? Text)?.literal != node.destination) {
                        val url = node.destination.toHttpUrlOrNull()
                        append(" (")
                        if (url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty()) {
                            withLink(LinkAnnotation.Url(url.toString())) { append(node.destination) }
                        } else {
                            append(node.destination)
                        }
                        append(")")
                    }
                }
                is Image -> children() // Alt text only. Do not fetch remote content.
                is HtmlBlock -> append(node.literal.trimEnd())
                is HtmlInline -> append(node.literal)
                is ThematicBreak -> append("────────")
                else -> children()
            }
            if (node.next != null && node is org.commonmark.node.Block && node !is ListItem) {
                append(if (node.parent is ListItem || node.next is ListBlock && node is Paragraph) "\n" else "\n\n")
            }
        }
        render(root)
    }
}
