package com.lityum.ai.components

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.lityum.ai.data.ChatAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ImageViewerDialog(
    attachment: ChatAttachment,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var saving by remember { mutableStateOf(false) }

    val gestureState = rememberTransformableState { scaleFactor, offsetDelta, _ ->
        val updated = (zoom * scaleFactor).coerceIn(1f, 4.5f)
        zoom = updated
        pan = if (updated > 1f) pan + offsetDelta else Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF5090A0E))
        ) {
            AsyncImage(
                model = File(attachment.localPath),
                contentDescription = "Gorsel onizleme",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = {
                            if (zoom > 1f) {
                                zoom = 1f
                                pan = Offset.Zero
                            } else {
                                zoom = 2.4f
                            }
                        })
                    }
                    .transformable(gestureState)
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = pan.x,
                        translationY = pan.y
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        scope.launch {
                            val result = persistAttachmentToGallery(context, attachment)
                            saving = false
                            val message = result.fold(
                                onSuccess = { "Galeriye kaydedildi" },
                                onFailure = { "Kaydetme basarisiz: ${it.message}" }
                            )
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E2535))
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(if (saving) "Kaydediliyor..." else "Kaydet")
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.background(Color(0xCC1E2535), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = Color.White)
                }
            }
        }
    }
}

private suspend fun persistAttachmentToGallery(
    context: Context,
    attachment: ChatAttachment
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val src = File(attachment.localPath)
        require(src.exists()) { "Dosya bulunamadi" }
        val suffix = when {
            attachment.mimeType.contains("png", ignoreCase = true) -> "png"
            attachment.mimeType.contains("webp", ignoreCase = true) -> "webp"
            else -> "jpg"
        }
        val filename = "lityum_${System.currentTimeMillis()}.$suffix"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val meta = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, attachment.mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LityumAI")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val inserted = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, meta)
                ?: error("Galeri kaydi olusturulamadi")
            resolver.openOutputStream(inserted)?.use { dst ->
                src.inputStream().use { inp -> inp.copyTo(dst) }
            } ?: error("Galeri akisi acilamadi")
            meta.clear()
            meta.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(inserted, meta, null, null)
        } else {
            @Suppress("DEPRECATION")
            val targetDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "LityumAI"
            ).apply { mkdirs() }
            val dst = File(targetDir, filename)
            src.copyTo(dst, overwrite = true)
            MediaScannerConnection.scanFile(
                context,
                arrayOf(dst.absolutePath),
                arrayOf(attachment.mimeType),
                null
            )
        }
        Unit
    }
}
