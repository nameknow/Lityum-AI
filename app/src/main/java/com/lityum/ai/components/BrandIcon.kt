package com.lityum.ai.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lityum.ai.data.ProviderId

@Composable
fun BrandIcon(
    provider: ProviderId,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val (bg, fg, glyph) = when (provider) {
        ProviderId.GEMINI -> Triple(Color(0xFF1A73E8), Color.White, "G")
        ProviderId.ANTHROPIC -> Triple(Color(0xFFD97757), Color.White, "A")
        ProviderId.DEEPSEEK -> Triple(Color(0xFF4D6BFE), Color.White, "D")
        ProviderId.OPENAI -> Triple(Color(0xFF10A37F), Color.White, "O")
        ProviderId.GROQ -> Triple(Color(0xFFF55036), Color.White, "Q")
        ProviderId.OPENROUTER -> Triple(Color(0xFF6366F1), Color.White, "R")
        ProviderId.HUGGINGFACE -> Triple(Color(0xFFFFD21E), Color(0xFF111827), "H")
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            color = fg,
            fontSize = (size.value * 0.52f).sp,
            fontWeight = FontWeight.Bold
        )
    }
}
