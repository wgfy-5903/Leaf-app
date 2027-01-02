package com.wgfuying.leaf.nativeapp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wgfuying.leaf.nativeapp.LeafColors

private val INLINE = Regex("(\\*\\*\\*[^*]+\\*\\*\\*|\\*\\*[^*]+\\*\\*|\\*[^*]+\\*|`[^`]+`|\\[[^\\]]+\\]\\([^)]+\\))")

fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    INLINE.findAll(text).forEach { m ->
        if (m.range.first > cursor) append(text.substring(cursor, m.range.first))
        val token = m.value
        when {
            token.startsWith("***") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                append(token.trim('*'))
            }
            token.startsWith("**") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(token.trim('*'))
            }
            token.startsWith("*") -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(token.trim('*'))
            }
            token.startsWith("`") -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace,
                color = LeafColors.Cyan, background = LeafColors.PaperSoft)) {
                append(token.trim('`'))
            }
            token.startsWith("[") -> {
                val label = token.substringAfter('[').substringBefore(']')
                withStyle(SpanStyle(color = LeafColors.Cyan, textDecoration = TextDecoration.Underline)) {
                    append(label)
                }
            }
            else -> append(token)
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

@Composable
fun MarkdownBody(text: String, modifier: Modifier = Modifier) {
    val lines = text.replace("\r\n", "\n").split("\n")
    Column(modifier) {
        var i = 0
        var inCode = false
        val codeBuf = StringBuilder()
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.trim().startsWith("```") -> {
                    if (inCode) {
                        Text(codeBuf.toString().trimEnd(), fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp, color = LeafColors.Ink,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                                .padding(horizontal = 10.dp))
                        codeBuf.clear()
                        inCode = false
                    } else inCode = true
                }
                inCode -> codeBuf.append(line).append('\n')
                line.trim().isEmpty() -> Spacer(Modifier.height(6.dp))
                line.trim().matches(Regex("^-{3,}$|\\*{3,}$")) -> {
                    HorizontalDivider(color = LeafColors.Line, modifier = Modifier.padding(vertical = 6.dp))
                }
                line.startsWith("#") -> {
                    val level = line.takeWhile { it == '#' }.length.coerceAtMost(6)
                    val content = line.substring(level).trim()
                    val size = when (level) { 1 -> 21.sp; 2 -> 18.sp; 3 -> 16.sp; else -> 14.sp }
                    Text(inlineMarkdown(content), fontSize = size,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 3.dp))
                }
                line.trimStart().startsWith("> ") -> {
                    Text(inlineMarkdown(line.trimStart().removePrefix("> ")), color = LeafColors.Muted,
                        fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp).padding(vertical = 2.dp))
                }
                line.trimStart().matches(Regex("^[-*+]\\s+.*")) -> {
                    val body = line.trimStart().substring(2)
                    Text(AnnotatedString("• ") + inlineMarkdown(body), fontSize = 14.5.sp,
                        modifier = Modifier.padding(start = 8.dp).padding(vertical = 1.dp))
                }
                line.trimStart().matches(Regex("^\\d+\\.\\s+.*")) -> {
                    val num = line.trimStart().substringBefore(". ")
                    val body = line.trimStart().substringAfter(". ")
                    Text(AnnotatedString("$num. ") + inlineMarkdown(body), fontSize = 14.5.sp,
                        modifier = Modifier.padding(start = 8.dp).padding(vertical = 1.dp))
                }
                else -> Text(inlineMarkdown(line), fontSize = 14.5.sp, color = LeafColors.Ink,
                    modifier = Modifier.padding(vertical = 1.dp))
            }
            i++
        }
    }
}
