package ru.granit.diary.feature.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.granit.diary.R

@Composable
internal fun SchoolConfigQrDialog(
    generateQr: suspend () -> Result<Bitmap>,
    onScanCamera: () -> Unit,
    onPickImage: () -> Unit,
    onDismiss: () -> Unit,
) {
    var qrResult by remember { mutableStateOf<Result<Bitmap>?>(null) }
    LaunchedEffect(Unit) {
        qrResult = generateQr()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("QR-обмен конфигом школы") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Покажите этот код однокласснику — передаются только звонки, веса и порог округления (без личных данных).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                val res = qrResult
                when {
                    res == null -> {
                        Box(
                            modifier = Modifier.size(220.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    res.isSuccess -> {
                        val bmp = res.getOrThrow()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "QR-код настроек школы",
                                modifier = Modifier.size(216.dp),
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = res.exceptionOrNull()?.message ?: "Не удалось сформировать QR-код",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onScanCamera()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Сфотографировать QR камерой")
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onPickImage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Распознать QR из галереи")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
