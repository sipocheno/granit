# AGENTS.md — Инструкции для AI-агентов проекта «Гранит»

## О проекте
**«Гранит»** (`ru.granit.diary`) — закрытое личное offline-first Android-приложение электронного дневника (СПб, `dnevnik2.petersburgedu.ru`).
Пользователь, тестер и разработчик — один человек; публичный релиз и подключение других регионов сейчас не планируются. Существующие интерфейсы `PortalProvider` / `PortalRegistry` не ломай без запроса, но не усложняй код ради гипотетических будущих порталов или нескольких учеников.

## Границы изменений, рефакторинг и Git
- **Без оверинжиниринга под «продакшн».** Не добавляй обратную совместимость, ручные миграции `Migration(x, y)`, диалоги привязки старых строк, изоляцию нескольких учеников, версионирование/разрешение конфликтов бэкапов и проверки «под широкий релиз», если пользователь прямо об этом не попросил.
- **Строго по задаче.** Не расширяй область правок без согласования: без попутного рефакторинга, форматирования, обновления зависимостей и правок CI, `docs/`, `ReleaseNotes.kt`, `AGENTS.md` или `IDEAS.md`.
- **Минимум лишних shell-команд.**
  - Если указаны конкретные файлы — читай сразу их, без сканирования репозитория и `rg`.
  - Точечный `rg` используй только для поиска неизвестных символов.
  - На мелких правках (1–2 файла) **не запускай** `git status --short`, `git diff --check` и широкий поиск вызовов по умолчанию — только рядом с чужими правками или при затрагивании общих контрактов/нескольких модулей.
  - Замеченные чужие незакоммиченные изменения сохраняй, в том числе в тех же файлах.
- **Git.** Коммиты, `push`, сброс и откат правок выполняй только по явному поручению.

## Язык и локализация
- Единственный язык — **русский** (без английской локализации и i18n-обвязок).
- Строки UI выноси в `app/src/main/res/values/strings.xml` на естественном русском.
- Форматирование дат, времени и чисел — строго `ru-RU`, склонения числительных — через `RussianPlural` (`:core:model`).
- Отвечай кратко и по-русски, со ссылками на изменённые файлы в формате текущего интерфейса.

## Архитектура (6 модулей)
```text
core/model             # Pure Kotlin (JVM), 0 зависимостей от Android: сущности, контракты PortalProvider / PortalRegistry, GradeCalculator, AnalyticsCalculator, RussianPlural
core/storage           # Android Library: 2 Room БД (WAL, exportSchema = true): granit_diary.db (кэш, v1) и granit_user.db (пользовательские данные, v2, уже с MIGRATION_1_2), Tink + Keystore EncryptedSessionStore, UserPreferencesStore
provider/contract-test # Pure Kotlin (JVM): общие проверки PortalProviderContractChecks
provider/spb           # Pure Kotlin (JVM): Ktor + OkHttp, вся специфика dnevnik2.petersburgedu.ru, DTO, мапперы (SpbMappers, SpbDateParser), SpbPortalProvider, FakeSpbRemoteSource, SpbPortalContractTest
app                    # Android Application: Compose Material 3, Navigation 3, Koin, DiaryRepositoryImpl, UpdateManager/UpdateChecker, SessionBackupCrypto, CrashReporter, BackupZipHelper, WorkManager, Jetpack Glance
baselineprofile        # Macrobenchmark-модуль: BaselineProfileGenerator и StartupBenchmark
```

### Ключевые правила
1. **Изоляция порталов:** специфику API, кук, URL и DTO СПб оставляй в `:provider:spb`; в `:app` используй существующие `PortalDescriptor` и `PortalRegistry` (детали — в [CONTRIBUTING.md](CONTRIBUTING.md)). Не переделывай общие слои заранее под другие регионы.
2. **Offline-First:** экраны и виджеты берут локальные данные через репозитории, Room и DataStore (`Flow` для наблюдения, разовые чтения для снимков). Сеть — только через слой данных.
3. **Разделение кэша и личных данных:** очистка кэша (`granit_diary.db`) не должна удалять пользовательские данные (`granit_user.db`), сессию и настройки.
4. **Современный стек (без легаси):**
   - Только Jetpack Compose + Material 3 (без XML-экранов; XML допустим только для метаданных Glance-виджетов, `themes.xml`, ярлыков и ресурсов).
   - Только `kotlinx.serialization` (не `Gson`), `StateFlow`/`Flow` (не `LiveData`), `KSP` (не `kapt`), DataStore + Tink/Keystore (не `EncryptedSharedPreferences`).
   - AGP 9 со встроенным Kotlin (`release(37) { minorApiLevel = 2 }`, не подключать `org.jetbrains.kotlin.android`).
   - Версии зависимостей — в едином `gradle/libs.versions.toml` (актуальные стабильные версии).
   - Корутины: при общем перехвате ошибок (включая `runCatching` вокруг `suspend`-вызова) пробрасывай `CancellationException`. Используй KTX (`edit { }`, `createBitmap`, `toUri()`).
   - Тяжёлые вычисления в `map`/`combine`: ставь `flowOn(Dispatchers.Default)` после этих операторов и до `stateIn`. Блокирующий файловый I/O — на `Dispatchers.IO`. После выделения полей настроек — `distinctUntilChanged()`.
5. **Ошибки, сессия и обновления:**
   - Sealed-иерархия `DiaryError` (`SessionExpired`, `NetworkUnavailable`, `PortalMaintenance`, `ParseError`).
   - Истечение сессии не очищает кэш; баннер предлагает повторный вход; сброс ключа Android Keystore диагностируется через `EncryptedSessionStore.consumeKeyInvalidatedFlag()`.
   - `SpbApiClient` автоматически обновляет ротируемые `Set-Cookie` в `SessionStorage`.
   - Автообновления идут через единый singleton `UpdateManager` + `UpdateChecker` (`HttpURLConnection`, проверка `SHA-256`, скачивание `app-release.apk` с GitHub Releases, отмена и пропуск версии).
   - Запрещены эвристики и хардкод расписания (вроде подстановки уроков с прошлой недели `D - 7`) — только реальные эндпоинты портала.
   - При экспорте расписания на обои суббота (и воскресенье) включаются автоматически при наличии уроков, независимо от настройки 5-дневки.
6. **Визуальные правила:**
   - Все цифры (время, даты, средние баллы, счётчики) — с `tabular()` (`fontFeatureSettings = "tnum"`).
   - Оценки (`5`, `4`, `3`, `2`), замечания (`!`), пропуски (`н`) и опоздания (`о`) — только цвета из `LocalGradePalette.current` (`palette.forRawGrade(...)`).
   - True Edge-to-Edge (`enableEdgeToEdge()`) и адаптивная вёрстка (`rememberIsWideWindow()`, `NavigationRail` на `>= 840dp`, `contentType` в `LazyColumn`).
   - Не возвращай цветные точки рядом с названиями предметов.

## Room и резервные копии
- **Кэш (`DiaryDatabase`):** `version = 1`, `exportSchema = true`, `SelfHealingOpenHelperFactory` и деструктивный fallback. Ручные миграции не нужны.
- **Пользовательские данные (`UserDatabase`):** сейчас `version = 2`, `exportSchema = true`, уже есть `MIGRATION_1_2` (деструктивные fallback отключены). Новые ручные миграции `Migration(x, y)` и проверку совместимости со старыми версиями (`v0.1.11` и т. п.) **не делай без явного запроса**: при изменении схемы обновляй сущность и экспортируемую схему в `core/storage/schemas/...`, а в ответе коротко предупреди, что на телефоне может понадобиться сбросить данные приложения.
- **JSON (`DiaryBackupManager`)** и **ZIP (`BackupZipHelper`):** содержат отметки выполнения ДЗ, личные задания, заметки к урокам/дням/оценкам, веса, даты профилей звонков, приоритетные предметы, звуки уведомлений, целевые оценки и (в ZIP) локальные фото. Не добавляй версионирование форматов, конфликт-резолвинг, защиту от смешивания учеников и новые round-trip-тесты, если об этом не просили.

## Безопасность и приватность
- **Никогда не выводи** в логи, коммиты, crash-отчёты или ответы: cookies, `X-JWT-Token`, `sso-key`, пароли, email или персональные данные учеников/учителей.
- Сохраняй `allowBackup="false"`, `SessionBackupCrypto` (`PBKDF2WithHmacSHA256` × `210 000` + `AES-256-GCM`), отмену SSL-ошибок (`handler?.cancel()`) и `onRenderProcessGone` в `WebView` (`AuthScreen`, `SilentEsiaRefresher`), а также защиту от Zip Slip в `BackupZipHelper`.
- Не сохраняй в репозитории копии `granit_diary.db` / `granit_user.db` и временные дампы. Локальный план `IDEAS.md` находится в `.gitignore`.

## Команды сборки и проверки
Выбирай минимально достаточную проверку под область изменений. Для документации и мелких текстовых правок Gradle не запускай.

| Область | Локальная проверка |
|---|---|
| Модель | `./gradlew :core:model:test` |
| Провайдер СПб и контрактные тесты | `./gradlew :provider:spb:test` |
| Один контрактный тест | `./gradlew :provider:spb:test --tests '*SpbPortalContractTest'` |
| Хранилище и схемы Room | `./gradlew :core:storage:testDebugUnitTest` |
| Приложение | `./gradlew :app:testDebugUnitTest` |
| Ресурсы и статический анализ | `./gradlew :app:lintDebug` |

- Полная проверка CI (только после крупной серии изменений или по явному запросу):
  ```bash
  ./gradlew test assembleDebug lintDebug --no-daemon
  ```
- Проверка релизной сборки с R8 (по запросу):
  ```bash
  ./gradlew assembleRelease bundleRelease --no-daemon
  ```
- Установка на телефон (`adb devices`):
  ```bash
  adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <SERIAL> shell am start -n ru.granit.diary/.MainActivity
  adb -s <SERIAL> logcat -d -s 'AndroidRuntime:E'
  ```
- **Релизные APK для личного автообновления:** тег `vX.Y.Z` запускает `release-build` в `.github/workflows/ci.yml` (release APK/AAB, `app-release.apk.sha256`, GitHub Release). Лендинг в `docs/` (`.github/workflows/pages.yml`) ведёт на `releases/latest/download/app-release.apk`.

### Экономный режим работы
- Приоритет — реализация, а не длинное планирование. Не перечитывай неизменённые файлы и не повторяй пройденные проверки без правки соответствующего кода.
- Объединяй связанные правки в пакет и запускай нужные задачи Gradle одним вызовом в конце.
- Не запускай `clean`, `--no-daemon`, полные сборки, `lintDebug` или тесты всего репозитория без явного запроса.
- Ограничивай вывод команд релевантным фрагментом; в конце кратко отмечай, какие проверки не запускались.

## Навигация и системные компоненты
- [GranitNavigation.kt](app/src/main/kotlin/ru/granit/diary/navigation/GranitNavigation.kt) описывает маршруты и вкладки; `MainShellRoute` сохраняет состояние вкладок «Дневник», «Оценки», «Домашка», «Учителя» и «Аналитика» через `SaveableStateHolder`.
- Демо-режим доступен только в `debug` через `DemoSourceProvider`.
- [AndroidManifest.xml](app/src/main/AndroidManifest.xml) регистрирует виджеты Glance (`NextLessonWidget`, `DayScheduleWidget`, `AverageGradesWidget`, `LessonCountdownWidget`, `HomeworkWidget`) и плитки Quick Settings (`NextLessonTileService`, `AddHomeworkTileService`).

