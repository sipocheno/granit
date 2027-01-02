package ru.granit.diary.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.createBitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.granit.diary.data.ExportManager
import ru.granit.diary.ui.theme.tabular

data class PreviewableAttachment(
    val fileName: String,
    val localFile: File,
    val uri: Uri,
    val mimeType: String,
) {
    val isPdf: Boolean get() = mimeType.contains("pdf", ignoreCase = true) || localFile.extension.equals("pdf", true)
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true) ||
        localFile.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp")
}

/**
 * Встроенный просмотрщик изображений и PDF-вложений ДЗ (через стандартный PdfRenderer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPreviewDialog(
    attachment: PreviewableAttachment,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var bitmap by remember(attachment.localFile) { mutableStateOf<Bitmap?>(null) }
    var pageIndex by remember(attachment.localFile) { mutableIntStateOf(0) }
    var pageCount by remember(attachment.localFile) { mutableIntStateOf(0) }
    var isLoading by remember(attachment.localFile) { mutableStateOf(true) }
    var errorText by remember(attachment.localFile) { mutableStateOf<String?>(null) }
    var zoomScale by remember(attachment.localFile, pageIndex) { mutableFloatStateOf(1f) }
    var panOffset by remember(attachment.localFile, pageIndex) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(attachment.localFile, pageIndex) {
        isLoading = true
        errorText = null
        val loaded = withContext(Dispatchers.IO) {
            try {
                when {
                    attachment.isPdf -> {
                        ParcelFileDescriptor.open(attachment.localFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                val total = renderer.pageCount
                                if (total <= 0) return@withContext Triple(null, 0, "PDF пуст")
                                val safeIdx = pageIndex.coerceIn(0, total - 1)
                                renderer.openPage(safeIdx).use { page ->
                                    val scale = (2048f / maxOf(page.width, page.height).coerceAtLeast(1)).coerceAtMost(3f)
                                    val bmp = createBitmap(
                                        (page.width * scale).toInt().coerceAtLeast(1),
                                        (page.height * scale).toInt().coerceAtLeast(1),
                                        Bitmap.Config.ARGB_8888,
                                    )
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    Triple(bmp, total, null)
                                }
                            }
                        }
                    }
                    attachment.isImage -> {
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(attachment.localFile.absolutePath, options)
                        val longest = maxOf(options.outWidth, options.outHeight)
                        var sample = 1
                        while (longest / sample > 2048) sample *= 2
                        options.inJustDecodeBounds = false
                        options.inSampleSize = sample
                        val bmp = BitmapFactory.decodeFile(attachment.localFile.absolutePath, options)
                        if (bmp != null) Triple(bmp, 1, null) else Triple(null, 0, "Не удалось декодировать изображение")
                    }
                    else -> Triple(null, 0, "Встроенный просмотр доступен для PDF и изображений")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Triple(null, 0, "Ошибка открытия файла (${e.javaClass.simpleName})")
            }
        }
        // Не вызываем recycle() синхронно, чтобы Compose не обратился к освобождённому Bitmap на текущем кадре.
        bitmap = loaded.first
        pageCount = loaded.second
        errorText = loaded.third
        isLoading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(attachment.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                        }
                    },
                    actions = {
                        IconButton(onClick = { ExportManager.openUri(context, attachment.uri, attachment.mimeType) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Открыть внешним приложением")
                        }
                    },
                )
            },
            bottomBar = {
                if (attachment.isPdf && pageCount > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0,
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Предыдущая страница")
                        }
                        Text(
                            text = "Страница ${pageIndex + 1} из $pageCount",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                        )
                        IconButton(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1,
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Следующая страница")
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(Color.Black.copy(alpha = 0.04f)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                when {
                    isLoading -> CircularProgressIndicator()
                    errorText != null -> EmptyStateCard(
                        title = errorText.orEmpty(),
                        modifier = Modifier.padding(24.dp),
                    )
                    bmp != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(attachment.localFile, pageIndex) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                        zoomScale = nextScale
                                        panOffset = if (nextScale <= 1.01f) Offset.Zero else panOffset + pan
                                    }
                                }
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = attachment.fileName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoomScale
                                        scaleY = zoomScale
                                        translationX = panOffset.x
                                        translationY = panOffset.y
                                    }
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White),
                            )
                        }
                    }
                }
            }
        }
    }
}
