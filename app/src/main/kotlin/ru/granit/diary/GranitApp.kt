package ru.granit.diary

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.di.allAppModules
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.sync.SyncScheduler

class GranitApp : Application() {

    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val preferencesStore: UserPreferencesStore by inject()
    private val notificationHelper: NotificationHelper by inject()

    override fun onCreate() {
        super.onCreate()
        ru.granit.diary.data.CrashReporter.install(this)
        ru.granit.diary.core.model.contract.ParseDiagnostics.install { source, field, errorType ->
            android.util.Log.w("GranitParse", "$source.$field: $errorType")
        }
        startKoin {
            androidContext(this@GranitApp)
            workManagerFactory()
            modules(allAppModules)
        }
        notificationHelper.ensureChannels()
        appScope.launch(Dispatchers.IO) {
            ru.granit.diary.data.ExportManager.pruneOldCache(this@GranitApp, maxAgeDays = 7)
            val prefs = preferencesStore.getPreferences()
            SyncScheduler.schedule(
                context = this@GranitApp,
                enabled = prefs.notificationsEnabled,
                intervalMinutes = prefs.syncIntervalMinutes,
            )
        }
    }
}
