package ru.granit.diary.navigation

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import ru.granit.diary.R
import ru.granit.diary.feature.analytics.AnalyticsScreen
import ru.granit.diary.feature.auth.AuthScreen
import ru.granit.diary.feature.diary.DiaryScreen
import ru.granit.diary.feature.grades.GradesScreen
import ru.granit.diary.feature.homework.HomeworkScreen
import ru.granit.diary.feature.settings.SettingsScreen
import ru.granit.diary.feature.subject.SubjectScreen
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.feature.teachers.TeachersScreen

@Serializable
data class AuthRoute(
    val pickStudentOnly: Boolean = false,
    val isReLogin: Boolean = false,
) : NavKey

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
    ANALYTICS(AnalyticsRoute, R.string.tab_analytics, Icons.Rounded.Analytics),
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
    val startKeys: Array<NavKey> = when {
        !isAuthorized -> arrayOf(AuthRoute())
        initialTab is SubjectRoute -> arrayOf(DiaryRoute, initialTab)
        initialTab == DiaryRoute -> arrayOf(DiaryRoute)
        else -> arrayOf(DiaryRoute, initialTab)
    }
    val backStack = rememberNavBackStack(*startKeys)

    LaunchedEffect(pendingDeepLink, isAuthorized) {
        val target = pendingDeepLink ?: return@LaunchedEffect
        if (!isAuthorized) {
            onConsumeDeepLink()
            return@LaunchedEffect
        }
        if (target is SubjectRoute) {
            if (backStack.lastOrNull() != target) {
                if (backStack.none { it == DiaryRoute }) {
                    backStack.clear()
                    backStack.add(DiaryRoute)
                }
                backStack.add(target)
            }
        } else {
            backStack.clear()
            backStack.add(DiaryRoute)
            if (target != DiaryRoute) {
                backStack.add(target)
            }
        }
        onConsumeDeepLink()
    }
    val currentKey = backStack.lastOrNull()
    val showBottomBar = currentKey == DiaryRoute ||
        currentKey == GradesRoute ||
        currentKey == HomeworkRoute ||
        currentKey == TeachersRoute ||
        currentKey == AnalyticsRoute

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isNarrow = maxWidth < 380.dp
        Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentKey == tab.route,
                                onClick = {
                                    if (currentKey != tab.route) {
                                        backStack.clear()
                                        backStack.add(DiaryRoute)
                                        if (tab.route != DiaryRoute) {
                                            backStack.add(tab.route)
                                        }
                                    }
                                },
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp),
            ) {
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
                                    backStack.clear()
                                    backStack.add(DiaryRoute)
                                },
                                onCancel = if (route.pickStudentOnly || route.isReLogin) {
                                    { backStack.removeLastOrNull() }
                                } else {
                                    null
                                },
                            )
                        }
                        entry<DiaryRoute> {
                            val diaryVm: ru.granit.diary.feature.diary.DiaryViewModel = koinViewModel()
                            LaunchedEffect(pendingAction) {
                                if (pendingAction == NotificationHelper.ACTION_SEARCH) {
                                    diaryVm.openSearch()
                                    onConsumeAction()
                                }
                            }
                            DiaryScreen(
                                viewModel = diaryVm,
                                onOpenSettings = { backStack.add(SettingsRoute) },
                                onOpenAuth = { backStack.add(AuthRoute(isReLogin = true)) },
                                onOpenSubject = { id, name, periodId ->
                                    backStack.add(SubjectRoute(id, name, periodId))
                                },
                            )
                        }
                        entry<GradesRoute> {
                            CompositionLocalProvider(
                                LocalGranitAnimatedScope provides androidx.navigation3.ui.LocalNavAnimatedContentScope.current,
                            ) {
                                GradesScreen(
                                    viewModel = koinViewModel(),
                                    onOpenSettings = { backStack.add(SettingsRoute) },
                                    onOpenAuth = { backStack.add(AuthRoute(isReLogin = true)) },
                                    onOpenSubject = { id, name, periodId ->
                                        backStack.add(SubjectRoute(id, name, periodId))
                                    },
                                )
                            }
                        }
                        entry<HomeworkRoute> {
                            val hwVm: ru.granit.diary.feature.homework.HomeworkViewModel = koinViewModel()
                            LaunchedEffect(pendingAction) {
                                if (pendingAction == NotificationHelper.ACTION_ADD_HOMEWORK) {
                                    hwVm.openAddDialog()
                                    onConsumeAction()
                                }
                            }
                            HomeworkScreen(
                                viewModel = hwVm,
                                onOpenSettings = { backStack.add(SettingsRoute) },
                                onOpenAuth = { backStack.add(AuthRoute(isReLogin = true)) },
                            )
                        }
                        entry<TeachersRoute> {
                            TeachersScreen(
                                viewModel = koinViewModel(),
                                onOpenSettings = { backStack.add(SettingsRoute) },
                                onOpenSubject = { id, name, periodId ->
                                    backStack.add(SubjectRoute(id, name, periodId))
                                },
                            )
                        }
                        entry<AnalyticsRoute> {
                            AnalyticsScreen(
                                viewModel = koinViewModel(),
                                onOpenSettings = { backStack.add(SettingsRoute) },
                                onOpenAuth = { backStack.add(AuthRoute(isReLogin = true)) },
                                onOpenSubject = { id, name, periodId ->
                                    backStack.add(SubjectRoute(id, name, periodId))
                                },
                            )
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
                                onOpenReLogin = { backStack.add(AuthRoute(isReLogin = true)) },
                                onOpenSwitchStudent = { backStack.add(AuthRoute(pickStudentOnly = true)) },
                                onLoggedOut = {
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
