# Гранит

[![CI](https://github.com/sipocheno/granit/actions/workflows/ci.yml/badge.svg)](https://github.com/sipocheno/granit/actions/workflows/ci.yml)

**«Гранит»** (`ru.granit.diary`) — нативное offline-first Android-приложение электронного дневника.
Сейчас поддерживается портал Санкт-Петербурга (`dnevnik2.petersburgedu.ru`), а архитектура спроектирована так, чтобы в будущем легко подключать и другие региональные порталы через единый контракт `PortalProvider` / `PortalRegistry`.

---

## Основные возможности

- **Дневник и расписание** — лента дней, быстрый переход к следующему учебному дню, детали урока в шторке (тема, оценки, ДЗ, вложения), журнал непрочитанных изменений расписания, локальные заметки с напоминаниями, голосовым вводом и прикреплёнными фото.
- **Оценки и калькулятор** — режимы `Предметы`, `Лента`, `Пропуски` (включая фильтр `Зачёты` для `зач`/`незач`/`осв`), прогноз на «отличника» / «хорошиста», калькулятор по предметам с коэффициентами `×1 / ×1.5 / ×2 / ×3` и настройкой весов по типам работ.
- **Домашние задания** — полоса дней, фильтры (`Актуальные`, `Просроченные`, `Выполненные`), личные ДЗ с голосовым вводом и фото, свайпы на карточках, таймер фокуса (Помодоро), встроенный просмотр PDF и изображений с pinch-to-zoom.
- **Учителя и аналитика** — поиск по фамилии и предмету, динамика среднего балла по четвертям у каждого преподавателя, обзорная и расширенная аналитика с календарём каникул.
- **Экспорт и обои** — сводка оценок в PDF, карточки оценок в светлой и тёмной темах для мессенджеров, конструктор обоев расписания (вертикальные/горизонтальные, темы `Тёмная`/`Светлая`/`AMOLED`/`Material You`, текущая или следующая неделя, настройка полей) с установкой на экран блокировки или рабочий стол, экспорт расписания в `.ics` и JSON-бэкап пользовательских данных.
- **Виджеты и система** — 4 Jetpack Glance виджета (`Ближайший урок`, `Расписание на день`, `Средний балл`, `Домашка` с галочками), экран настройки каждого экземпляра (`WidgetConfigureActivity`), плитка Quick Settings, ярлыки приложения (App Shortcuts), живой таймер урока в шторке уведомлений.
- **Фон и уведомления** — WorkManager с экспоненциальным backoff, предзагрузка соседних недель по Wi-Fi, тихие часы, утренний брифинг, вечерняя сводка, пороги и приоритеты по предметам.
- **Адаптивный UI** — true edge-to-edge, Material 3 (динамические цвета, светлая/тёмная тема, 3 схемы цветов оценок), двухпанельная разметка на планшетах (`>= 840dp`) для `Дневника`, `Оценок` и `Домашки`.

---

## Архитектура

```text
core/model       # Pure Kotlin (JVM), без зависимостей от Android: сущности, контракты провайдеров, калькуляторы, склонения
core/storage     # Room (2 разделённые БД: granit_diary.db для кэша порталов и granit_user.db для данных пользователя), DataStore + Tink/Keystore
provider/spb     # Pure Kotlin (JVM): интеграция с dnevnik2.petersburgedu.ru (Ktor + OkHttp), DTO, мапперы, SpbPortalProvider, FakeSpbRemoteSource
app              # Jetpack Compose Material 3, Navigation 3, Koin, WorkManager, Jetpack Glance
baselineprofile  # Macrobenchmark-модуль (BaselineProfileGenerator + StartupBenchmark)
```

### Как подключить новый портал
1. Создайте модуль `:provider:<id>` (Pure Kotlin/JVM) с зависимостью от `:core:model`.
2. Реализуйте `PortalProvider` (описатель `PortalDescriptor`, `DiaryRemoteSource`, опционально `PortalAuthConfig` и `PortalAttachmentDownloader`).
3. Зарегистрируйте провайдер в `portalsModule` ([AppModules.kt](app/src/main/kotlin/ru/granit/diary/di/AppModules.kt)).
4. Экран входа, тихий рефреш, репозиторий, кэш и загрузчик вложений автоматически подхватят новый портал без правок UI.

### Две базы данных Room
- `granit_diary.db` — синхронизируемый кэш порталов с индексами по `studentId`, `dateEpochDay`, `subjectId`, `periodId`, `providerId`.
- `granit_user.db` — пользовательские данные (`homework_checks`, `personal_homeworks`, `grade_weight_overrides`, `lesson_notes`, `personal_attachments`, `schedule_changes`, `bell_profile_dates`), не затираются при сбросе схемы кэша.

---

## Безопасность и приватность

- Приложение работает напрямую с порталом без промежуточных серверов и телеметрии.
- Сессия (cookies/токены) шифруется с помощью **Google Tink + Android Keystore** и хранится только локально.
- При истечении сессии ЕСИА локальный кэш сохраняется.
- Демо-режим доступен только в `debug`-сборках.

---

## Стек

- **Kotlin** `2.5.0`, **AGP** `9.5.3`, `minSdk 26`, `targetSdk 37`
- **Jetpack Compose** + **Material 3** (`compose-bom 2026.12.00`), **Navigation 3** (`1.2.2`)
- **Jetpack Glance** (`1.2.0`)
- **Room** (`2.8.5`, KSP), **DataStore** (`1.3.0`), **Tink** (`1.24.0`)
- **Ktor** (`3.6.3`) + **OkHttp** (`5.5.1`), **kotlinx.serialization** (`1.13.0`)
- **Koin** (`4.2.2`), **WorkManager** (`2.12.0`)

---

## Сборка и проверка

Требуется **JDK 21** (или 17+) и установленный Android SDK.

```bash
# Юнит-тесты + сборка debug APK
./gradlew test assembleDebug

# Статический анализ Android Lint
./gradlew lintDebug

# Установка и запуск на подключённом устройстве
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n ru.granit.diary/.MainActivity
```

### Подписанная release-сборка (локально и в CI)
Задайте переменные окружения (в GitHub Actions — через Secrets):
- `GRANIT_KEYSTORE_PATH` (в CI декодируется из `GRANIT_KEYSTORE_BASE64`)
- `GRANIT_KEYSTORE_PASSWORD`
- `GRANIT_KEY_ALIAS`
- `GRANIT_KEY_PASSWORD`

```bash
./gradlew assembleRelease bundleRelease
```

---

## Дополнительно

- Правила разработки проекта: [AGENTS.md](AGENTS.md)
- Лицензия: **GNU AGPL-3.0** — см. [LICENSE](LICENSE)
