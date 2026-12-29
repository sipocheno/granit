package ru.granit.diary.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.widget.WidgetUpdater

/**
 * Обработчик кнопки «Выполнено» прямо из уведомления о новом ДЗ.
 */
class HomeworkNotificationActionReceiver : BroadcastReceiver(), KoinComponent {
    private val repository: DiaryRepository by inject()

    override fun onReceive(context: Context, intent: Intent?) {
        val hwId = intent?.getStringExtra(EXTRA_HOMEWORK_ID) ?: return
        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, NotificationHelper.NOTIFICATION_ID_HOMEWORK)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                repository.toggleHomeworkCompleted(hwId, true)
                NotificationManagerCompat.from(context).cancel(notifId)
                WidgetUpdater.refreshAll(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_HOMEWORK_ID = "extra_homework_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
