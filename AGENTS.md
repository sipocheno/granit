# AGENTS.md — Инструкции для AI-агентов проекта «Гранит»

## О проекте
**«Гранит»** (`ru.granit.diary`) — нативное offline-first Android-приложение электронного дневника для школьников Санкт-Петербурга (`dnevnik2.petersburgedu.ru`).

## Свобода рефакторинга и эволюции
- **Можно ломать обратную совместимость на любом этапе разработки, включая схему БД Room.** Не пиши ручные миграции `Migration(x, y)` и не повышай версию схемы — держи `DiaryDatabase` на `version = 1` с `fallbackToDestructiveMigration(dropAllTables = true)` и `fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`. Если упрощение схемы БД, смена контракта между модулями, переработка навигации или удаление устаревших слоёв делают код чище и надёжнее — делай это смело.

## Язык и локализация
- Единственный поддерживаемый язык — **русский**. Не добавляй английскую локализацию и i18n-обвязки.
- Строки UI выноси в `app/src/main/res/values/strings.xml` на естественном русском языке.
- Форматирование дат, времени и чисел — строго под `ru-RU`, склонения числительных — через `RussianPlural` (`:core:model`).
- Отвечай пользователю кратко и по-русски, со ссылками `file://` на изменённые файлы.

## Архитектура (4 модуля)
```text
core/model       # Pure Kotlin (JVM), 0 зависимостей от Android: сущности, контракты, GradeCalculator, AnalyticsCalculator, RussianPlural
core/storage     # Android Library: Room (v1, exportSchema = true, без миграций), Tink + Android Keystore EncryptedSessionStore, UserPreferencesStore
provider/spb     # Pure Kotlin (JVM): Ktor + OkHttp, вся специфика dnevnik2.petersburgedu.ru, DTO, мапперы, FakeSpbRemoteSource
app              # Android Application: Compose Material 3, Navigation 3, Koin, DiaryRepositoryImpl, WorkManager, Jetpack Glance
```

### Ключевые правила
1. **Только портал СПб** (`dnevnik2.petersburgedu.ru`). Никакой логики МЭШ / Дневник.ру. Вся специфика API, кук и DTO изолирована в `:provider:spb`.
2. **Offline-First:** экраны и виджеты читают данные только из Room (`Flow`) и никогда не ходят в сеть напрямую.
3. **Сохранность пользовательского прогресса:** галочки ДЗ (`homework_checks`) и личные задания (`personal_homeworks`) хранятся отдельно от синхронизируемых таблиц портала.
4. **Современный стек (без легаси):**
   - Только Jetpack Compose + Material 3 (без XML-разметок экранов; XML допускается только для метаданных Glance-виджетов и ресурсов).
   - Только `kotlinx.serialization` (не `Gson`), `StateFlow`/`Flow` (не `LiveData`), `KSP` (не `kapt`), DataStore + Tink/Keystore (не `EncryptedSharedPreferences`).
   - AGP 9 со встроенным Kotlin (`release(37) { minorApiLevel = 2 }`, не подключать `org.jetbrains.kotlin.android`).
   - Версии всех зависимостей — в едином `gradle/libs.versions.toml` (предпочитать актуальные стабильные версии).
5. **Ошибки и сессия:**
   - Используй sealed-иерархию `DiaryError` (`SessionExpired`, `NetworkUnavailable`, `PortalMaintenance`, `ParseError`).
   - Истечение сессии ЕСИА не очищает кэш; баннер предлагает повторный вход.
   - `SpbApiClient` автоматически обновляет ротируемые `Set-Cookie` в `SessionStorage`.
   - Запрещены эвристики и хардкод расписания (вроде подстановки уроков с прошлой недели `D - 7`) — использовать только реальные эндпоинты портала.
6. **Визуальные правила:**
   - Все цифры (время, даты, средние баллы, счётчики) — с `tabular()` (`fontFeatureSettings = "tnum"`).
   - Оценки (`5`, `4`, `3`, `2`), замечания (`!`), пропуски (`н`) и опоздания (`о`) всегда берут цвета из `LocalGradePalette.current` (`palette.forRawGrade(...)`).
   - True Edge-to-Edge (`enableEdgeToEdge()`).

## Безопасность и приватность
- **Никогда не выводи** в логи, коммиты или ответы cookies, `X-JWT-Token`, `sso-key`, пароли, email или персональные данные учеников/учителей из `.har`-файлов и БД устройства.
- Не сохраняй копии `granit_diary.db` в репозитории; временные дампы удаляй сразу после проверки.
- Не читай данные сторонних приложений на телефоне.

## Команды сборки и проверки
- Тесты и сборка debug APK:
  ```bash
  ./gradlew test assembleDebug
  ```
- Проверка на подключённом устройстве (`adb devices`) **не обязательна после каждого изменения**, если ты уверен в корректности кода и прохождении тестов/сборки. Используй её для крупных UI-изменений или отладки проблем на реальном портале:
  ```bash
  adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <SERIAL> shell am start -n ru.granit.diary/.MainActivity
  ```
- Проверка крашей:
  ```bash
  adb -s <SERIAL> logcat -d -s 'AndroidRuntime:E'
  ```
- При изменении структуры Room-сущностей **оставляй `version = 1`** в `DiaryDatabase` (без миграций) и перезаписывай `core/storage/schemas/.../1.json`.

## Навигация и основные экраны
Нижняя панель (`NavigationBar`, 5 вкладок):
1. **Дневник** (`DiaryRoute`) + `ModalBottomSheet` деталей урока
2. **Оценки** (`GradesRoute`: `Предметы` | `Лента` | `Пропуски`)
3. **Домашка** (`HomeworkRoute`: полоса дней, фильтры, личные ДЗ)
4. **Учителя** (`TeachersRoute`: поиск по фамилии и предмету)
5. **Аналитика** (`AnalyticsRoute`: в обычном режиме `Обзор` | `Предметы`; в «Расширенном режиме» также `Время` | `Учёба`, включая календарь каникул)

Вложенные экраны: `SubjectRoute` (калькулятор с коэффициентами `×1 / ×1.5 / ×2 / ×3`), `SettingsRoute` (коэффициенты по типам работ, звонки, уведомления, экспорт/бэкап), `AuthRoute` (WebView ЕСИА; демо-режим доступен только в `debug`-сборках через `DemoSourceProvider`).

Виджеты (Jetpack Glance): `NextLessonWidget`, `DayScheduleWidget`, `AverageGradesWidget`, `HomeworkWidget`. Плитка Quick Settings: `NextLessonTileService`.
