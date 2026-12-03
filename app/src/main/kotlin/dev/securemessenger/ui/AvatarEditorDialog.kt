package dev.securemessenger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AvatarEditorDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onSave: (rotation: Int, cropScale: Float, centerX: Float, centerY: Float) -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) { decodeAvatarPreview(context, uri) }
    }
    var rotation by remember { mutableStateOf(0) }
    var cropScale by remember { mutableStateOf(1f) }
    var centerX by remember { mutableStateOf(0.5f) }
    var centerY by remember { mutableStateOf(0.5f) }
    DisposableEffect(bitmap) {
        onDispose { bitmap?.recycle() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Настройка фото", style = MaterialTheme.typography.titleLarge)
                val frame = 260.dp
                val framePx = with(LocalDensity.current) { frame.toPx() }
                Box(
                    Modifier
                        .size(frame)
                        .clip(MaterialTheme.shapes.medium)
                        .border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                        .testTag("avatar_crop_frame"),
                    contentAlignment = Alignment.Center,
                ) {
                    bitmap?.let { image ->
                        Image(
                            bitmap = image.asImageBitmap(),
                            contentDescription = "Выбранная область фото",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(frame).graphicsLayer {
                                rotationZ = rotation.toFloat()
                                scaleX = 1f / cropScale
                                scaleY = 1f / cropScale
                                translationX = (0.5f - centerX) * framePx * (1f / cropScale - 1f)
                                translationY = (0.5f - centerY) * framePx * (1f / cropScale - 1f)
                            },
                        )
                    } ?: CircularProgressIndicator()
                }
                Text("Размер области: ${(cropScale * 100).toInt()}%")
                Slider(
                    value = cropScale,
                    onValueChange = { cropScale = it },
                    valueRange = 0.35f..1f,
                    modifier = Modifier.testTag("avatar_crop_size"),
                )
                Text("Положение по горизонтали", style = MaterialTheme.typography.bodySmall)
                Slider(value = centerX, onValueChange = { centerX = it })
                Text("Положение по вертикали", style = MaterialTheme.typography.bodySmall)
                Slider(value = centerY, onValueChange = { centerY = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(
                        onClick = { rotation = (rotation + 90) % 360 },
                        modifier = Modifier.testTag("avatar_rotate"),
                    ) { Text("Повернуть") }
                    Button(
                        onClick = { onSave(rotation, cropScale, centerX, centerY) },
                        enabled = bitmap != null,
                        modifier = Modifier.testTag("avatar_save"),
                    ) { Text("Сохранить") }
                }
            }
        }
    }
}

private fun decodeAvatarPreview(context: Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val oriented = applyExifOrientation(decoded, orientation)
    if (oriented !== decoded) decoded.recycle()
    return oriented
}
