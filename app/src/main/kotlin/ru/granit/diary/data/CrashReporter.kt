package ru.granit.diary.data

import android.content.Context
import android.os.Build
import java.io.File
import java.util.IdentityHashMap
import java.net.URLEncoder
import java.time.Instant
import ru.granit.diary.BuildConfig

/**
 * Локальный перехватчик падений без отправки данных на сторонние серверы.
 * Сохраняет обезличенный stack trace последнего краша в `filesDir/crashes/last_crash.txt`,
 * чтобы пользователь мог приложить его к отчёту об ошибке.
 */
object CrashReporter {
    private const val CRASH_DIR = "crashes"
    private const val CRASH_FILE = "last_crash_v2.txt"
    private const val MAX_REPORT_CHARS = 12_000
    private const val GITHUB_NEW_ISSUE_URL = "https://github.com/sipocheno/granit/issues/new"

    internal fun safeStack(throwable: Throwable): String = buildString {
        val seen = IdentityHashMap<Throwable, Boolean>()
        var cause: Throwable? = throwable
        while (cause != null && seen.put(cause, true) == null && length < MAX_REPORT_CHARS) {
            appendLine(cause.javaClass.name)
            for (frame in cause.stackTrace) {
                if (length >= MAX_REPORT_CHARS) break
                appendLine("  ${frame.className}.${frame.methodName}:${frame.lineNumber}")
            }
            cause = cause.cause
        }
    }.take(MAX_REPORT_CHARS)

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrash(appContext, throwable)
            } catch (_: Exception) {
                // Не мешаем стандартной обработке сбоя
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun writeCrash(context: Context, throwable: Throwable) {
        val report = buildString {
            appendLine("time: ${Instant.now()}")
            appendLine("app: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("---")
            append(safeStack(throwable))
        }
        val dir = File(context.filesDir, CRASH_DIR).apply { mkdirs() }
        File(dir, CRASH_FILE).writeText(report, Charsets.UTF_8)
    }

    fun readLastCrash(context: Context): String? {
        val file = File(File(context.filesDir, CRASH_DIR), CRASH_FILE)
        return if (file.isFile) {
            try {
                file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    fun clearLastCrash(context: Context) {
        val file = File(File(context.filesDir, CRASH_DIR), CRASH_FILE)
        if (file.exists()) file.delete()
        File(file.parentFile, "last_crash.txt").delete()
    }

    fun buildGithubIssueUrl(context: Context): String {
        val lastCrash = readLastCrash(context)?.take(2_500)
        val body = buildString {
            appendLine("## Описание проблемы")
            appendLine("(опишите, что произошло и как воспроизвести)")
            appendLine()
            appendLine("## Окружение")
            appendLine("- Версия: `${BuildConfig.VERSION_NAME}` (${BuildConfig.VERSION_CODE})")
            appendLine("- Android: `${Build.VERSION.RELEASE}` (API `${Build.VERSION.SDK_INT}`)")
            appendLine("- Устройство: `${Build.MANUFACTURER} ${Build.MODEL}`")
            if (lastCrash != null) {
                appendLine()
                appendLine("## Последний сбой")
                appendLine("```text")
                appendLine(lastCrash)
                appendLine("```")
            }
        }
        val encodedTitle = URLEncoder.encode("[Баг] ", Charsets.UTF_8.name())
        val encodedBody = URLEncoder.encode(body, Charsets.UTF_8.name())
        return "$GITHUB_NEW_ISSUE_URL?title=$encodedTitle&body=$encodedBody"
    }
}
