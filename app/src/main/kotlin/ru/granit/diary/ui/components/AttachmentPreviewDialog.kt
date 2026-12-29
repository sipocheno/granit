package ru.granit.diary.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.DisposableEffect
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

    DisposableEffect(attachment.localFile) {
        onDispose {
            bitmap?.recycle()
        }
    }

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
                                    val scale = (1280f / page.width.coerceAtLeast(1)).coerceIn(1f, 3f)
                                    val bmp = Bitmap.createBitmap(
                                        (page.width * scale).toInt(),
                                        (page.height * scale).toInt(),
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
                        val bmp = BitmapFactory.decodeFile(attachment.localFile.absolutePath)
                        if (bmp != null) Triple(bmp, 1, null) else Triple(null, 0, "Не удалось декодировать изображение")
                    }
                    else -> Triple(null, 0, "Встроенный просмотр доступен для PDF и изображений")
                }
            } catch (e: Exception) {
                Triple(null, 0, "Ошибка открытия файла (${e.javaClass.simpleName})")
            }
        }
        bitmap?.recycle()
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
                when {
                    isLoading -> CircularProgressIndicator()
                    errorText != null -> EmptyStateCard(
                        title = errorText.orEmpty(),
                        modifier = Modifier.padding(24.dp),
                    )
                    bitmap != null -> {
                        val bmp = bitmap!!
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = attachment.fileName,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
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
