# AGENTS.md — Инструкции для AI-агентов проекта «Гранит»

## О проекте
**«Гранит»** (`ru.granit.diary`) — нативное offline-first Android-приложение электронного дневника.
Сейчас реализован провайдер Санкт-Петербурга (`dnevnik2.petersburgedu.ru`), но архитектура изначально спроектирована мультипортально через `PortalProvider` / `PortalRegistry`, чтобы в будущем подключать другие региональные порталы без переделки ядра и UI.

## Свобода рефакторинга и эволюции
- До широкого релиза можно ломать обратную совместимость, включая схему Room. Не добавляй обходные пути ради старых версий, если без них код чище и надёжнее.

## Область изменений и Git
- Перед правками проверь применимые инструкции и `git status --short`. Сохраняй чужие изменения, включая правки в тех же файлах.
- Начинай с поиска по символам через `rg`. Читай нужные фрагменты, их вызовы и связанные тесты. Расширяй поиск по мере необходимости.
- Ограничивай изменения задачей. Избегай попутного форматирования, обновления зависимостей и правок соседних функций.
- Проверь состав изменений, diff и `git diff --check`. Коммиты, push и сброс чужих правок выполняй только по явному поручению.

## Язык и локализация
- Единственный поддерживаемый язык — **русский**. Не добавляй английскую локализацию и i18n-обвязки.
- Строки UI выноси в `app/src/main/res/values/strings.xml` на естественном русском языке.
- Форматирование дат, времени и чисел — строго под `ru-RU`, склонения числительных — через `RussianPlural` (`:core:model`).
- Отвечай пользователю кратко и по-русски, с кликабельными ссылками на изменённые файлы в формате текущего интерфейса.

## Архитектура (6 модулей)
```text
core/model       # Pure Kotlin (JVM), 0 зависимостей от Android: сущности, контракты PortalProvider / PortalRegistry, GradeCalculator, AnalyticsCalculator, RussianPlural
core/storage     # Android Library: 2 разделённые Room БД (v1, WAL, exportSchema = true, без миграций): granit_diary.db (кэш) и granit_user.db (пользовательские данные), Tink + Keystore EncryptedSessionStore, UserPreferencesStore
provider/contract-test # Pure Kotlin (JVM): общие проверки PortalProviderContractChecks для тестов провайдеров
provider/spb     # Pure Kotlin (JVM): Ktor + OkHttp, вся специфика dnevnik2.petersburgedu.ru, DTO, мапперы (SpbMappers, SpbDateParser), SpbPortalProvider, FakeSpbRemoteSource, SpbPortalContractTest
app              # Android Application: Compose Material 3, Navigation 3, Koin, DiaryRepositoryImpl, UpdateManager/UpdateChecker, SessionBackupCrypto, CrashReporter, BackupZipHelper, WorkManager, Jetpack Glance
baselineprofile  # Macrobenchmark-модуль: BaselineProfileGenerator и StartupBenchmark
```

### Ключевые правила
1. **Изоляция порталов:** вся специфика API, кук, URL и DTO конкретного портала живёт в `:provider:<id>`. В `:app` не хардкодь региональную логику — используй `PortalDescriptor` (`authButtonLabel`, `sessionExpiredHint`, `capabilities`) и `PortalRegistry`. Подробности подключения нового портала — в [CONTRIBUTING.md](CONTRIBUTING.md).
2. **Offline-First:** экраны и виджеты получают локальные данные через репозитории, Room и DataStore. Используй `Flow` для наблюдения и разовые чтения для снимков. Сетевые запросы выполняй через слой данных.
3. **Сохранность пользовательского прогресса:** отделяй очистку кэша от операций с пользовательскими данными. Учитывай ограничения раздела «Room и резервные копии».
4. **Современный стек (без легаси):**
   - Только Jetpack Compose + Material 3 (без XML-разметок экранов; XML допускается только для метаданных Glance-виджетов, `themes.xml`, ярлыков и ресурсов).
   - Только `kotlinx.serialization` (не `Gson`), `StateFlow`/`Flow` (не `LiveData`), `KSP` (не `kapt`), DataStore + Tink/Keystore (не `EncryptedSharedPreferences`).
   - AGP 9 со встроенным Kotlin (`release(37) { minorApiLevel = 2 }`, не подключать `org.jetbrains.kotlin.android`).
   - Версии всех зависимостей — в едином `gradle/libs.versions.toml` (предпочитать актуальные стабильные версии).
   - Kotlin-корутины: при общем перехвате ошибок, включая `runCatching` вокруг приостанавливаемой операции, пробрасывай `CancellationException`. Используй KTX (`edit { }`, `createBitmap`, `toUri()`).
   - Для тяжёлых вычислений в `map` и `combine` ставь `flowOn(Dispatchers.Default)` после этих операторов и до `stateIn`. Блокирующий файловый ввод-вывод выполняй на `Dispatchers.IO`. После выделения нужных полей настроек применяй `distinctUntilChanged()`.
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

## Room и резервные копии
- Для обеих БД сохраняй **`version = 1`**, `exportSchema = true`, `fallbackToDestructiveMigration(dropAllTables = true)` и `fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)`. Не добавляй ручные миграции `Migration(x, y)`. При изменении схемы обнови и проверь соответствующий `core/storage/schemas/.../1.json`.
- При прежней версии смена хеша схемы может вызвать ошибку открытия. Деструктивный fallback срабатывает при смене версии без пути миграции и может удалить все таблицы. Экспорт схемы не меняет установленную БД.
- **Кэш.** В `DiaryDatabase` обёртка `SelfHealingOpenHelperFactory` при ошибке `Room cannot verify the data integrity` удаляет только файл кэша и повторяет открытие. Очистка кэша сохраняет `UserDatabase`, сессию и настройки.
- **Пользовательские данные.** У `UserDatabase` нет такого восстановления. Несовместимую схему проверяй на чистой установке или после явно согласованного сброса тестовых данных. Перед распространением обновления проверь открытие БД с предыдущей схемой и сохранность записей. При несовместимости согласуй способ перехода до выпуска. Не добавляй автоматический сброс пользовательской БД.
- **JSON** (`DiaryBackupManager`) содержит отметки выполнения ДЗ, личные задания, заметки к урокам, дням и оценкам, индивидуальные веса оценок, веса типов работ, даты профилей звонков, приоритетные предметы, звуки уведомлений по предметам и целевые оценки.
- **ZIP** (`BackupZipHelper`) добавляет к JSON локальные фотографии. Оба формата пропускают журнал изменений расписания и записи о связях вложений с владельцами. На чистой установке импорт ZIP восстанавливает файлы без этих связей. При изменении состава бэкапа проверяй экспорт и восстановление на чистой установке.

## Безопасность и приватность
- **Никогда не выводи** в логи, коммиты, crash-отчёты или ответы cookies, `X-JWT-Token`, `sso-key`, пароли, email или персональные данные учеников/учителей.
- `allowBackup="false"` остаётся включённым; для переноса входа при полной переустановке используется локальный пароль-зашифрованный файл `SessionBackupCrypto` (`PBKDF2WithHmacSHA256` × `210 000` + `AES-256-GCM`).
- `WebView` (`AuthScreen`, `SilentEsiaRefresher`) обязан отменять SSL-ошибки (`handler?.cancel()`) и обрабатывать `onRenderProcessGone`.
- `BackupZipHelper` обязан защищать распаковку от Zip Slip.
- Не сохраняй копии `granit_diary.db` / `granit_user.db` и временных дампов в репозитории. Локальный план `IDEAS.md` находится в `.gitignore`.

## Команды сборки, проверки и релизов
Выбирай проверку по области изменений. Для документации проверь diff и ссылки. При изменении общих контрактов, сборочной конфигурации или нескольких модулей расширь проверки на зависимые модули.

| Область | Локальная проверка |
|---|---|
| Модель | `./gradlew :core:model:test` |
| Провайдер СПб и общие проверки контрактов | `./gradlew :provider:spb:test` |
| Один контрактный тест | `./gradlew :provider:spb:test --tests '*SpbPortalContractTest'` |
| Хранилище и генерация схем | `./gradlew :core:storage:testDebugUnitTest` |
| Приложение | `./gradlew :app:testDebugUnitTest` |
| Ресурсы и статический анализ | `./gradlew :app:lintDebug` |

- Полная проверка CI (юнит-тесты, debug APK и Android Lint)
  ```bash
  ./gradlew test assembleDebug lintDebug --no-daemon
  ```
- Проверка релизной сборки с R8
  ```bash
  ./gradlew assembleRelease bundleRelease --no-daemon
  ```
- Проверка на подключённом устройстве (`adb devices`)
  ```bash
  adb -s <SERIAL> install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s <SERIAL> shell am start -n ru.granit.diary/.MainActivity
  adb -s <SERIAL> logcat -d -s 'AndroidRuntime:E'
  ```
- **Релизы:** тег `vX.Y.Z` запускает workflow `release-build` в `.github/workflows/ci.yml`, который собирает release APK/AAB, генерирует `app-release.apk.sha256` и публикует **настоящий GitHub Release** (`softprops/action-gh-release@v2`, `make_latest: true`). Лендинг в `docs/` (тема Gruvbox, деплой через `.github/workflows/pages.yml`) ведёт напрямую на `releases/latest/download/app-release.apk`.

## Навигация и системные компоненты
- [GranitNavigation.kt](app/src/main/kotlin/ru/granit/diary/navigation/GranitNavigation.kt) описывает маршруты и вкладки. `MainShellRoute` сохраняет состояние вкладок «Дневник», «Оценки», «Домашка», «Учителя» и «Аналитика» через `SaveableStateHolder`.
- Демо-режим доступен только в `debug` через `DemoSourceProvider`.
- [AndroidManifest.xml](app/src/main/AndroidManifest.xml) регистрирует виджеты Glance (`NextLessonWidget`, `DayScheduleWidget`, `AverageGradesWidget`, `LessonCountdownWidget`, `HomeworkWidget`) и плитки Quick Settings (`NextLessonTileService`, `AddHomeworkTileService`).
