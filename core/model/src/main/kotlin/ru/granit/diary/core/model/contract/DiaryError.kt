package ru.granit.diary.core.model.contract

/**
 * Типизированные ошибки работы с порталом СПб.
 * Истечение сессии ЕСИА не очищает локальный кэш Room.
 */
sealed interface DiaryError {
    data object SessionExpired : DiaryError
    data object NetworkUnavailable : DiaryError
    data object PortalMaintenance : DiaryError
    data class ParseError(val details: String? = null) : DiaryError
    data class Unknown(val message: String? = null) : DiaryError
}

/**
 * Результат операции с удалённым источником данных.
 */
sealed interface DiaryResult<out T> {
    data class Success<T>(val data: T) : DiaryResult<T>
    data class Failure(val error: DiaryError) : DiaryResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = (this as? Success)?.data
    fun errorOrNull(): DiaryError? = (this as? Failure)?.error
}

inline fun <T, R> DiaryResult<T>.map(transform: (T) -> R): DiaryResult<R> = when (this) {
    is DiaryResult.Success -> DiaryResult.Success(transform(data))
    is DiaryResult.Failure -> this
}

inline fun <T, R> DiaryResult<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (DiaryError) -> R,
): R = when (this) {
    is DiaryResult.Success -> onSuccess(data)
    is DiaryResult.Failure -> onFailure(error)
}
