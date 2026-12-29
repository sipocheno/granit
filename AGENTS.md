# AGENTS.md — Инструкции для AI-агентов проекта «Гранит»

## О проекте
**«Гранит»** (`ru.granit.diary`) — нативное offline-first Android-приложение электронного дневника.
Сейчас реализован провайдер Санкт-Петербурга (`dnevnik2.petersburgedu.ru`), но архитектура изначально спроектирована мультипортально через `PortalProvider` / `PortalRegistry`, чтобы в будущем подключать другие региональные порталы без переделки ядра и UI.

## Свобода рефакторинга и эволюции
- **Пока проект доводится до широкого релиза, можно ломать обратную совместимость, включая схему БД Room.** Не пиши ручные миграции `Migration(x, y)` и не повышай версию схемы — держи `DiaryDatabase` и `UserDatabase` на `version = 1` с `fallbackToDestructiveMigration(dropAllTables = true)` и `fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`.
- Не добавляй ветки и костыли ради поддержки старых версий, если без них код чище и надёжнее.

## Язык и локализация
- Единственный поддерживаемый язык — **русский**. Не добавляй английскую локализацию и i18n-обвязки.
- Строки UI выноси в `app/src/main/res/values/strings.xml` на естественном русском языке.
- Форматирование дат, времени и чисел — строго под `ru-RU`, склонения числительных — через `RussianPlural` (`:core:model`).
- Отвечай пользователю кратко и по-русски, со ссылками `file://` на изменённые файлы.

## Архитектура (5 модулей)
```text
core/model       # Pure Kotlin (JVM), 0 зависимостей от Android: сущности, контракты PortalProvider / PortalRegistry, GradeCalculator, AnalyticsCalculator, RussianPlural
core/storage     # Android Library: 2 разделённые Room БД (v1, WAL, exportSchema = true, без миграций): granit_diary.db (кэш) и granit_user.db (пользовательские данные), Tink + Keystore EncryptedSessionStore, UserPreferencesStore
provider/spb     # Pure Kotlin (JVM): Ktor + OkHttp, вся специфика dnevnik2.petersburgedu.ru, DTO, мапперы (SpbMappers, SpbDateParser), SpbPortalProvider, FakeSpbRemoteSource, SpbPortalContractTest
app              # Android Application: Compose Material 3, Navigation 3, Koin, DiaryRepositoryImpl, UpdateManager/UpdateChecker, SessionBackupCrypto, CrashReporter, BackupZipHelper, WorkManager, Jetpack Glance
baselineprofile  # Macrobenchmark-модуль: BaselineProfileGenerator и StartupBenchmark
```

### Ключевые правила
1. **Изоляция порталов:** вся специфика API, кук, URL и DTO конкретного портала живёт в `:provider:<id>`. В `:app` не хардкодь региональную логику — используй `PortalDescriptor` (`authButtonLabel`, `sessionExpiredHint`, `capabilities`) и `PortalRegistry`. Подробности подключения нового портала — в [CONTRIBUTING.md](CONTRIBUTING.md).
2. **Offline-First:** экраны и виджеты читают данные только из Room (`Flow`) и никогда не ходят в сеть напрямую. Тяжёлые `combine`-цепочки выноси на `Dispatchers.Default` и сужай срезы настроек через `distinctUntilChanged()`.
3. **Сохранность пользовательского прогресса:** галочки ДЗ (`homework_checks`), личные задания (`personal_homeworks`), заметки, вложения, индивидуальные веса, журнал изменений и даты профилей звонков хранятся в отдельной `UserDatabase` (`granit_user.db`), не затираются при очистке кэша `DiaryDatabase` и включаются в JSON/ZIP-бэкапы.
4. **Современный стек (без легаси):**
   - Только Jetpack Compose + Material 3 (без XML-разметок экранов; XML допускается только для метаданных Glance-виджетов, `themes.xml`, ярлыков и ресурсов).
   - Только `kotlinx.serialization` (не `Gson`), `StateFlow`/`Flow` (не `LiveData`), `KSP` (не `kapt`), DataStore + Tink/Keystore (не `EncryptedSharedPreferences`).
   - AGP 9 со встроенным Kotlin (`release(37) { minorApiLevel = 2 }`, не подключать `org.jetbrains.kotlin.android`).
   - Версии всех зависимостей — в едином `gradle/libs.versions.toml` (предпочитать актуальные стабильные версии).
   - Kotlin-корутины: не проглатывай `CancellationException` в `runCatching` внутри `suspend`-функций; используй KTX (`edit { }`, `createBitmap`, `toUri()`).
5. **Ошибки, сессия и обновления:**
   - Используй sealed-иерархию `DiaryError` (`SessionExpired`, `NetworkUnavailable`, `PortalMaintenance`, `ParseError`).
   - Истечение сессии не очищает кэш; баннер предлагает повторный вход; сброс ключа Android Keystore явно диагностируется через `EncryptedSessionStore.consumeKeyInvalidatedFlag()`.
   - `SpbApiClient` автоматически обновляет ротируемые `Set-Cookie` в `SessionStorage`.
   - Автообновления идут через единый singleton `UpdateManager` + `UpdateChecker` (`HttpURLConnection`, проверка `SHA-256`, скачивание `app-release.apk` с GitHub Releases, отмена и пропуск версии).
   - Запрещены эвристики и хардкод расписания (вроде подстановки уроков с прошлой недели `D - 7`) — использовать только реальные эндпоинты портала.
   - При экспорте расписания на обои суббота (и воскресенье) включаются автоматически, если на них есть уроки, независимо от настройки 5-дневки.
6. **Визуальные правила:**
   - Все цифры (время, даты, средние баллы, счётчики) — с `tabular()` (`fontFeatureSettings = "tnum"`).
   - Оценки (`5`, `4`, `3`, `2`), замечания (`!`), пропуски (`н`) и опоздания (`о`) всегда берут цвета из `LocalGradePalette.current` (`palette.forRawGrade(...)`).
   - True Edge-to-Edge (`enableEdgeToEdge()`) и адаптивная вёрстка (`rememberIsWideWindow()`, `NavigationRail` на `>= 840dp`, `contentType` в `LazyColumn`).
   - Не возвращай цветные точки рядом с названиями предметов.

## Безопасность и приватность
- **Никогда не выводи** в логи, коммиты, crash-отчёты или ответы cookies, `X-JWT-Token`, `sso-key`, пароли, email или персональные данные учеников/учителей.
- `allowBackup="false"` остаётся включённым; для переноса входа при полной переустановке используется локальный пароль-зашифрованный файл `SessionBackupCrypto` (`PBKDF2WithHmacSHA256` × `210 000` + `AES-256-GCM`).
- `WebView` (`AuthScreen`, `SilentEsiaRefresher`) обязан отменять SSL-ошибки (`handler?.cancel()`) и обрабатывать `onRenderProcessGone`.
- `BackupZipHelper` обязан защищать распаковку от Zip Slip.
- Не сохраняй копии `granit_diary.db` / `granit_user.db` и временных дампов в репозитории. Локальный план `IDEAS.md` находится в `.gitignore`.

## Команды сборки, проверки и релизов
- Юнит-тесты, debug APK и Android Lint:
  ```bash
  ./gradlew test assembleDebug lintDebug --no-daemon
  ```
- Полная R8 release-проверка:
  ```bash
  ./gradlew assembleRelease --no-daemon
  ```
- Проверка на подключённом устройстве (`adb devices`):
  ```bash
  adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <SERIAL> shell am start -n ru.granit.diary/.MainActivity
  adb -s <SERIAL> logcat -d -s 'AndroidRuntime:E'
  ```
- При изменении структуры Room-сущностей **оставляй `version = 1`** и перезаписывай `core/storage/schemas/.../1.json`.
- **Релизы:** тег `vX.Y.Z` запускает workflow `release-build` в `.github/workflows/ci.yml`, который собирает release APK/AAB, генерирует `app-release.apk.sha256` и публикует **настоящий GitHub Release** (`softprops/action-gh-release@v2`, `make_latest: true`). Лендинг в `docs/` (тема Gruvbox, деплой через `.github/workflows/pages.yml`) ведёт напрямую на `releases/latest/download/app-release.apk`.

## Навигация и основные экраны
`MainShellRoute` сохраняет состояние всех 5 вкладок (`SaveableStateHolder`), на телефонах — `NavigationBar`, на планшетах (`>= 840dp`) — `NavigationRail`:
1. **Дневник** (`DiaryRoute`) + `ModalBottomSheet` деталей урока, шаринг дня, баннер обновлений, «Что нового»
2. **Оценки** (`GradesRoute`: `Предметы` | `Лента` с поиском и фильтрами `> ×1` / `Зачёты` | `Пропуски`)
3. **Домашка** (`HomeworkRoute`: полоса дней, фильтры, поиск, шаринг, undo удаления, личные ДЗ с фото и Помодоро)
4. **Учителя** (`TeachersRoute`: поиск, ленивые тренды по четвертям)
5. **Аналитика** (`AnalyticsRoute`: `Обзор` | `Предметы`, в «Расширенном режиме» также `Время` | `Учёба`)

Вложенные экраны: `SubjectRoute` (калькулятор `×1 / ×1.5 / ×2 / ×3` с сохранением черновика), `SettingsRoute` (разделы вынесены с `SettingsDialogs.kt`: веса, звонки с календарём дат, уведомления и тихие часы на уроках, OEM-помощник, обои `Gruvbox`/`Material You`/`AMOLED`, JSON/ZIP-бэкап, зашифрованная сессия, автообновления, диагностика + `CrashReporter`), `AuthRoute` (WebView + восстановление сессии из файла; демо-режим только в `debug` через `DemoSourceProvider`).

Виджеты (Jetpack Glance): `NextLessonWidget`, `DayScheduleWidget`, `AverageGradesWidget`, `HomeworkWidget` (`WidgetConfigureActivity`). Плитка Quick Settings: `NextLessonTileService` (`ic_tile_next_lesson`).
