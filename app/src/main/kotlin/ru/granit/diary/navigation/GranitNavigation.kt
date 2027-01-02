package ru.granit.diary.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import ru.granit.diary.R
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.feature.analytics.AnalyticsScreen
import ru.granit.diary.feature.auth.AuthScreen
import ru.granit.diary.feature.diary.DiaryScreen
import ru.granit.diary.feature.grades.GradesScreen
import ru.granit.diary.feature.homework.HomeworkScreen
import ru.granit.diary.feature.settings.SettingsScreen
import ru.granit.diary.feature.subject.SubjectScreen
import ru.granit.diary.feature.teachers.TeachersScreen
import ru.granit.diary.sync.NotificationHelper

@Serializable
data class AuthRoute(
    val pickStudentOnly: Boolean = false,
    val isReLogin: Boolean = false,
) : NavKey

@Serializable
data object MainShellRoute : NavKey

@Serializable
data object DiaryRoute : NavKey

@Serializable
data object GradesRoute : NavKey

@Serializable
data object HomeworkRoute : NavKey

@Serializable
data object TeachersRoute : NavKey

@Serializable
data object AnalyticsRoute : NavKey

@Serializable
data class SubjectRoute(
    val subjectId: String,
    val subjectName: String,
    val periodId: String? = null,
) : NavKey

@Serializable
data object SettingsRoute : NavKey

private enum class MainTab(
    val route: NavKey,
    val labelRes: Int,
    val icon: ImageVector,
) {
    DIARY(DiaryRoute, R.string.tab_diary, Icons.Rounded.CalendarToday),
    GRADES(GradesRoute, R.string.tab_grades, Icons.Rounded.Grade),
    HOMEWORK(HomeworkRoute, R.string.tab_homework, Icons.AutoMirrored.Rounded.Assignment),
    TEACHERS(TeachersRoute, R.string.tab_teachers, Icons.Rounded.People),
    ANALYTICS(AnalyticsRoute, R.string.tab_analytics, Icons.Rounded.Analytics);

    companion object {
        fun fromRoute(route: NavKey?): MainTab? = entries.firstOrNull { it.route == route }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun GranitNavHost(
    isAuthorized: Boolean,
    initialTab: NavKey = DiaryRoute,
    pendingDeepLink: NavKey? = null,
    onConsumeDeepLink: () -> Unit = {},
    pendingAction: String? = null,
    onConsumeAction: () -> Unit = {},
) {
    val preferencesStore = koinInject<UserPreferencesStore>()
    val preferences by preferencesStore.preferencesFlow.collectAsStateWithLifecycle(
        initialValue = UserPreferences(),
    )
    val baseTabs = if (preferences.advancedModeEnabled) {
        MainTab.entries
    } else {
        MainTab.entries.filter { it != MainTab.TEACHERS }
    }
    var temporaryHomework by remember { mutableStateOf(false) }
    val visibleTabs = if (preferences.advancedModeEnabled) {
        baseTabs.filter { tab ->
            tab == MainTab.DIARY ||
                tab == MainTab.GRADES ||
                tab.name !in preferences.hiddenTabs ||
                (tab == MainTab.HOMEWORK && (temporaryHomework || pendingAction == NotificationHelper.ACTION_ADD_HOMEWORK))
        }
    } else {
        baseTabs
    }

    val startKeys: Array<NavKey> = when {
        !isAuthorized -> arrayOf(AuthRoute())
        initialTab is SubjectRoute -> arrayOf(MainShellRoute, initialTab)
        else -> arrayOf(MainShellRoute)
    }
    val backStack = rememberNavBackStack(*startKeys)
    var selectedTabName by rememberSaveable {
        mutableStateOf((MainTab.fromRoute(initialTab) ?: MainTab.DIARY).name)
    }
    val rawSelectedTab = MainTab.valueOf(selectedTabName)
    val selectedTab = if (rawSelectedTab in visibleTabs) rawSelectedTab else MainTab.DIARY
    val tabStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(isAuthorized) {
        if (!isAuthorized && backStack.lastOrNull() !is AuthRoute) {
            selectedTabName = MainTab.DIARY.name
            backStack.clear()
            backStack.add(AuthRoute())
        }
    }

    LaunchedEffect(visibleTabs, rawSelectedTab) {
        if (rawSelectedTab != MainTab.HOMEWORK) temporaryHomework = false
        if (rawSelectedTab !in visibleTabs) {
            selectedTabName = MainTab.DIARY.name
        }
    }

    LaunchedEffect(pendingDeepLink, isAuthorized) {
        val target = pendingDeepLink ?: return@LaunchedEffect
        if (!isAuthorized) {
            onConsumeDeepLink()
            return@LaunchedEffect
        }
        val tabTarget = MainTab.fromRoute(target)
        if (target is SubjectRoute) {
            if (backStack.lastOrNull() != target) {
                if (backStack.none { it == MainShellRoute }) {
                    backStack.clear()
                    backStack.add(MainShellRoute)
                }
                val existing = backStack.indexOf(target)
                if (existing < 0) {
                    backStack.add(target)
                } else {
                    while (backStack.lastIndex > existing) backStack.removeLastOrNull()
                }
            }
        } else if (tabTarget != null) {
            selectedTabName = tabTarget.name
            backStack.clear()
            backStack.add(MainShellRoute)
        }
        onConsumeDeepLink()
    }

    LaunchedEffect(pendingAction, isAuthorized) {
        if (!isAuthorized || pendingAction == null) return@LaunchedEffect
        when (pendingAction) {
            NotificationHelper.ACTION_SEARCH -> {
                selectedTabName = MainTab.DIARY.name
                while (backStack.size > 1) backStack.removeLastOrNull()
            }
            NotificationHelper.ACTION_ADD_HOMEWORK -> {
                temporaryHomework = true
                selectedTabName = MainTab.HOMEWORK.name
                while (backStack.size > 1) backStack.removeLastOrNull()
            }
        }
    }

    fun pushUnique(route: NavKey) {
        if (backStack.lastOrNull() != route) backStack.add(route)
    }

    val currentKey = backStack.lastOrNull()
    val showBottomBar = currentKey == MainShellRoute

    BackHandler(enabled = showBottomBar && selectedTab != MainTab.DIARY) {
        selectedTabName = MainTab.DIARY.name
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isNarrow = maxWidth < 380.dp
        val useRail = maxWidth >= 840.dp
        Scaffold(
            bottomBar = {
                if (showBottomBar && !useRail) {
                    NavigationBar {
                        visibleTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTabName = tab.name },
                                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = if (isNarrow) 10.sp else 12.sp,
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (showBottomBar && !useRail) innerPadding.calculateBottomPadding() else 0.dp),
            ) {
                if (showBottomBar && useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                    ) {
                        Spacer(Modifier.weight(1f))
                        visibleTabs.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTabName = tab.name },
                                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                val quickFade: ContentTransform =
                    fadeIn(animationSpec = tween(140)) togetherWith fadeOut(animationSpec = tween(110))
                val pushSlide: ContentTransform =
                    (slideInHorizontally(tween(220)) { it / 6 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(180)) { -it / 10 } + fadeOut(tween(130)))
                val popSlide: ContentTransform =
                    (slideInHorizontally(tween(200)) { -it / 10 } + fadeIn(tween(160))) togetherWith
                        (slideOutHorizontally(tween(200)) { it / 6 } + fadeOut(tween(140)))
                SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                        NavDisplay(
                            backStack = backStack,
                            onBack = {
                                if (backStack.size > 1) {
                                    backStack.removeLastOrNull()
                                }
                            },
                            transitionSpec = {
                                val dest = targetState.key
                                if (dest is SubjectRoute || dest is SettingsRoute) pushSlide else quickFade
                            },
                            popTransitionSpec = {
                                val src = initialState.key
                                if (src is SubjectRoute || src is SettingsRoute) popSlide else quickFade
                            },
                            predictivePopTransitionSpec = { popSlide },
                            entryDecorators = listOf(
                                rememberSaveableStateHolderNavEntryDecorator(),
                                rememberViewModelStoreNavEntryDecorator(),
                            ),
                            entryProvider = entryProvider {
                                entry<AuthRoute> { route ->
                                    AuthScreen(
                                        viewModel = koinViewModel(),
                                        pickStudentOnly = route.pickStudentOnly,
                                        onAuthenticated = {
                                            selectedTabName = MainTab.DIARY.name
                                            backStack.clear()
                                            backStack.add(MainShellRoute)
                                        },
                                        onCancel = if (route.pickStudentOnly || route.isReLogin) {
                                            { backStack.removeLastOrNull() }
                                        } else {
                                            null
                                        },
                                    )
                                }
                                entry<MainShellRoute> {
                                    val diaryVm: ru.granit.diary.feature.diary.DiaryViewModel = koinViewModel()
                                    val gradesVm: ru.granit.diary.feature.grades.GradesViewModel = koinViewModel()
                                    val hwVm: ru.granit.diary.feature.homework.HomeworkViewModel = koinViewModel()
                                    val teachersVm: ru.granit.diary.feature.teachers.TeachersViewModel = koinViewModel()
                                    val analyticsVm: ru.granit.diary.feature.analytics.AnalyticsViewModel = koinViewModel()

                                    LaunchedEffect(temporaryHomework, pendingAction) {
                                        if (temporaryHomework && pendingAction != NotificationHelper.ACTION_ADD_HOMEWORK) {
                                            hwVm.isAddOpen.first { !it }
                                            temporaryHomework = false
                                        }
                                    }
                                    LaunchedEffect(pendingAction) {
                                        when (pendingAction) {
                                            NotificationHelper.ACTION_SEARCH -> {
                                                diaryVm.openSearch()
                                                onConsumeAction()
                                            }
                                            NotificationHelper.ACTION_ADD_HOMEWORK -> {
                                                hwVm.openAddDialog()
                                                onConsumeAction()
                                            }
                                        }
                                    }

                                    // Вкладки живут внутри MainShellRoute, поэтому скролл, фильтры и ViewModel сохраняются при переключении.
                                    tabStateHolder.SaveableStateProvider(key = selectedTab.name) {
                                        when (selectedTab) {
                                            MainTab.DIARY -> DiaryScreen(
                                                viewModel = diaryVm,
                                                isWideScreen = useRail,
                                                onOpenSettings = { pushUnique(SettingsRoute) },
                                                onOpenAuth = { pushUnique(AuthRoute(isReLogin = true)) },
                                                onOpenSubject = { id, name, periodId ->
                                                    backStack.add(SubjectRoute(id, name, periodId))
                                                },
                                            )
                                            MainTab.GRADES -> CompositionLocalProvider(
                                                LocalGranitAnimatedScope provides androidx.navigation3.ui.LocalNavAnimatedContentScope.current,
                                            ) {
                                                GradesScreen(
                                                    viewModel = gradesVm,
                                                    onOpenSettings = { pushUnique(SettingsRoute) },
                                                    onOpenAuth = { pushUnique(AuthRoute(isReLogin = true)) },
                                                    onOpenSubject = { id, name, periodId ->
                                                        backStack.add(SubjectRoute(id, name, periodId))
                                                    },
                                                )
                                            }
                                            MainTab.HOMEWORK -> HomeworkScreen(
                                                viewModel = hwVm,
                                                onOpenSettings = { pushUnique(SettingsRoute) },
                                                onOpenAuth = { pushUnique(AuthRoute(isReLogin = true)) },
                                            )
                                            MainTab.TEACHERS -> TeachersScreen(
                                                viewModel = teachersVm,
                                                onOpenSettings = { pushUnique(SettingsRoute) },
                                                onOpenSubject = { id, name, periodId ->
                                                    backStack.add(SubjectRoute(id, name, periodId))
                                                },
                                            )
                                            MainTab.ANALYTICS -> AnalyticsScreen(
                                                viewModel = analyticsVm,
                                                onOpenSettings = { pushUnique(SettingsRoute) },
                                                onOpenAuth = { pushUnique(AuthRoute(isReLogin = true)) },
                                                onOpenSubject = { id, name, periodId ->
                                                    backStack.add(SubjectRoute(id, name, periodId))
                                                },
                                            )
                                        }
                                    }
                                }
                                entry<SubjectRoute> { route ->
                                    CompositionLocalProvider(
                                        LocalGranitAnimatedScope provides androidx.navigation3.ui.LocalNavAnimatedContentScope.current,
                                    ) {
                                        SubjectScreen(
                                            viewModel = koinViewModel(
                                                parameters = { parametersOf(route.subjectId, route.subjectName, route.periodId) },
                                            ),
                                            onBack = { backStack.removeLastOrNull() },
                                        )
                                    }
                                }
                                entry<SettingsRoute> {
                                    SettingsScreen(
                                        viewModel = koinViewModel(),
                                        onBack = { backStack.removeLastOrNull() },
                                        onOpenReLogin = { pushUnique(AuthRoute(isReLogin = true)) },
                                        onOpenSwitchStudent = { backStack.add(AuthRoute(pickStudentOnly = true)) },
                                        onLoggedOut = {
                                            selectedTabName = MainTab.DIARY.name
                                            backStack.clear()
                                            backStack.add(AuthRoute())
                                        },
                                    )
                                }
                            },
                        )
                    }
                }
                }
            }
        }
    }
}
