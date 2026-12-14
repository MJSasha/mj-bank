![MJ Bank — личный реестр вкладов](docs/images/banner.svg)

# MJ Bank

Личный реестр банковских вкладов для Android. Ведите договоры по разным банкам и валютам, смотрите прогноз дохода и получайте напоминания о сроках. Договоры и история хранятся на устройстве.

[![Скачать Android APK](https://img.shields.io/badge/Скачать-MJBank.apk-254E8E)](https://github.com/MJSasha/mj-bank/releases/latest/download/MJBank.apk)

[Выпуски](https://github.com/MJSasha/mj-bank/releases) · [Что изменилось](CHANGELOG.md) · [Руководство пользователя](docs/wiki/Home.md)

## Возможности

- Реестр активных и закрытых вкладов, суммы по валютам и календарь погашений.
- Прогноз дохода, история продлений и уведомления о закрытии договора.
- Сверка списаний с Дзен-мани, включая импорт банковского PDF. Интеграция включается в настройках.

![Обзор портфеля, карточка вклада и напоминания](design/portfolio.png)

## Установка и обновление

Требуется Android 8.0 или новее. Скачайте APK из последнего выпуска и подтвердите установку в Android. В дальнейшем проверяйте новые версии через **Настройки → Обновления**. Устанавливайте обновление поверх текущей версии, чтобы сохранить данные.

## Разработка

```sh
git clone --recurse-submodules https://github.com/MJSasha/mj-bank.git
cd mj-bank
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

Требуются JDK 21 и Android SDK 36. Для уже клонированного репозитория запустите `git submodule update --init`. Отладочный APK находится в `app/build/outputs/apk/debug/app-debug.apk`. Для инструментальных тестов запустите `./gradlew :app:connectedDebugAndroidTest` с Android-эмулятором.

[Правила разработки](CONTRIBUTING.md) · [Дизайн](DESIGN.md) · [Выпуск и подпись](docs/UPDATES.md) · [Инструкции для агентов](AGENTS.md)

## Семейство MJ

MJ Bank использует [MJ Base](https://github.com/MJSasha/mj-base) для темы, заставки, навигации, контролов и обновлений. Другие приложения семейства — [MJ Watch](https://github.com/MJSasha/mj-watch), [MJ Reader](https://github.com/MJSasha/mj-reader) и [MJ Anime](https://github.com/MJSasha/mj-anime).
