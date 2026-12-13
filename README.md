![MJ Bank — личный реестр вкладов](docs/images/banner.svg)

# MJ Bank

Android-приложение для учёта вкладов в нескольких банках. Хранит договоры на устройстве, показывает капитал по валютам и напоминает о сроке закрытия. Раздел поиска доступен с первого запуска и сравнивает продукты банков России, Казахстана и Сербии.

[![Скачать APK](https://img.shields.io/badge/Скачать-MJBank.apk-254E8E)](https://github.com/MJSasha/mj-bank/releases/latest/download/MJBank.apk)

[Wiki](https://github.com/MJSasha/mj-bank/wiki) · [Инструкция в репозитории](docs/wiki/Home.md) · [Изменения](CHANGELOG.md)

![Портфель вкладов, карточка договора и расписание напоминаний](design/portfolio.png)

## Сборка

Требуются JDK 21 и Android SDK 36. Укажите путь к SDK через `ANDROID_HOME` или `local.properties`.

```sh
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
```

Отладочный APK находится в `app/build/outputs/apk/debug/app-debug.apk`. Подписанные выпуски и встроенное обновление описаны в [инструкции выпуска](docs/UPDATES.md).

## Макеты и семейство MJ

[Дизайн-документ](DESIGN.md) · [Интерактивные макеты](design/index.html) · [Анимация запуска](design/brand/startup.gif)

Для просмотра макетов откройте `design/index.html` в браузере. Каталог банков и знаки включены в APK. Поиск использует отдельный поставляемый каталог продуктов и ссылки на официальные страницы. Проверенные ставки доступны до 24 часов с момента проверки или до истечения акции. Остальные условия уточняются на странице банка.

[MJ Watch](https://github.com/MJSasha/mj-watch) · [MJ Reader](https://github.com/MJSasha/mj-reader) · [MJ Anime](https://github.com/MJSasha/mj-anime)

## Codex setup

- **CodeGraph.** Install the [CodeGraph CLI](https://github.com/colbymchenry/codegraph) and run `codegraph init --yes` at the repository root. Codex reads the project MCP configuration from `.codex/config.toml` in a trusted workspace.
- **Taste Skill.** Install the web design skill for your Codex user with `npx skills add Leonxlnx/taste-skill --skill design-taste-frontend --agent codex --global --yes`. Invoke it as `$design-taste-frontend` for web UI work.
- **Impeccable.** Invoke `$impeccable` to use the project copy under `.agents/skills/impeccable`.
