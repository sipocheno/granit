package ru.granit.diary.feature.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiarySearchHit
import ru.granit.diary.ui.components.EmptyStateCard
import ru.granit.diary.ui.theme.tabular
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiarySearchSheet(
    resultQuery: String,
    isSearching: Boolean,
    searchFailed: Boolean,
    onRetry: () -> Unit,
    results: List<DiarySearchHit>,
    onQueryChange: (String) -> Unit,
    onSelectHit: (DiarySearchHit) -> Unit,
    onDismiss: () -> Unit,
) {
    // Возвращаем введённый текст клавиатуре сразу, пока состояние дневника обновляется в фоне.
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(resultQuery, TextRange(resultQuery.length)))
    }
    val query = input.text.trim()
    LaunchedEffect(Unit) { onQueryChange(query) }
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.shortcut_search_long),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            OutlinedTextField(
                value = input,
                onValueChange = { value ->
                    input = value
                    onQueryChange(value.text.trim())
                },
                placeholder = { Text(stringResource(R.string.ui_temy_dz_zametki_kommentarii)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            if (query.length < 2) {
                EmptyStateCard(
                    title = stringResource(R.string.diary_search_minimum),
                    subtitle = stringResource(R.string.diary_search_scope),
                )
            } else if (query != resultQuery || isSearching) {
                Text(stringResource(R.string.diary_search_in_progress))
            } else if (searchFailed) {
                Text(stringResource(R.string.diary_search_failed))
                androidx.compose.material3.TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.ui_povtorit))
                }
            } else if (results.isEmpty()) {
                EmptyStateCard(title = stringResource(R.string.diary_search_empty))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(results, key = { it.id }, contentType = { "search_hit" }) { hit ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectHit(hit) },
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${hit.subjectName} · ${hit.kind.label}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    hit.date?.let { d ->
                                        Text(
                                            text = DateFormatting.dayMonthShort(d),
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                val highlightBg = MaterialTheme.colorScheme.primaryContainer
                                val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
                                val q = query
                                val annotated = if (q.length >= 2) {
                                    buildAnnotatedString {
                                        append(hit.snippet)
                                        var idx = hit.snippet.indexOf(q, ignoreCase = true)
                                        while (idx >= 0) {
                                            addStyle(
                                                SpanStyle(
                                                    background = highlightBg,
                                                    color = highlightFg,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                start = idx,
                                                end = (idx + q.length).coerceAtMost(hit.snippet.length),
                                            )
                                            idx = hit.snippet.indexOf(q, startIndex = idx + q.length, ignoreCase = true)
                                        }
                                    }
                                } else {
                                    buildAnnotatedString { append(hit.snippet) }
                                }
                                Text(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
