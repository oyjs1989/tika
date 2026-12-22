package com.tika.app.ui.components

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.tika.app.text.EmphasisMarkup

/**
 * 渲染带重点标记的文本：`**重点**` 加粗，`==重点==` / `<mark>` 高亮。
 */
@Composable
fun EmphasisText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val scheme = MaterialTheme.colorScheme
    val highlightBackground = scheme.tertiaryContainer
    val highlightContent = scheme.onTertiaryContainer
    val annotated = remember(text, color, highlightBackground, highlightContent) {
        buildAnnotatedString {
            EmphasisMarkup.parse(text).forEach { segment ->
                when {
                    segment.highlight -> withStyle(
                        SpanStyle(
                            color = highlightContent,
                            background = highlightBackground,
                            fontWeight = FontWeight.Bold
                        )
                    ) { append(segment.text) }

                    segment.bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(segment.text)
                    }

                    else -> append(segment.text)
                }
            }
        }
    }
    Text(
        text = annotated,
        style = style,
        color = color,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow
    )
}
