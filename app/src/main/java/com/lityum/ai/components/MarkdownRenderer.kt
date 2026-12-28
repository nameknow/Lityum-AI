package com.lityum.ai.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    onPreviewCode: ((language: String, code: String) -> Unit)? = null
) {
    val palette = LocalLityumPalette.current
    val blocks = remember(markdown, palette.id) { parseMarkdownBlocks(markdown) }
    SelectionContainer {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Heading -> HeadingBlock(block)
                    is MdBlock.Paragraph -> Text(
                        text = parseInlineMarkdown(block.text),
                        style = MaterialTheme.typography.bodyLarge,
                        color = ClaudeColors.TextPrimary
                    )
                    is MdBlock.CodeBlock -> CodeBlockCard(block.language, block.code, onPreviewCode)
                    is MdBlock.MathBlock -> MathBlockCard(block.latex)
                    is MdBlock.BulletItem -> ListItemRow("•", block.text)
                    is MdBlock.NumberedItem -> ListItemRow(block.number, block.text)
                    is MdBlock.Quote -> QuoteBlock(block.text)
                    is MdBlock.Table -> TableBlock(block.headers, block.rows)
                    MdBlock.Divider -> HorizontalDivider(
                        color = ClaudeColors.BorderSubtle,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeadingBlock(block: MdBlock.Heading) {
    val style = when (block.level) {
        1 -> MaterialTheme.typography.titleLarge
        2 -> MaterialTheme.typography.titleMedium
        else -> MaterialTheme.typography.titleSmall
    }
    Text(
        text = parseInlineMarkdown(block.text),
        style = style,
        color = ClaudeColors.TextPrimary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun ListItemRow(prefix: String, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = prefix,
            style = MaterialTheme.typography.bodyLarge,
            color = ClaudeColors.Accent,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = parseInlineMarkdown(text),
            style = MaterialTheme.typography.bodyLarge,
            color = ClaudeColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuoteBlock(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(ClaudeColors.SurfaceLow, RoundedCornerShape(8.dp))
            .padding(end = 10.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(ClaudeColors.Accent, RoundedCornerShape(2.dp))
        )
        Text(
            text = parseInlineMarkdown(text),
            style = MaterialTheme.typography.bodyMedium,
            color = ClaudeColors.TextSecondary,
            fontStyle = FontStyle.Italic,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}

private val PREVIEWABLE_LANGS = setOf("html", "htm", "svg", "mermaid", "js", "javascript", "css")

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    onPreviewCode: ((String, String) -> Unit)?
) {
    val context = LocalContext.current
    val palette = LocalLityumPalette.current
    val highlighted = remember(code, palette.id) { highlightCode(code) }
    val normalizedLang = language.trim().lowercase()
    val canPreview = onPreviewCode != null && normalizedLang in PREVIEWABLE_LANGS
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.CodeBg,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ClaudeColors.Surface)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "kod" },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = ClaudeColors.TextSecondary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canPreview) {
                        TextButton(onClick = { onPreviewCode?.invoke(normalizedLang, code) }) {
                            Text(
                                text = "Önizle",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClaudeColors.AccentText
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Lityum Kod", code))
                            Toast.makeText(context, "Kod kopyalandı", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Kopyala",
                            tint = ClaudeColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = " Kopyala",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClaudeColors.TextSecondary
                        )
                    }
                }
            }
            HorizontalDivider(color = ClaudeColors.BorderSubtle)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = highlighted,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun TableBlock(headers: List<String>, rows: List<List<String>>) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .background(ClaudeColors.SurfaceElevated)
                    .padding(vertical = 8.dp, horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                headers.forEach { cell ->
                    Text(
                        text = parseInlineMarkdown(cell),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ClaudeColors.TextPrimary,
                        modifier = Modifier.width(128.dp)
                    )
                }
            }
            rows.forEach { row ->
                HorizontalDivider(color = ClaudeColors.BorderSubtle)
                Row(
                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    headers.indices.forEach { idx ->
                        Text(
                            text = parseInlineMarkdown(row.getOrNull(idx).orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = ClaudeColors.TextSecondary,
                            modifier = Modifier.width(128.dp)
                        )
                    }
                }
            }
        }
    }
}
