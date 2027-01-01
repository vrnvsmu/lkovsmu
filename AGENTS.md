# ЛКО ВГМУ · старт для агента

Сначала определите платформу. В этом репозитории разные ветки содержат разные приложения. Сверьте `git status -sb`, SHA и номер сборки. При работе через GitHub задавайте `ref` явно. Для задачи достаточно одной строки карты ниже и теста рядом с ней.

| Цель | Ветка | Откуда начать |
| --- | --- | --- |
| Android, включая планшеты | [verify/unik-android](https://github.com/vrnvsmu/lkovsmu/tree/verify/unik-android) | [Код и тесты по задачам](https://github.com/vrnvsmu/lkovsmu/blob/verify/unik-android/docs/ANDROID.md) |
| iPhone и iPad | [ios/lko](https://github.com/vrnvsmu/lkovsmu/tree/ios/lko/ios) | [Обработчики, состояние и проверки](https://github.com/vrnvsmu/lkovsmu/blob/ios/lko/docs/IOS.md) |
| Обе платформы, решения и выпуск | [main](https://github.com/vrnvsmu/lkovsmu/tree/main) | [Передача проекта](https://github.com/vrnvsmu/lkovsmu/blob/main/docs/HANDOFF.md) · [Сборки JSON](https://github.com/vrnvsmu/lkovsmu/blob/main/docs/builds.json) |

`main/app` содержит Android 2.7.0. В `ios/lko/app` оставлена 2.7.7. Не используйте их как основу текущего Android. `design/unik` и `verify/lko-2.7.0` нужны для исторических сравнений. При правке обеих платформ работайте в двух ветках. Избегайте слияния старого `app/` поверх рабочего.

## Эта ветка · Android

Путь `app/src/main/java/ru/vrngmu/lko/`. Перейдите к разделу [docs/ANDROID.md](docs/ANDROID.md). Для UI обычно нужен `ui/screens/`, для жестов ещё `ui/theme/SlideTrack.kt`, для данных `data/api/` и `data/parser/`. Тесты в `app/src/test/java/ru/vrngmu/lko/`. JDK 17, `bash gradlew testDebugUnitTest`, для устройства `bash gradlew :app:assemblePerformance`. Проверяйте номер и суффикс пакета в `app/build.gradle`.

## Договорённости

- Общение и интерфейс на русском. Android служит ориентиром для iOS по поведению, жестам, состояниям и плавности. Проверяйте крупный текст и планшеты. Числа выбирают дату внутри строки, свайп по парам меняет период.
- Вход внутри приложения, сохранение по выбору пользователя. Обычные разделы открываются внутри клиента. Для подачи заявления предусмотрена официальная форма. Серверного проекта в репозитории нет. [Контракт ЛКО](https://github.com/vrnvsmu/lkovsmu/blob/main/README.md#contract) описывает HTML и Livewire.
- Для тестов используйте вымышленные данные. В Git, артефакты и логи не включайте пароли, cookies, токены, реальные HAR, фото и записи экранов студентов.
- Разделяйте проверки CI и результаты на устройстве. После изменения обновите локальную карту и данные выпуска в `main`, когда сборка готова. Укажите ветку, SHA кода, ссылку на запуск и что осталось проверить. При передаче двух установщиков пользователь предпочитает один ZIP с APK performance и неподписанным IPA.
