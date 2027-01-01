# AGENTS.md — Инструкции для AI-агентов проекта «Гранит»

## О проекте
**«Гранит»** (`ru.granit.diary`) — нативное offline-first Android-приложение электронного дневника.
Сейчас реализован провайдер Санкт-Петербурга (`dnevnik2.petersburgedu.ru`), но архитектура мультипортальна через `PortalProvider` / `PortalRegistry`, чтобы подключать другие региональные порталы без переделки ядра и UI.

## Границы изменений, рефакторинг и Git
- **Рефакторинг и ломающие изменения.** До широкого релиза допустимо ломать обратную совместимость (включая схему Room и общие контракты `:core:model`), **только если пользователь явно попросил рефакторинг, аудит или изменение схемы**. В обычных задачах сохраняй текущие контракты, не трогай соседние функции и не добавляй лишние обходные пути ради старых версий.
- **Строго по задаче.** Не расширяй область правок без согласования: без попутного форматирования, обновления зависимостей, правки CI, `docs/`, `ReleaseNotes.kt` и самого `AGENTS.md`, если об этом не просили.
- **Минимум лишних shell-команд.**
  - Если в задаче указаны конкретные файлы — читай сразу их целиком или нужный фрагмент, без сканирования репозитория и `rg`.
  - Точечный `rg` используй только для поиска неизвестных символов.
  - На мелких локальных правках (1–2 файла) **не запускай** `git status --short`, `git diff --check` и широкий поиск вызовов по умолчанию — делай это, только когда работаешь рядом с чужими незакоммиченными правками или задача затрагивает общие контракты/несколько модулей.
  - Замеченные чужие изменения сохраняй, в том числе в тех же файлах.
- **Git.** Коммиты, `push`, сброс и откат чужих правок выполняй только по явному поручению.

## Язык и локализация
- Единственный язык — **русский** (без английской локализации и i18n-обвязок).
- Строки UI выноси в `app/src/main/res/values/strings.xml` на естественном русском.
- Форматирование дат, времени и чисел — строго `ru-RU`, склонения числительных — через `RussianPlural` (`:core:model`).
- Отвечай кратко и по-русски, со ссылками на изменённые файлы в формате текущего интерфейса.

## Архитектура (6 модулей)
```text
core/model             # Pure Kotlin (JVM), 0 зависимостей от Android: сущности, контракты PortalProvider / PortalRegistry, GradeCalculator, AnalyticsCalculator, RussianPlural
core/storage           # Android Library: 2 Room БД (WAL, exportSchema = true): granit_diary.db (кэш, v1, без миграций) и granit_user.db (пользовательские данные, v2, MIGRATION_1_2), Tink + Keystore EncryptedSessionStore, UserPreferencesStore
provider/contract-test # Pure Kotlin (JVM): общие проверки PortalProviderContractChecks
provider/spb           # Pure Kotlin (JVM): Ktor + OkHttp, вся специфика dnevnik2.petersburgedu.ru, DTO, мапперы (SpbMappers, SpbDateParser), SpbPortalProvider, FakeSpbRemoteSource, SpbPortalContractTest
app                    # Android Application: Compose Material 3, Navigation 3, Koin, DiaryRepositoryImpl, UpdateManager/UpdateChecker, SessionBackupCrypto, CrashReporter, BackupZipHelper, WorkManager, Jetpack Glance
baselineprofile        # Macrobenchmark-модуль: BaselineProfileGenerator и StartupBenchmark
```

### Ключевые правила
1. **Изоляция порталов:** вся специфика API, кук, URL и DTO живёт в `:provider:<id>`. В `:app` не хардкодь региональную логику — используй `PortalDescriptor` (`authButtonLabel`, `sessionExpiredHint`, `capabilities`) и `PortalRegistry`. Подключение нового портала — в [CONTRIBUTING.md](CONTRIBUTING.md).
2. **Offline-First:** экраны и виджеты берут локальные данные через репозитории, Room и DataStore (`Flow` для наблюдения, разовые чтения для снимков). Сеть — только через слой данных.
3. **Сохранность пользовательского прогресса:** отделяй очистку кэша от операций с пользовательскими данными (см. «Room и резервные копии»).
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
- Для `DiaryDatabase` сохраняй **`version = 1`**, `exportSchema = true`, `fallbackToDestructiveMigration(dropAllTables = true)` и `fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`. Ручные миграции `Migration(x, y)` не добавляй.
- Для `UserDatabase` сохраняй **`version = 2`**, `exportSchema = true` и `MIGRATION_1_2`. Не включай деструктивные fallback и тихий сброс пользовательских данных.
- При изменении схемы обнови и проверь соответствующий `core/storage/schemas/.../1.json` для `DiaryDatabase` или `2.json` для `UserDatabase` с сохранением `1.json`. При прежней версии смена хеша может вызвать ошибку открытия; деструктивный fallback срабатывает при смене версии без пути миграции и может удалить все таблицы; экспорт схемы не меняет установленную БД.
- **Кэш (`DiaryDatabase`):** обёртка `SelfHealingOpenHelperFactory` при `Room cannot verify the data integrity` удаляет только файл кэша и повторяет открытие. Очистка кэша сохраняет `UserDatabase`, сессию и настройки.
- **Пользовательские данные (`UserDatabase`):** такого автовосстановления нет; автоматический сброс не добавляй. Несовместимую схему проверяй на чистой установке или после явно согласованного сброса тестовых данных. Перед распространением обновления проверяй открытие БД с предыдущей схемой и сохранность записей; при несовместимости согласуй способ перехода до выпуска.
- **JSON (`DiaryBackupManager`):** отметки выполнения ДЗ, личные задания, заметки к урокам, дням и оценкам, индивидуальные веса оценок, веса типов работ, даты профилей звонков, приоритетные предметы, звуки уведомлений по предметам и целевые оценки.
- **ZIP (`BackupZipHelper`):** JSON + локальные фотографии. Оба формата пропускают журнал изменений расписания и записи о связях вложений с владельцами; на чистой установке импорт ZIP восстанавливает файлы без этих связей.
- Проверку экспорта и восстановления на чистой установке (и добавление round-trip-тестов) выполняй **только при изменении состава/логики бэкапа или перед релизом**, не в рамках обычных задач.

## Безопасность и приватность
- **Никогда не выводи** в логи, коммиты, crash-отчёты или ответы: cookies, `X-JWT-Token`, `sso-key`, пароли, email или персональные данные учеников/учителей.
- `allowBackup="false"` остаётся включённым; для переноса входа при полной переустановке используется `SessionBackupCrypto` (`PBKDF2WithHmacSHA256` × `210 000` + `AES-256-GCM`).
- `WebView` (`AuthScreen`, `SilentEsiaRefresher`) обязан отменять SSL-ошибки (`handler?.cancel()`) и обрабатывать `onRenderProcessGone`.
- `BackupZipHelper` обязан защищать распаковку от Zip Slip.
- Не сохраняй в репозитории копии `granit_diary.db` / `granit_user.db` и временные дампы. Локальный план `IDEAS.md` находится в `.gitignore`.

## Команды сборки, проверки и релизов
Выбирай минимально достаточную проверку под область изменений. Для документации и мелких текстовых правок Gradle не запускай. Проверки зависимых модулей расширяй только при изменении общих контрактов (`:core:model`), сборочной конфигурации или нескольких модулей.

| Область | Локальная проверка |
|---|---|
| Модель | `./gradlew :core:model:test` |
| Провайдер СПб и контрактные тесты | `./gradlew :provider:spb:test` |
| Один контрактный тест | `./gradlew :provider:spb:test --tests '*SpbPortalContractTest'` |
| Хранилище и схемы Room | `./gradlew :core:storage:testDebugUnitTest` |
| Приложение | `./gradlew :app:testDebugUnitTest` |
| Ресурсы и статический анализ | `./gradlew :app:lintDebug` |

- Полная проверка CI (только после серии изменений, перед релизом или по явному запросу):
  ```bash
  ./gradlew test assembleDebug lintDebug --no-daemon
  ```
- Проверка релизной сборки с R8:
  ```bash
  ./gradlew assembleRelease bundleRelease --no-daemon
  ```
- Проверка на подключённом устройстве (`adb devices`):
  ```bash
  adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <SERIAL> shell am start -n ru.granit.diary/.MainActivity
  adb -s <SERIAL> logcat -d -s 'AndroidRuntime:E'
  ```
- **Релизы:** тег `vX.Y.Z` запускает workflow `release-build` в `.github/workflows/ci.yml`, который собирает release APK/AAB, генерирует `app-release.apk.sha256` и публикует GitHub Release (`softprops/action-gh-release@v2`, `make_latest: true`). Лендинг в `docs/` (тема Gruvbox, деплой через `.github/workflows/pages.yml`) ведёт на `releases/latest/download/app-release.apk`.

### Экономный режим работы
- Приоритет — реализация, а не длинное планирование. Не перечитывай неизменённые файлы и не повторяй пройденные проверки без правки соответствующего кода.
- Объединяй связанные правки в логический пакет и запускай нужные задачи Gradle одним вызовом после пакета, а не после каждой правки.
- Не запускай `clean`, `--no-daemon`, полные сборки, `lintDebug` или тесты всего репозитория без явного запроса или прямой необходимости.
- Ограничивай вывод команд релевантным фрагментом. В конце кратко отмечай, какие проверки не запускались.
- Экономия команд не отменяет правила корректности, безопасности и сохранности данных.

## Навигация и системные компоненты
- [GranitNavigation.kt](app/src/main/kotlin/ru/granit/diary/navigation/GranitNavigation.kt) описывает маршруты и вкладки; `MainShellRoute` сохраняет состояние вкладок «Дневник», «Оценки», «Домашка», «Учителя» и «Аналитика» через `SaveableStateHolder`.
- Демо-режим доступен только в `debug` через `DemoSourceProvider`.
- [AndroidManifest.xml](app/src/main/AndroidManifest.xml) регистрирует виджеты Glance (`NextLessonWidget`, `DayScheduleWidget`, `AverageGradesWidget`, `LessonCountdownWidget`, `HomeworkWidget`) и плитки Quick Settings (`NextLessonTileService`, `AddHomeworkTileService`).

