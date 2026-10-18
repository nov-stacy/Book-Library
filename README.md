# Моя библиотека

В этой папке находятся два полностью самостоятельных проекта:

- [`android-app`](android-app/) — основное Android-приложение, в котором хранится библиотека;
- [`desktop-client`](desktop-client/) — клиент для ноутбука: массовое распределение книг по коллекциям и проверка заполненности карточек.

У каждого проекта собственные Gradle Wrapper, настройки, документация и каталог сборки.

## Android

```sh
cd android-app
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' \
  ./gradlew testQaUnitTest assembleDebug lintDebug
```

Подробности: [`android-app/README.md`](android-app/README.md).

Правила оформления Android-приложения: [`android-app/docs/ui-style.md`](android-app/docs/ui-style.md).

## Клиент для ноутбука

```sh
cd desktop-client
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' \
  ./gradlew run
```

Пока клиент работает с локальным демонстрационным набором. Интерфейс распределения и проверки данных уже активен; безопасный протокол обмена с телефоном будет следующим этапом.

Подробности: [`desktop-client/README.md`](desktop-client/README.md).
