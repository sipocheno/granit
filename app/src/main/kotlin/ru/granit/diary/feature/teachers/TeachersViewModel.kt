package ru.granit.diary.feature.teachers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.data.DiaryRepository

data class TeachersUiState(
    val teachers: List<Teacher> = emptyList(),
    val query: String = "",
    val isRefreshing: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TeachersViewModel(
    private val repository: DiaryRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _isRefreshing = MutableStateFlow(false)

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    private val teachersFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeTeachers(id)
    }

    val uiState: StateFlow<TeachersUiState> = combine(
        teachersFlow,
        _query,
        _isRefreshing,
    ) { teachers, query, refreshing ->
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            teachers
        } else {
            teachers.filter { t ->
                q in t.fullName.lowercase() ||
                    t.positionName?.lowercase()?.contains(q) == true ||
                    t.subjects.any { q in it.lowercase() }
            }
        }
        TeachersUiState(
            teachers = filtered,
            query = query,
            isRefreshing = refreshing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TeachersUiState(),
    )

    init {
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                if (studentId != null && uiState.value.teachers.isEmpty()) {
                    repository.syncTeachers(studentId)
                }
            }
        }
    }

    fun updateQuery(query: String) {
        _query.value = query
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            _isRefreshing.value = true
            repository.syncTeachers(studentId)
            _isRefreshing.value = false
        }
    }
}
