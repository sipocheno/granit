package ru.granit.diary.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Генератор Baseline Profile для «Гранита».
 * Запуск на реальном устройстве или эмуляторе:
 * `./gradlew :baselineprofile:connectedDebugAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generateStartupAndTabsProfile() {
        rule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()

            // Если показан онбординг при первом запуске — пропускаем его.
            device.findObject(By.text("Пропустить"))?.click()
            device.waitForIdle()

            // Если показан экран входа в debug-сборке, переходим в демо-режим.
            device.findObject(By.text("Демо-режим"))?.click()
            device.waitForIdle()
            device.findObject(By.textContains("Алексей"))?.click()
                ?: device.findObject(By.textContains("9 «Б»"))?.click()
            device.wait(Until.hasObject(By.text("Дневник")), 5_000)

            // Прогреваем основные вкладки нижней навигации.
            listOf("Оценки", "Домашка", "Учителя", "Аналитика", "Дневник").forEach { tab ->
                device.findObject(By.text(tab))?.click()
                device.waitForIdle()
            }
        }
    }

    companion object {
        const val PACKAGE_NAME = "ru.granit.diary"
    }
}
