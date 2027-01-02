package ru.granit.diary.di

import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.worker
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.PortalProvider
import ru.granit.diary.core.model.contract.PortalRegistry
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.core.storage.security.CryptoManager
import ru.granit.diary.core.storage.security.EncryptedSessionStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiaryRepositoryImpl
import ru.granit.diary.data.LessonNotesRepository
import ru.granit.diary.data.UpdateManager
import ru.granit.diary.feature.analytics.AnalyticsViewModel
import ru.granit.diary.feature.auth.AuthViewModel
import ru.granit.diary.feature.diary.DiaryViewModel
import ru.granit.diary.feature.grades.GradesViewModel
import ru.granit.diary.feature.homework.HomeworkViewModel
import ru.granit.diary.feature.settings.SettingsViewModel
import ru.granit.diary.feature.subject.SubjectViewModel
import ru.granit.diary.feature.teachers.TeachersViewModel
import ru.granit.diary.provider.spb.SpbPortalProvider
import ru.granit.diary.sync.EveningDigestWorker
import ru.granit.diary.sync.GradesSyncWorker
import ru.granit.diary.sync.MorningBriefingWorker
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.sync.SilentEsiaRefresher

val storageModule = module {
    single { DiaryDatabase.create(androidContext()) }
    single { UserDatabase.create(androidContext()) }
    single { CryptoManager(androidContext()) }
    single<SessionStorage> { EncryptedSessionStore(androidContext(), get()) }
    single { UserPreferencesStore(androidContext()) }
    single { AppStateStore(androidContext()) }
}

val portalsModule = module {
    single {
        val providers = buildList<PortalProvider> {
            add(SpbPortalProvider(get()))
            DemoSourceProvider.createProvider()?.let(::add)
        }
        PortalRegistry(providers = providers, defaultPortalId = PortalIds.SPB)
    }
}

val repositoryModule = module {
    single { LessonNotesRepository(get(), get()) }
    single<DiaryRepository> {
        DiaryRepositoryImpl(
            database = get(),
            userDatabase = get(),
            notesRepository = get(),
            sessionStorage = get(),
            preferencesStore = get(),
            portalRegistry = get(),
            appStateStore = get(),
        )
    }
}

val featureModule = module {
    single { NotificationHelper(androidContext()) }
    single { SilentEsiaRefresher(androidContext(), get(), get()) }
    single { UpdateManager(androidContext(), get(), get()) }
    worker { GradesSyncWorker(androidContext(), get(), get(), get(), get(), get()) }
    worker { MorningBriefingWorker(androidContext(), get(), get(), get(), get(), get()) }
    worker { EveningDigestWorker(androidContext(), get(), get(), get(), get(), get()) }
    viewModel { AuthViewModel(androidContext(), get(), get(), get()) }
    viewModel { DiaryViewModel(androidContext(), get(), get(), get(), get(), get()) }
    viewModel { GradesViewModel(get(), get(), get(), get()) }
    viewModel { HomeworkViewModel(androidContext(), get(), get(), get(), get()) }
    viewModel { TeachersViewModel(get(), get()) }
    viewModel { AnalyticsViewModel(get(), get()) }
    viewModel { SettingsViewModel(androidContext(), get(), get(), get()) }
    viewModel { (subjectId: String, subjectName: String, periodId: String?) ->
        SubjectViewModel(androidContext(), subjectId, subjectName, periodId, get(), get(), get())
    }
}

val allAppModules = listOf(
    storageModule,
    portalsModule,
    repositoryModule,
    featureModule,
)
