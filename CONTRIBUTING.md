# Как внести вклад в «Гранит»

## Локальная сборка и проверки

Требуется JDK 21 и Android SDK:

```bash
./gradlew test assembleDebug lintDebug --no-daemon
```

Перед отправкой PR убедитесь, что:
- проходят юнит-тесты во всех модулях (`:core:model`, `:core:storage`, `:provider:spb`, `:app`);
- `lintDebug` не выдаёт ошибок;
- в коммитах нет cookies, токенов, паролей, `.har`-файлов и дампов БД;
- все строки UI написаны на русском языке, а числа выводятся с `tabular()`.

## Как подключить новый региональный портал

Вся специфика конкретного портала должна быть изолирована в отдельном pure-Kotlin модуле `:provider:<id>` без зависимостей от Android.

1. Создайте модуль `:provider:<id>` с зависимостью от `:core:model` и добавьте его в `settings.gradle.kts`.
2. Реализуйте `DiaryRemoteSource` (ученики, периоды, уроки, оценки, ДЗ, при необходимости учителя и итоговые оценки).
3. Реализуйте `PortalProvider` (образец: `provider/spb/src/main/kotlin/ru/granit/diary/provider/spb/SpbPortalProvider.kt`):
   - заполните `PortalDescriptor`: `id`, `displayName`, `shortName`, `description`, `authKind`, `baseUrl`, а также опциональные `authButtonLabel` и `sessionExpiredHint` (чтобы UI не содержал названий чужого портала);
   - при `PortalAuthKind.WEB_VIEW_COOKIES` задайте `PortalAuthConfig` (базовый URL, URL входа, маркеры авторизационных кук и разделов приложения);
   - при поддержке вложений реализуйте `PortalAttachmentDownloader`.
4. Зарегистрируйте провайдер в `portalsModule` (`app/src/main/kotlin/ru/granit/diary/di/AppModules.kt`).
5. Добавьте контрактный тест по образцу `SpbPortalContractTest`, проверяющий `descriptor`, `authConfig`, `PortalRegistry` и мапперы на *обезличенных* JSON-фикстурах.

## Правила архитектуры

- UI и виджеты читают данные только из Room (`Flow`), не ходят в сеть напрямую.
- Кэш порталов (`granit_diary.db`) отделён от пользовательских данных (`granit_user.db`).
- Не добавляйте хардкод расписания или эвристики вроде подстановки уроков с прошлой недели.
- См. подробнее [AGENTS.md](AGENTS.md).
