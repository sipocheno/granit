package ru.granit.diary.feature.subject

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.AveragePoint
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.navigation.granitSharedBounds
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SubjectScreen(
    viewModel: SubjectViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalGradePalette.current
    var selectedForBulk by remember { mutableStateOf(emptySet<String>()) }
    var noteTargetGrade by remember { mutableStateOf<ru.granit.diary.core.model.entity.Grade?>(null) }
    val animatedAverage by animateFloatAsState(
        targetValue = (state.summary.average ?: 0.0).toFloat(),
        animationSpec = tween(durationMillis = 260),
        label = "average",
    )

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = state.subjectName,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.granitSharedBounds("subject_${state.subjectId}"),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (state.hasSimulation) {
                        TextButton(onClick = viewModel::resetSimulation) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(stringResource(R.string.action_reset))
                        }
                    }
                },
            )
        },
        bottomBar = {
            SimulatorBottomBar(
                selectedWeight = state.selectedWeight,
                onSelectWeight = viewModel::selectWeight,
                onAddGrade = viewModel::addVirtualGrade,
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Верхний блок: анимированный средний балл, прогноз и подсказка с правильным склонением
            item(key = "hero") {
                val avgPair = palette.forAverage(state.summary.average, state.roundingThreshold)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = if (state.summary.average != null) {
                                        DateFormatting.formatAverage(animatedAverage.toDouble())
                                    } else {
                                        "—"
                                    },
                                    style = MaterialTheme.typography.displaySmall.tabular().copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = avgPair.content,
                                )
                                Text(
                                    text = "Порог округления: ${DateFormatting.formatAverage(state.roundingThreshold)}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                state.officialFinal?.let { final ->
                                    val finalPair = palette.forGrade(final.value)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = finalPair.container,
                                    ) {
                                        Text(
                                            text = "Итог: ${final.rawValue}",
                                            style = MaterialTheme.typography.titleMedium.tabular().copy(
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = finalPair.content,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                state.summary.projectedFinal?.let { projected ->
                                    val projPair = palette.forGrade(projected)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (state.officialFinal != null) {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        } else {
                                            projPair.container
                                        },
                                    ) {
                                        Text(
                                            text = stringResource(R.string.subject_projected_final, projected),
                                            style = if (state.officialFinal != null) {
                                                MaterialTheme.typography.labelMedium.tabular()
                                            } else {
                                                MaterialTheme.typography.titleMedium.tabular().copy(
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            },
                                            color = if (state.officialFinal != null) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                projPair.content
                                            },
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.summary.hint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            // История итоговых оценок по четвертям/годам
            if (state.finalHistory.isNotEmpty()) {
                item(key = "final_history") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Динамика итоговых оценок",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            androidx.compose.foundation.lazy.LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(state.finalHistory, key = { "${it.periodId}_${it.finalGrade.estimateTypeCode.orEmpty()}_${it.finalGrade.rawValue}" }) { item ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        GradeBadge(
                                            rawValue = item.finalGrade.rawValue,
                                            numericValue = item.finalGrade.value,
                                            size = 36.dp,
                                        )
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Цель и план исправления
            item(key = "target_plan") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.ui_tsel_i_plan_ispravleniya),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            if (state.targetGrade != null) {
                                TextButton(onClick = { viewModel.setTargetGrade(null) }) {
                                    Text(stringResource(R.string.ui_ubrat))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 4, 3).forEach { goal ->
                                androidx.compose.material3.FilterChip(
                                    selected = state.targetGrade == goal,
                                    onClick = {
                                        viewModel.setTargetGrade(if (state.targetGrade == goal) null else goal)
                                    },
                                    label = { Text("Цель: $goal") },
                                )
                            }
                        }
                        val target = state.targetGrade
                        val avg = state.summary.average
                        if (target != null && avg != null) {
                            val offset = ru.granit.diary.core.model.calculator.GradeCalculator.normalizeOffset(state.roundingThreshold)
                            val goalAvg = (target - 1) + offset
                            val progress = (avg / goalAvg).toFloat().coerceIn(0f, 1f)
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = palette.forGrade(target).content,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            val planText = when {
                                avg >= goalAvg - 1e-9 -> "Цель «$target» уже достигнута (${DateFormatting.formatAverage(avg)} ≥ ${DateFormatting.formatAverage(goalAvg)})!"
                                else -> buildString {
                                    state.neededForTargetFives?.let { n5 ->
                                        append("Нужно ${ru.granit.diary.core.model.calculator.RussianPlural.fivesGenitive(n5)}")
                                    }
                                    val n4 = state.neededForTargetFours
                                    if (target == 4 && n4 != null && n4 != state.neededForTargetFives) {
                                        if (isNotEmpty()) append(" или ")
                                        append(ru.granit.diary.core.model.calculator.RussianPlural.foursGenitive(n4))
                                    }
                                    if (isNotEmpty()) append(" (порог ${DateFormatting.formatAverage(goalAvg)})")
                                    else append("До цели «$target» осталось поднять средний балл до ${DateFormatting.formatAverage(goalAvg)}")
                                }
                            }
                            Text(
                                text = planText,
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (avg < goalAvg - 1e-9 && state.recommendedWorkType != null) {
                                Text(
                                    text = "Быстрее всего влияет тип работы: «${state.recommendedWorkType}»",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            // Интерактивная сетка оценок (реальные + виртуальные)
            item(key = "grid") {
                val numericReal = state.grades.filter { it.isNumeric }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.subject_grades_grid_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = stringResource(R.string.subject_grades_grid_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (numericReal.isEmpty() && state.virtualGrades.isEmpty()) {
                            Text(
                                text = stringResource(R.string.subject_no_grades),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                numericReal.forEach { grade ->
                                    val excluded = grade.id in state.excludedGradeIds
                                    Box(contentAlignment = Alignment.TopEnd) {
                                        GradeBadge(
                                            rawValue = grade.rawValue,
                                            numericValue = grade.value,
                                            size = 40.dp,
                                            isExcluded = excluded,
                                            onClick = { viewModel.toggleExcludeRealGrade(grade.id) },
                                        )
                                        Text(
                                            text = WorkTypeWeights.formatWeight(grade.weight),
                                            style = MaterialTheme.typography.labelSmall.tabular().copy(
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = if (grade.weight > 1.0) {
                                                palette.forGrade(grade.value).content
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(horizontal = 2.dp),
                                        )
                                    }
                                }
                                state.virtualGrades.forEachIndexed { index, virtual ->
                                    Box(contentAlignment = Alignment.TopEnd) {
                                        GradeBadge(
                                            rawValue = virtual.value.toString(),
                                            numericValue = virtual.value,
                                            size = 40.dp,
                                            isVirtual = true,
                                            onClick = { viewModel.removeVirtualGradeAt(index) },
                                        )
                                        Text(
                                            text = WorkTypeWeights.formatWeight(virtual.weight),
                                            style = MaterialTheme.typography.labelSmall.tabular().copy(
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = if (virtual.weight > 1.0) {
                                                palette.forGrade(virtual.value).content
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(horizontal = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // График динамики среднего балла на Canvas
            if (state.chartPoints.size >= 2) {
                item(key = "chart") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.subject_chart_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            AverageDynamicsChart(
                                points = state.chartPoints,
                                roundingThreshold = state.roundingThreshold,
                                lineColor = MaterialTheme.colorScheme.primary,
                                thresholdColor = palette.five.content.copy(alpha = 0.5f),
                                gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                            )
                        }
                    }
                }
            }

            // Хронология оценок (долгий тап — мультивыбор веса, обычный тап — личная заметка/причина)
            item(key = "history_title") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (selectedForBulk.isNotEmpty()) {
                                "Выбрано: ${selectedForBulk.size}"
                            } else {
                                stringResource(R.string.subject_history_title)
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        if (selectedForBulk.isNotEmpty()) {
                            TextButton(onClick = { selectedForBulk = emptySet() }) {
                                Text("Снять")
                            }
                        }
                    }
                    if (selectedForBulk.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WorkTypeWeights.PRESET_WEIGHTS.forEach { w ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        viewModel.setGradesWeightBulk(selectedForBulk, w)
                                        selectedForBulk = emptySet()
                                    },
                                    label = { Text(WorkTypeWeights.formatWeight(w), style = MaterialTheme.typography.labelMedium.tabular()) },
                                )
                            }
                        }
                    }
                }
            }

            items(state.grades, key = { it.id }, contentType = { "subject_grade" }) { grade ->
                val isSelected = grade.id in selectedForBulk
                val personalNote = state.gradeNotes[grade.id].orEmpty()
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .combinedClickable(
                            onClick = {
                                if (selectedForBulk.isNotEmpty() && grade.isNumeric) {
                                    selectedForBulk = if (isSelected) selectedForBulk - grade.id else selectedForBulk + grade.id
                                } else {
                                    noteTargetGrade = grade
                                }
                            },
                            onLongClick = {
                                if (grade.isNumeric) {
                                    selectedForBulk = if (isSelected) selectedForBulk - grade.id else selectedForBulk + grade.id
                                }
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GradeBadge(
                            rawValue = grade.rawValue,
                            numericValue = grade.value,
                            size = 36.dp,
                            isExcluded = grade.id in state.excludedGradeIds,
                            onClick = if (grade.isNumeric) {
                                { viewModel.toggleExcludeRealGrade(grade.id) }
                            } else {
                                null
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = grade.workType ?: grade.attendanceLabel ?: "Оценка",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            )
                            grade.comment?.let { comment ->
                                Text(
                                    text = comment,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (personalNote.isNotBlank()) {
                                Text(
                                    text = "Заметка: $personalNote",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = DateFormatting.dayMonthShort(grade.date),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (grade.isNumeric) {
                                val isOverridden = grade.id in state.weightOverrides
                                Surface(
                                    onClick = { viewModel.cycleRealGradeWeight(grade.id) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (grade.weight > 1.0 || isOverridden) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ) {
                                    Text(
                                        text = WorkTypeWeights.formatWeight(grade.weight),
                                        style = MaterialTheme.typography.labelSmall.tabular().copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (grade.weight > 1.0 || isOverridden) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    noteTargetGrade?.let { g ->
        val initial = state.gradeNotes[g.id].orEmpty()
        var draft by remember(g.id, initial) { mutableStateOf(initial) }
        val quickReasons = listOf("Справка у врача", "Исправляю", "Пересдача", "Опечатка", "Забыл тетрадь")
        AlertDialog(
            onDismissRequest = { noteTargetGrade = null },
            title = { Text("Заметка к «${g.rawValue}» (${DateFormatting.dayMonthShort(g.date)})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Например: исправляю 22 января") },
                        minLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        quickReasons.forEach { reason ->
                            FilterChip(
                                selected = draft.contains(reason, ignoreCase = true),
                                onClick = {
                                    val parts = draft.split("·").map { it.trim() }.filter { it.isNotEmpty() }
                                    draft = if (parts.any { it.equals(reason, ignoreCase = true) }) {
                                        parts.filterNot { it.equals(reason, ignoreCase = true) }.joinToString(" · ")
                                    } else if (draft.isBlank()) {
                                        reason
                                    } else {
                                        "${draft.trim()} · $reason"
                                    }
                                },
                                label = { Text(reason, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveGradeNote(g.id, draft)
                        noteTargetGrade = null
                    },
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (initial.isNotBlank()) viewModel.saveGradeNote(g.id, "")
                        noteTargetGrade = null
                    },
                ) { Text(if (initial.isNotBlank()) "Удалить" else "Отмена") }
            },
        )
    }
}

@Composable
private fun SimulatorBottomBar(
    selectedWeight: Double,
    onSelectWeight: (Double) -> Unit,
    onAddGrade: (Int) -> Unit,
) {
    val palette = LocalGradePalette.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subject_weight_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 4.dp),
                )
                WorkTypeWeights.PRESET_WEIGHTS.forEach { w ->
                    val selected = kotlin.math.abs(selectedWeight - w) < 0.01
                    Surface(
                        onClick = { onSelectWeight(w) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.defaultMinSize(minWidth = 44.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = WorkTypeWeights.formatWeight(w),
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelMedium.tabular().copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(5, 4, 3, 2, 1).forEach { value ->
                    val pair = palette.forGrade(value)
                    Surface(
                        onClick = { onAddGrade(value) },
                        shape = RoundedCornerShape(14.dp),
                        color = pair.container,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "+$value",
                                style = MaterialTheme.typography.titleMedium.tabular().copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = pair.content,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AverageDynamicsChart(
    points: List<AveragePoint>,
    roundingThreshold: Double,
    lineColor: Color,
    thresholdColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val minVal = 2.0
        val maxVal = 5.0
        val padY = 12.dp.toPx()
        val padX = 8.dp.toPx()
        val chartW = (size.width - padX * 2).coerceAtLeast(1f)
        val chartH = (size.height - padY * 2).coerceAtLeast(1f)

        fun yFor(value: Double): Float {
            val norm = ((value - minVal) / (maxVal - minVal)).coerceIn(0.0, 1.0)
            return padY + (1.0 - norm).toFloat() * chartH
        }

        // Горизонтальная сетка для 3, 4, 5
        listOf(2.0, 3.0, 4.0, 5.0).forEach { level ->
            val y = yFor(level)
            drawLine(
                color = gridColor,
                start = Offset(padX, y),
                end = Offset(size.width - padX, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        // Пунктирная линия порога для пятёрки
        val offset = GradeCalculator.normalizeOffset(roundingThreshold)
        val fiveThresholdY = yFor(4.0 + offset)
        drawLine(
            color = thresholdColor,
            start = Offset(padX, fiveThresholdY),
            end = Offset(size.width - padX, fiveThresholdY),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
        )

        // Линия динамики среднего балла
        val path = Path()
        val stepX = if (points.size > 1) chartW / (points.size - 1) else 0f
        points.forEachIndexed { idx, point ->
            val x = padX + idx * stepX
            val y = yFor(point.average)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        points.forEachIndexed { idx, point ->
            val x = padX + idx * stepX
            val y = yFor(point.average)
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(x, y))
        }
    }
}
