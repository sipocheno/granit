package ru.granit.diary.data

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Единый переиспользуемый источник текущего времени и даты приложения.
 * Автоматически обновляет `today` и `nowTime` на границе минуты и при переходе через полночь,
 * а также при вызове [refreshNow] (например, в `onResume`).
 */
object AppClock {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _nowTime = MutableStateFlow(LocalTime.now())
    val nowTime: StateFlow<LocalTime> = _nowTime.asStateFlow()

    init {
        scope.launch {
            while (true) {
                val now = LocalDateTime.now()
                refreshNow(now.toLocalDate(), now.toLocalTime())
                val nextMinute = now.plusMinutes(1).withSecond(0).withNano(50_000_000)
                val waitMs = Duration.between(now, nextMinute).toMillis().coerceIn(1_000L, 61_000L)
                delay(waitMs)
            }
        }
    }

    fun refreshNow(
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now(),
    ) {
        if (_today.value != date) _today.value = date
        _nowTime.value = time
    }
}
