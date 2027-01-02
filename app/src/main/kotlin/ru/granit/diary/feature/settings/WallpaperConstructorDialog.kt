package ru.granit.diary.feature.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.core.storage.prefs.WallpaperPrefsState
import ru.granit.diary.data.ScheduleImageOrientation
import ru.granit.diary.data.WallpaperOptions
import ru.granit.diary.data.WallpaperTheme
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R

/**
 * Полноэкранный конструктор и предпросмотр обоев расписания с перетаскиванием и pinch-to-zoom.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WallpaperConstructorDialog(
    accentColorArgb: Int,
    renderPreview: suspend (WallpaperOptions) -> Bitmap?,
    onExport: (WallpaperOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val appStateStore = koinInject<AppStateStore>()
    val scope = rememberCoroutineScope()
    var theme by remember { mutableStateOf(WallpaperTheme.DARK) }
    var orientation by remember { mutableStateOf(ScheduleImageOrientation.VERTICAL) }
    var useNextWeek by remember { mutableStateOf(false) }
    var showRooms by remember { mutableStateOf(true) }
    var showTeachers by remember { mutableStateOf(false) }
    var showTimes by remember { mutableStateOf(true) }
    var highlightToday by remember { mutableStateOf(true) }
    var prefsLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val saved = appStateStore.getWallpaperState()
        WallpaperTheme.entries.firstOrNull { it.name == saved.themeName }?.let { theme = it }
        ScheduleImageOrientation.entries.firstOrNull { it.name == saved.orientationName }?.let { orientation = it }
        useNextWeek = saved.useNextWeek
        showRooms = saved.showRooms
        showTeachers = saved.showTeachers
        showTimes = saved.showTimes
        highlightToday = saved.highlightToday
        prefsLoaded = true
    }

    val options = WallpaperOptions(
        orientation = orientation,
        theme = theme,
        accentColorArgb = accentColorArgb,
        useNextWeek = useNextWeek,
        showRooms = showRooms,
        showTeachers = showTeachers,
        showTimes = showTimes,
        highlightToday = highlightToday,
    )

    val overflowMessage = stringResource(R.string.wallpaper_overflow_error)
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var isRendering by remember { mutableStateOf(true) }
    var scale by remember(orientation) { mutableFloatStateOf(1f) }
    var offset by remember(orientation) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(options, prefsLoaded) {
        if (!prefsLoaded) return@LaunchedEffect
        isRendering = true
        previewError = null
        previewBitmap = try {
            renderPreview(options)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            previewError = overflowMessage
            null
        }
        isRendering = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.ui_oboi_raspisaniya)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть")
                        }
                    },
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = !useNextWeek, onClick = { useNextWeek = false }, label = { Text(stringResource(R.string.ui_tekuschaya)) })
                            FilterChip(selected = useNextWeek, onClick = { useNextWeek = true }, label = { Text(stringResource(R.string.ui_sleduyuschaya)) })
                            ScheduleImageOrientation.entries.forEach { o ->
                                FilterChip(selected = orientation == o, onClick = { orientation = o }, label = { Text(o.label) })
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WallpaperTheme.entries.forEach { t ->
                                FilterChip(selected = theme == t, onClick = { theme = t }, label = { Text(t.label) })
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = showTimes, onClick = { showTimes = !showTimes }, label = { Text(stringResource(R.string.ui_vremya)) })
                            FilterChip(selected = showRooms, onClick = { showRooms = !showRooms }, label = { Text(stringResource(R.string.ui_kabinety)) })
                            FilterChip(selected = showTeachers, onClick = { showTeachers = !showTeachers }, label = { Text(stringResource(R.string.tab_teachers)) })
                            FilterChip(selected = highlightToday, onClick = { highlightToday = !highlightToday }, label = { Text(stringResource(R.string.action_today)) })
                        }
                        Button(
                            onClick = {
                                val snapshot = WallpaperPrefsState(
                                    themeName = theme.name,
                                    orientationName = orientation.name,
                                    useNextWeek = useNextWeek,
                                    showRooms = showRooms,
                                    showTeachers = showTeachers,
                                    showTimes = showTimes,
                                    highlightToday = highlightToday,
                                )
                                scope.launch {
                                    appStateStore.saveWallpaperState(snapshot)
                                    onDismiss()
                                    onExport(options)
                                }
                            },
                            enabled = previewBitmap != null && !isRendering,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.ui_sohranit_ustanovit))
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(Color.Black.copy(alpha = 0.08f))
                    .pointerInput(orientation) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale <= 1.01f) Offset.Zero else offset + pan
                        }
                    }
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                val errorText = previewError
                when {
                    isRendering && bmp == null -> CircularProgressIndicator()
                    errorText != null -> Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    bmp == null -> Text(
                        text = stringResource(R.string.ui_net_urokov_na_vybrannuyu_nedelyu_dly),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Предпросмотр обоев расписания",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                }
                                .clip(RoundedCornerShape(16.dp)),
                        )
                        if (isRendering) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}
