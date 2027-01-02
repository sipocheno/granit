package ru.granit.diary

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.feature.onboarding.OnboardingScreen
import ru.granit.diary.navigation.DiaryRoute
import ru.granit.diary.navigation.GradesRoute
import ru.granit.diary.navigation.GranitNavHost
import ru.granit.diary.navigation.HomeworkRoute
import ru.granit.diary.navigation.SubjectRoute
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.ui.theme.GranitTheme

class MainActivity : ComponentActivity() {

    private val preferencesStore: UserPreferencesStore by inject()
    private val sessionStorage: SessionStorage by inject()
    private val pendingDeepLink = MutableStateFlow<NavKey?>(null)
    private val pendingAction = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialTab = extractTargetRoute(intent) ?: DiaryRoute
        pendingAction.value = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_ACTION)
        lifecycleScope.launch(Dispatchers.IO) {
            LessonAlarmScheduler.scheduleNext(applicationContext)
        }
        enableEdgeToEdge()
        setContent {
            val prefs by preferencesStore.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = SentinelLoadingPrefs,
            )
            val sessionState by sessionStorage.sessionFlow.collectAsStateWithLifecycle(
                initialValue = SentinelLoadingSession,
            )
            val deepLink by pendingDeepLink.collectAsStateWithLifecycle()
            val action by pendingAction.collectAsStateWithLifecycle()

            GranitTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColorEnabled,
                gradeColorScheme = prefs.gradeColorScheme,
                colorblindShapes = prefs.colorblindShapesEnabled,
            ) {
                val uiScope = rememberCoroutineScope()
                Surface(modifier = Modifier.fillMaxSize()) {
                    when {
                        sessionState === SentinelLoadingSession || prefs === SentinelLoadingPrefs -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                        !prefs.onboardingCompleted -> {
                            OnboardingScreen(
                                preferences = prefs,
                                onSelectGradeScheme = { scheme ->
                                    uiScope.launch { preferencesStore.setGradeColorScheme(scheme) }
                                },
                                onSetColorblindShapes = { enabled ->
                                    uiScope.launch { preferencesStore.setColorblindShapesEnabled(enabled) }
                                },
                                onSetWeekDays = { days ->
                                    uiScope.launch { preferencesStore.setWeekDays(days) }
                                },
                                onSetRoundingThreshold = { threshold ->
                                    uiScope.launch { preferencesStore.setRoundingThreshold(threshold) }
                                },
                                onComplete = {
                                    uiScope.launch { preferencesStore.setOnboardingCompleted(true) }
                                },
                            )
                        }
                        else -> {
                            GranitNavHost(
                                isAuthorized = sessionState?.isAuthorized == true,
                                initialTab = initialTab,
                                pendingDeepLink = deepLink,
                                onConsumeDeepLink = { pendingDeepLink.value = null },
                                pendingAction = action,
                                onConsumeAction = { pendingAction.value = null },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppClock.refreshNow()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractTargetRoute(intent)?.let { target ->
            pendingDeepLink.value = target
        }
        intent.getStringExtra(NotificationHelper.EXTRA_OPEN_ACTION)?.let { action ->
            pendingAction.value = action
        }
    }

    private fun extractTargetRoute(intent: Intent?): NavKey? {
        if (intent == null) return null
        val openSubjectId = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_ID)
        val openSubjectName = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_NAME)
        val openPeriodId = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_PERIOD_ID)
        val tabExtra = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        return when {
            !openSubjectId.isNullOrBlank() && !openSubjectName.isNullOrBlank() ->
                SubjectRoute(
                    subjectId = openSubjectId,
                    subjectName = openSubjectName,
                    periodId = openPeriodId,
                )
            tabExtra == NotificationHelper.TAB_GRADES -> GradesRoute
            tabExtra == NotificationHelper.TAB_HOMEWORK -> HomeworkRoute
            tabExtra == NotificationHelper.TAB_DIARY -> DiaryRoute
            else -> null
        }
    }
}

private val SentinelLoadingSession = ru.granit.diary.core.model.contract.SessionCredentials(
    cookies = emptyMap(),
    userAgent = "__loading__",
)

private val SentinelLoadingPrefs = UserPreferences()
