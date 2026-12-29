package ru.granit.diary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.android.ext.android.inject
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.navigation.DiaryRoute
import ru.granit.diary.navigation.GradesRoute
import ru.granit.diary.navigation.GranitNavHost
import ru.granit.diary.navigation.HomeworkRoute
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.ui.theme.GranitTheme

class MainActivity : ComponentActivity() {

    private val preferencesStore: UserPreferencesStore by inject()
    private val sessionStorage: SessionStorage by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tabExtra = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        val initialTab = when (tabExtra) {
            NotificationHelper.TAB_GRADES -> GradesRoute
            "homework" -> HomeworkRoute
            else -> DiaryRoute
        }
        enableEdgeToEdge()
        setContent {
            val prefs by preferencesStore.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val sessionState by sessionStorage.sessionFlow.collectAsStateWithLifecycle(
                initialValue = SentinelLoadingSession,
            )

            GranitTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColorEnabled,
                gradeColorScheme = prefs.gradeColorScheme,
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (sessionState === SentinelLoadingSession) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    } else {
                        GranitNavHost(
                            isAuthorized = sessionState?.isAuthorized == true,
                            initialTab = initialTab,
                        )
                    }
                }
            }
        }
    }
}

private val SentinelLoadingSession = ru.granit.diary.core.model.contract.SessionCredentials(
    cookies = emptyMap(),
    userAgent = "__loading__",
)
