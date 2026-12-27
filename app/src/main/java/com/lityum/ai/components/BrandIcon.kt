package com.lityum.ai.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lityum.ai.R
import com.lityum.ai.data.ProviderId

@Composable
fun BrandIcon(
    provider: ProviderId,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val drawableRes = when (provider) {
        ProviderId.GEMINI -> R.drawable.ic_brand_gemini
        ProviderId.ANTHROPIC -> R.drawable.ic_brand_anthropic
        ProviderId.DEEPSEEK -> R.drawable.ic_brand_deepseek
        ProviderId.OPENAI -> R.drawable.ic_brand_openai
        ProviderId.GROQ -> R.drawable.ic_brand_groq
        ProviderId.OPENROUTER -> R.drawable.ic_brand_openrouter
        ProviderId.HUGGINGFACE -> R.drawable.ic_brand_huggingface
        ProviderId.CLOUDFLARE -> R.drawable.ic_brand_cloudflare
    }

    val badgeBg = when (provider) {
        ProviderId.OPENAI -> Color(0xFF10A37F)
        ProviderId.OPENROUTER -> Color(0xFF2E2D29)
        ProviderId.ANTHROPIC -> Color(0xFF2A211D)
        ProviderId.GEMINI -> Color(0xFF1D2430)
        ProviderId.DEEPSEEK -> Color(0xFF1C2233)
        ProviderId.GROQ -> Color(0xFF2D1E1B)
        ProviderId.HUGGINGFACE -> Color(0xFF2A261B)
        ProviderId.CLOUDFLARE -> Color(0xFF2E2219)
    }

    val inset = (size.value * 0.17f).dp

    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = badgeBg,
        border = BorderStroke(0.75.dp, ClaudeColors.BorderSubtle)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inset),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = provider.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
