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

            val skip = device.wait(Until.findObject(By.text("Пропустить")), 2_000)
            if (skip != null) {
                skip.click()
                check(device.wait(Until.gone(By.text("Пропустить")), 5_000)) {
                    "Не удалось завершить онбординг"
                }
            }

            if (!device.wait(Until.hasObject(By.text("Дневник")), 5_000)) {
                val demo = checkNotNull(device.findObject(By.text("Демо-режим"))) {
                    "Войдите в дневник заранее или запустите debug-сборку с демо-режимом"
                }
                demo.click()
                val student = checkNotNull(device.wait(Until.findObject(By.textContains("9 «Б»")), 5_000)) {
                    "В демо-режиме не появился выбор ученика"
                }
                student.click()
            }
            device.requireDiary()

            // В обычном режиме доступны четыре вкладки.
            listOf("Оценки", "Домашка", "Аналитика", "Дневник").forEach { tab ->
                val label = By.text(tab)
                val item = checkNotNull(device.wait(Until.findObject(label), 5_000)) {
                    "Вкладка «$tab» недоступна"
                }
                item.click()
                val selected = By.selected(true)
                check(device.wait(Until.hasObject(selected.hasDescendant(label)), 5_000) ||
                    device.hasObject(By.text(tab).selected(true))
                ) {
                    "Вкладка «$tab» не выбрана после нажатия"
                }
            }
        }
    }

    companion object {
        const val PACKAGE_NAME = "ru.granit.diary"
    }
}

internal fun androidx.test.uiautomator.UiDevice.requireDiary() {
    check(wait(Until.hasObject(By.text("Дневник")), 5_000)) {
        "Дневник не открылся. Перед запуском войдите в аккаунт или выберите ученика в демо-режиме debug-сборки"
    }
}
