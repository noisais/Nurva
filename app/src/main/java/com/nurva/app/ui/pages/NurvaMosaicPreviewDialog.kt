package com.nurva.app.ui.pages

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun NurvaMosaicPreviewDialog(
    imageUri: Uri,
    orderedDeviceNames: List<String>,
    screenAspectRatio: Float,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val previewHeight = 180.dp
    val previewWidth = previewHeight * (orderedDeviceNames.size * screenAspectRatio.coerceAtLeast(0.1f))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preview panorama") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Nurva centers and crops the image to fit the combined screen shape. " +
                        "Each numbered section goes to the matching device."
                )
                Box(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                ) {
                    Box(
                        modifier = Modifier
                            .width(previewWidth)
                            .height(previewHeight)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        AsyncImage(
                            model = imageUri,
                            contentDescription = "Panorama image preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(previewHeight),
                        )
                        Canvas(Modifier.fillMaxWidth().height(previewHeight)) {
                            for (index in 1 until orderedDeviceNames.size) {
                                val x = size.width * index / orderedDeviceNames.size
                                drawLine(
                                    color = Color.White,
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = 2.dp.toPx(),
                                )
                            }
                        }
                    }
                }
                orderedDeviceNames.forEachIndexed { index, name ->
                    Text(
                        "${index + 1}. $name",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text("Upload panorama") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
