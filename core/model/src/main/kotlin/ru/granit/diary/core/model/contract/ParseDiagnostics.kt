package ru.granit.diary.core.model.contract

/**
 * Обезличенный реестр сбоев парсинга (передаёт только источник, имя поля и тип ошибки —
 * никогда не логирует сырые значения, куки, токены или персональные данные).
 */
object ParseDiagnostics {
    @Volatile
    private var handler: ((source: String, field: String, errorType: String) -> Unit)? = null

    fun install(listener: (source: String, field: String, errorType: String) -> Unit) {
        handler = listener
    }

    fun report(source: String, field: String, error: Throwable) {
        handler?.invoke(source, field, error.javaClass.simpleName)
    }

    fun report(source: String, field: String, errorType: String) {
        handler?.invoke(source, field, errorType)
    }
}
