package ru.granit.diary.di

import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.provider.spb.mock.FakeSpbRemoteSource

object DemoSourceProvider {
    val isAvailable: Boolean = true
    fun create(): DiaryRemoteSource? = FakeSpbRemoteSource()
}
