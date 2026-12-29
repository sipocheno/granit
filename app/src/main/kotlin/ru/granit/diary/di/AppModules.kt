package ru.granit.diary.di

import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.worker
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module
import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.core.storage.security.CryptoManager
import ru.granit.diary.core.storage.security.EncryptedSessionStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiaryRepositoryImpl
import ru.granit.diary.feature.analytics.AnalyticsViewModel
import ru.granit.diary.feature.auth.AuthViewModel
import ru.granit.diary.feature.diary.DiaryViewModel
import ru.granit.diary.feature.grades.GradesViewModel
import ru.granit.diary.feature.homework.HomeworkViewModel
import ru.granit.diary.feature.settings.SettingsViewModel
import ru.granit.diary.feature.subject.SubjectViewModel
import ru.granit.diary.feature.teachers.TeachersViewModel
import ru.granit.diary.provider.spb.api.SpbApiClient
import ru.granit.diary.provider.spb.api.SpbFileDownloader
import ru.granit.diary.provider.spb.mock.FakeSpbRemoteSource
import ru.granit.diary.sync.EveningDigestWorker
import ru.granit.diary.sync.GradesSyncWorker
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.sync.SilentEsiaRefresher

private val RealSourceQualifier = named("spbReal")
private val DemoSourceQualifier = named("spbDemo")

val storageModule = module {
    single { DiaryDatabase.create(androidContext()) }
    single { CryptoManager(androidContext()) }
    single<SessionStorage> { EncryptedSessionStore(androidContext(), get()) }
    single { UserPreferencesStore(androidContext()) }
}

val spbModule = module {
    single<DiaryRemoteSource>(RealSourceQualifier) { SpbApiClient(get()) }
    single<DiaryRemoteSource>(DemoSourceQualifier) { FakeSpbRemoteSource() }
    single { SpbFileDownloader(get()) }
}

val repositoryModule = module {
    single<DiaryRepository> {
        DiaryRepositoryImpl(
            database = get(),
            sessionStorage = get(),
            preferencesStore = get(),
            realSource = get(RealSourceQualifier),
            demoSource = get(DemoSourceQualifier),
        )
    }
}

val featureModule = module {
    single { NotificationHelper(androidContext()) }
    single { SilentEsiaRefresher(androidContext(), get()) }
    worker { GradesSyncWorker(androidContext(), get(), get(), get(), get()) }
    worker { EveningDigestWorker(androidContext(), get(), get(), get(), get()) }
    viewModel { AuthViewModel(get()) }
    viewModel { DiaryViewModel(androidContext(), get(), get(), get(), get()) }
    viewModel { GradesViewModel(get(), get()) }
    viewModel { HomeworkViewModel(androidContext(), get(), get(), get()) }
    viewModel { TeachersViewModel(get(), get()) }
    viewModel { AnalyticsViewModel(get(), get()) }
    viewModel { SettingsViewModel(androidContext(), get(), get()) }
    viewModel { (subjectId: String, subjectName: String, periodId: String?) ->
        SubjectViewModel(subjectId, subjectName, periodId, get(), get())
    }
}

val allAppModules = listOf(
    storageModule,
    spbModule,
    repositoryModule,
    featureModule,
)
