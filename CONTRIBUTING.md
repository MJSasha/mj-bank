# Разработка MJ Bank

## Среда и зависимости

Установите JDK 21 и Android SDK 36. Путь к SDK передайте через `ANDROID_HOME` или локальный `local.properties`. При обычном клонировании выполните `git submodule update --init`.

Приложение объявляет `dev.mjbase:mj-ui`. Gradle подключает его из закреплённого Git-коммита в `vendor/mj-base` через composite build. GitHub Actions и локальная сборка используют один коммит. Общий UI меняйте в MJ Base и обновляйте закреплённую ревизию отдельным изменением. [Гайд по миграции и компонентам](https://github.com/MJSasha/mj-base/blob/main/docs/AGENT-GUIDE.md).

## Карта приложения

| Что нужно изменить | Где искать |
| --- | --- |
| Вклады, продления и напоминания | `Portfolio.kt`, `DepositScreens.kt`, `Reminders.kt` |
| Сверка Дзен-мани и импорт PDF | `FreedomScreen.kt`, `ZenmoneySettingsScreen.kt` и тесты рядом |
| Тема, маршруты и настройки | `Theme.kt`, `MainActivity.kt`, `SettingsScreens.kt` |
| Обновления | Метаданные в манифесте, маршрут настроек и [контракт релиза](docs/UPDATES.md) |
| Сборка и публикация | `.github/workflows/android.yml`, `scripts/prepare-release.sh`, `scripts/publish-release.sh` |

Kotlin приложения находится в `app/src/main/java/dev/mjbank`. Для фикстур используйте демонстрационные вклады и выписки. Пользовательские данные, токены и ключи подписи остаются вне Git.

## Проверки и релиз

```sh
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
```

Для UI проверяйте тему, системный Back, свайпы, клавиатуру и узкое окно. Перед выпуском укажите новую версию в `gradle.properties` и добавьте запись в [CHANGELOG](CHANGELOG.md). CI подписывает и публикует APK после проверок. [Как устроен выпуск](docs/UPDATES.md).
