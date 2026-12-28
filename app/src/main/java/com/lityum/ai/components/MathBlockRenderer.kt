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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MathBlockCard(
    latex: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lines = remember(latex) { splitMathBlockLines(latex) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF181613),
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ClaudeColors.Surface)
                    .padding(start = 12.dp, end = 4.dp, top = 1.dp, bottom = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "matematik",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = ClaudeColors.TextSecondary
                )
                TextButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("Lityum LaTeX", latex.trim()))
                        Toast.makeText(context, "Formül kopyalandı", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Formülü kopyala",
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
            HorizontalDivider(color = ClaudeColors.BorderSubtle)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    lines.forEach { line ->
                        MathFormulaLine(line)
                    }
                }
            }
        }
    }
}

@Composable
private fun MathFormulaLine(line: String) {
    val tokens = remember(line) { splitMathTokensForBlock(line) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tokens.forEach { token ->
            when (token) {
                is MathToken.Plain -> {
                    val formatted = remember(token.latex) { formatInlineLatex(token.latex) }
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            fontFamily = FontFamily.Serif
                        ),
                        color = ClaudeColors.TextPrimary
                    )
                }
                is MathToken.Fraction -> {
                    MathFractionView(
                        numerator = token.numerator,
                        denominator = token.denominator
                    )
                }
            }
        }
    }
}

@Composable
private fun MathFractionView(
    numerator: String,
    denominator: String
) {
    val numText = remember(numerator) { formatInlineLatex(numerator) }
    val denText = remember(denominator) { formatInlineLatex(denominator) }

    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = numText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif
            ),
            color = ClaudeColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ClaudeColors.TextSecondary)
        )
        Text(
            text = denText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif
            ),
            color = ClaudeColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}
