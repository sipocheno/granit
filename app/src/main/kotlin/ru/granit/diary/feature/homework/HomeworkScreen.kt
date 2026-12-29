package ru.granit.diary.feature.homework

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import ru.granit.diary.ui.theme.LocalGradePalette
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.ui.components.StatusBanner
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeworkScreen(
    viewModel: HomeworkViewModel,
    onOpenSettings: () -> Unit,
    onOpenAuth: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var subjectMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = stringResource(R.string.homework_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = viewModel::openAddDialog,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.homework_add_title))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Общая полоса прокрутки по дням
            if (state.dayStripDates.isNotEmpty()) {
                val today = remember { LocalDate.now() }
                ru.granit.diary.ui.components.HorizontalDayStrip(
                    dates = state.dayStripDates,
                    selectedDate = state.selectedDate,
                    today = today,
                    onSelectDate = viewModel::selectDate,
                    secondaryDotDates = state.datesWithUndoneHomework,
                    autoScrollToTarget = today,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    FilterChip(
                        selected = state.selectedDate == null && state.filter == HomeworkFilter.ACTIVE,
                        onClick = { viewModel.selectFilter(HomeworkFilter.ACTIVE) },
                        label = { Text(stringResource(R.string.homework_filter_active)) },
                    )
                }
                item {
                    val overdueLabel = if (state.overdueCount > 0) {
                        "Просроченные (${state.overdueCount})"
                    } else {
                        "Просроченные"
                    }
                    FilterChip(
                        selected = state.selectedDate == null && state.filter == HomeworkFilter.OVERDUE,
                        onClick = { viewModel.selectFilter(HomeworkFilter.OVERDUE) },
                        label = { Text(overdueLabel) },
                    )
                }
                item {
                    FilterChip(
                        selected = state.selectedDate == null && state.filter == HomeworkFilter.DONE,
                        onClick = { viewModel.selectFilter(HomeworkFilter.DONE) },
                        label = { Text(stringResource(R.string.homework_filter_done)) },
                    )
                }
                item {
                    Box {
                        val selectedLabel = state.subjects
                            .firstOrNull { it.id == state.selectedSubjectId }?.name
                            ?: stringResource(R.string.homework_filter_subject)
                        FilterChip(
                            selected = state.selectedSubjectId != null,
                            onClick = { subjectMenuExpanded = true },
                            label = { Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = {
                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                        DropdownMenu(
                            expanded = subjectMenuExpanded,
                            onDismissRequest = { subjectMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.homework_all_subjects)) },
                                onClick = {
                                    viewModel.selectSubject(null)
                                    subjectMenuExpanded = false
                                },
                            )
                            state.subjects.forEach { subject ->
                                DropdownMenuItem(
                                    text = { Text(subject.name) },
                                    onClick = {
                                        viewModel.selectSubject(subject.id)
                                        subjectMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            StatusBanner(
                error = state.syncError,
                lastSyncEpochMillis = state.lastSyncEpochMillis,
                onReLogin = onOpenAuth,
            )

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f),
            ) {
                if (state.groupedByDate.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ru.granit.diary.ui.components.EmptyStateCard(
                            title = stringResource(R.string.homework_empty),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.groupedByDate.forEach { (date, items) ->
                            stickyHeader(key = "header-$date") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = DateFormatting.homeworkSectionHeader(date),
                                        style = MaterialTheme.typography.labelLarge.tabular().copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                            }
                            items(items, key = { it.id }) { hw ->
                                HomeworkItemCard(
                                    homework = hw,
                                    downloadingAttachmentId = state.downloadingAttachmentId,
                                    onDownloadAttachment = viewModel::downloadAndOpenAttachment,
                                    onToggle = { checked -> viewModel.toggleCompleted(hw.id, checked) },
                                    onDelete = if (hw.isPersonal) {
                                        { viewModel.deletePersonalHomework(hw.id) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.isAddDialogOpen) {
        AddPersonalHomeworkSheet(
            subjects = state.subjects.ifEmpty {
                listOf(SubjectOption("other", "Общее"))
            },
            onDismiss = viewModel::closeAddDialog,
            onSave = viewModel::addPersonalHomework,
        )
    }

    state.previewAttachment?.let { preview ->
        ru.granit.diary.ui.components.AttachmentPreviewDialog(
            attachment = preview,
            onDismiss = viewModel::dismissAttachmentPreview,
        )
    }
}

@Composable
private fun HomeworkItemCard(
    homework: Homework,
    downloadingAttachmentId: String?,
    onDownloadAttachment: (ru.granit.diary.core.model.entity.Attachment) -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val alpha by animateFloatAsState(
        targetValue = if (homework.isCompleted) 0.56f else 1f,
        label = "hwAlpha",
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(
                checked = homework.isCompleted,
                onCheckedChange = onToggle,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(ru.granit.diary.ui.theme.SubjectColors.colorFor(homework.subjectName)),
                    )
                    Text(
                        text = homework.subjectName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (homework.isPersonal) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.homework_personal_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                    if (homework.attachments.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    text = homework.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (homework.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (homework.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    homework.attachments.forEach { file ->
                        val loading = downloadingAttachmentId == file.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = { onDownloadAttachment(file) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AttachFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = if (loading) "Загрузка: ${file.title}" else file.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPersonalHomeworkSheet(
    subjects: List<SubjectOption>,
    onDismiss: () -> Unit,
    onSave: (SubjectOption, LocalDate, String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var selectedSubject by remember { mutableStateOf(subjects.first()) }
    var subjectMenuOpen by remember { mutableStateOf(false) }
    var selectedDate by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
    var text by remember { mutableStateOf("") }

    val quickDates = remember {
        val today = LocalDate.now()
        (0..4).map { today.plusDays(it.toLong()) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.homework_add_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )

            Box {
                OutlinedButton(
                    onClick = { subjectMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(selectedSubject.name, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = subjectMenuOpen,
                    onDismissRequest = { subjectMenuOpen = false },
                ) {
                    subjects.forEach { subject ->
                        DropdownMenuItem(
                            text = { Text(subject.name) },
                            onClick = {
                                selectedSubject = subject
                                subjectMenuOpen = false
                            },
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickDates) { date ->
                    FilterChip(
                        selected = date == selectedDate,
                        onClick = { selectedDate = date },
                        label = { Text(DateFormatting.weekdayAndDate(date)) },
                    )
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.homework_add_text)) },
                placeholder = { Text(stringResource(R.string.homework_add_text_hint)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            )

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onSave(selectedSubject, selectedDate, text) },
                enabled = text.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}
