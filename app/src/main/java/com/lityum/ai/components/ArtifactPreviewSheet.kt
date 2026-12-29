package com.lityum.ai.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lityum.ai.data.WorkspaceSymbolExtractor
import java.io.ByteArrayInputStream

data class ArtifactPreviewRequest(
    val title: String,
    val language: String,
    val content: String,
    val workspaceId: String? = null,
    val relativePath: String? = null,
    val diffText: String? = null,
    val rollbackSnapshotId: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtifactPreviewSheet(
    request: ArtifactPreviewRequest,
    onRollback: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val lang = request.language.lowercase().ifBlank {
        request.relativePath?.substringAfterLast('.', "")?.lowercase().orEmpty()
    }
    val canWebPreview = lang in setOf("html", "htm", "svg", "mermaid", "js", "javascript", "css")
    val hasDiff = !request.diffText.isNullOrBlank()
    var selectedTab by remember(request) { mutableIntStateOf(if (hasDiff && !canWebPreview) 2 else if (canWebPreview) 0 else 1) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClaudeColors.Background,
        contentColor = ClaudeColors.TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = ClaudeColors.BorderSubtle) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = ClaudeColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = lang.ifBlank { "metin" }.uppercase() + (request.relativePath?.let { " · $it" }.orEmpty()),
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cb?.setPrimaryClip(ClipData.newPlainText(request.title, request.content))
                    Toast.makeText(context, "Kopyalandı", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Kopyala", tint = ClaudeColors.TextSecondary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = ClaudeColors.TextPrimary)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (canWebPreview) {
                    PreviewTabChip("Önizleme", Icons.Default.Visibility, selectedTab == 0, { selectedTab = 0 }, Modifier.weight(1f))
                }
                PreviewTabChip("Kod", Icons.Default.Code, selectedTab == 1, { selectedTab = 1 }, Modifier.weight(1f))
                if (hasDiff) {
                    PreviewTabChip("Diff", Icons.Default.CompareArrows, selectedTab == 2, { selectedTab = 2 }, Modifier.weight(1f))
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(ClaudeColors.SurfaceLow, RoundedCornerShape(14.dp))
            ) {
                when (selectedTab) {
                    0 -> IsolatedWebPreview(lang = lang, content = request.content, modifier = Modifier.fillMaxSize())
                    1 -> CodeWithSymbolsView(path = request.relativePath ?: "file.$lang", code = request.content)
                    else -> DiffView(diffText = request.diffText.orEmpty())
                }
            }

            if (request.rollbackSnapshotId != null && onRollback != null) {
                Button(
                    onClick = { onRollback(request.rollbackSnapshotId); onDismiss() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Bu Anlık Görüntüye Geri Al", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PreviewTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) ClaudeColors.AccentSoft else ClaudeColors.Surface,
        border = BorderStroke(1.dp, if (selected) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
        onClick = onClick,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) ClaudeColors.AccentText else ClaudeColors.TextSecondary, modifier = Modifier.size(15.dp))
            Text(" $label", style = MaterialTheme.typography.labelMedium, color = if (selected) ClaudeColors.AccentText else ClaudeColors.TextSecondary, maxLines = 1)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun IsolatedWebPreview(lang: String, content: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val isLight = ClaudeColors.IsLight
    val htmlDoc = remember(lang, content, isLight) { ArtifactHtmlBuilder.buildSandboxedHtml(lang, content, isLight) }
    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.domStorageEnabled = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val url = request?.url?.toString().orEmpty()
                    if (url.startsWith("data:") || url.startsWith("https://lityum.local/")) return null
                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                }
            }
        }
    }
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }
    AndroidView(
        factory = { webView },
        update = { it.loadDataWithBaseURL("https://lityum.local/", htmlDoc, "text/html", "UTF-8", null) },
        modifier = modifier
    )
}

@Composable
private fun CodeWithSymbolsView(path: String, code: String) {
    val palette = LocalLityumPalette.current
    val symbols = remember(path, code) { WorkspaceSymbolExtractor.extract(path, code, maxSymbols = 16) }
    val lines = remember(code) { code.replace("\r\n", "\n").split("\n") }
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (symbols.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                symbols.forEach { sym ->
                    Surface(shape = RoundedCornerShape(8.dp), color = ClaudeColors.SurfaceElevated, border = BorderStroke(1.dp, ClaudeColors.BorderSubtle)) {
                        Text("L${sym.lineNumber} ${sym.kind}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = ClaudeColors.AccentText, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                    }
                }
            }
        }
        Surface(shape = RoundedCornerShape(10.dp), color = ClaudeColors.CodeBg, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                lines.forEachIndexed { idx, line ->
                    val highlighted = remember(line, palette.id) { highlightCode(line) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(String.format("%4d", idx + 1), style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp), color = ClaudeColors.TextMuted)
                        Text(highlighted, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 18.sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffView(diffText: String) {
    val lines = remember(diffText) { diffText.split("\n") }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(10.dp)) {
        lines.forEach { line ->
            val bg = when {
                line.startsWith("+") && !line.startsWith("+++") -> ClaudeColors.SuccessBg
                line.startsWith("-") && !line.startsWith("---") -> ClaudeColors.DangerBg
                else -> Color.Transparent
            }
            val fg = when {
                line.startsWith("+") && !line.startsWith("+++") -> ClaudeColors.Success
                line.startsWith("-") && !line.startsWith("---") -> ClaudeColors.Danger
                line.startsWith("@@") -> ClaudeColors.AccentText
                else -> ClaudeColors.TextSecondary
            }
            Text(
                text = line.ifEmpty { " " },
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp),
                color = fg,
                modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
    }
}
