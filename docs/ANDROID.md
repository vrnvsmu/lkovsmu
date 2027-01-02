# Android · карта изменений

Ветка `verify/unik-android`. Текущая версия 2.8.11 (33), `.fast2811` и `.guide2811`. [Предыдущий код 2.8.6, versionCode 28](https://github.com/vrnvsmu/lkovsmu/tree/4705d4cf3a3d69b2b645847c3b83cd928b6d02a1). [Общие требования и различия платформ](https://github.com/vrnvsmu/lkovsmu/blob/main/docs/HANDOFF.md). Ссылки ниже ведут в эту ветку. Пакет исходников `app/src/main/java/ru/vrngmu/lko/`. Тесты [здесь](../app/src/test/java/ru/vrngmu/lko).

## Куда идти по симптому

| Сценарий | Файлы и решение | Тест или наблюдение |
| --- | --- | --- |
| Свайп по списку занятий | `ScheduleLayout` → `periodSwipe` на всей LazyColumn, кроме календаря и фильтров. Проверить пустую область и правую колонку на планшете | `NavigationTest.emptyScheduleViewportSwipesByCurrentPeriod` |
| Свайп по числам листает страницу | [ScheduleScreen](../app/src/main/java/ru/vrngmu/lko/ui/screens/ScheduleScreen.kt) → `CalendarGrid` → [SlideTrack](../app/src/main/java/ru/vrngmu/lko/ui/theme/SlideTrack.kt). Родительский `swipe` переключает период, дочерний жест потребляет движение | `NavigationTest.dragAlongDatesCommitsOnceOnRelease`, `onlyDatesOfThisMonthAreSelectable` |
| При возврате потеряны месяц и число | `ScheduleScreen` → `epoch`, `monthDay`, `compactMode`, `setMode`. Повторный выбор расписания и возврат из другой вкладки имеют разный смысл | `scheduleReselectReturnsTodayButTabSwitchPreservesDateAndMode`, `monthStaysOpenAndRemembersDayWhenSwitchingTabs` |
| Меню прыгает под пальцем | [Navigation](../app/src/main/java/ru/vrngmu/lko/ui/screens/Navigation.kt) → `BottomTabs`, для переключателей `LensBar`. Границы жеста зависят от исходной вкладки | `bottomDragSelectsOneTabAndCanReturnWithoutMovingTheDock` |
| Подсказка перекрывает панель, тень в углах | [FirstRun](../app/src/main/java/ru/vrngmu/lko/ui/screens/FirstRun.kt) → `ScheduleHint`, `highlightHint`. Координаты зависят от шага, высоты, ширины и положения панели | [PreviewTest](../app/src/test/java/ru/vrngmu/lko/PreviewTest.kt) → `guide`, снимки `intro`, `pencil`, `notes` |
| Тема пропала при переносе панели | Шапка `ScheduleScreen`, `ThemeMenu`. Карандаш или галочка в строке режимов месяца. Проверьте два положения и длинное название месяца | `PreviewTest` сравнивает координаты светлой темы и поиска, `themeMenuChangesPaletteAndRestoresSystemMode` проверяет системный режим |
| Карточки скачут, несколько оценок не помещаются | `ScheduleDays.kt`, `Lesson.kt`, `DayLessons` и `ScheduleLayout`. Проверьте границы недель, счётчик, время и присутствие оценок | `cardsKeepHeightAcrossDatesAndWhileLive`, `fourMarksAreStackedToTheRightWithoutChangingCardHeight` |
| Пустое расписание или чужие оценки | `MainViewModel`, `Timetable.kt`, `Diary.kt`. Проверьте источник, месяц и ключ группы либо преподавателя, затем совпадение дат и предмета | `TimetableTest`, `ScheduleDaysTest`. На чужих расписаниях не выводить личные отметки |
| Недельная таблица и пропуски | `WeekJournal.kt`, `WeekSubject.kt`, `Diary.outcomes`. Отдельный запрос week, сохраняет занятия без оценки. Узкое окно переносит название над семью днями. WeekDetails запрашивает showDayLessons по нажатию, weekLessons сопоставляет события по ID. Нажатие на число открывает список за день, повторное возвращает неделю. missedDays даёт красную линию в шапке. При отсутствии расписания weekDetails ждёт его до 1,8 с | `TimetableTest.latinAbsenceInScheduleHistoryAndWeek`, `weeklyGridCoversBothYears`, `PreviewTest` |
| История, рейтинг, тема оценки или зачётка | `ProgressScreen.kt`, `GradesScreen.kt`, `LkoParser.kt`. Отдельно проверяйте год, семестр, занятие, подробности и повторы | `journalSeparatesDifferentClassTimesAndKeepsEachSemesterRating`, `previousYearRetriesAndSemesterRowsShowTheirTeacher` |
| Вход сбрасывается, оповещения дублируются | `LoginScreen`, `LoginCheck`, `LkoNetworkClient`, `Accounts`, `Vault`, `GradeJob`. Сначала узнайте, какой пакет запущен | `LoginTest`, `ContinuityTest`, `GradeJobTest`, перезапуск с флажком и без него |
| Профиль, группа, приказы, услуги | `DashboardScreen`, `ProfileScreen`, `OrdersScreen`, `ServicesScreen`, `ServicePortal` и `LkoParser` | `PortalTest`, ручная проверка открытия раздела без отправки заявления |
| Личные дела и календарь | `StudyPlan.kt` и `LessonReminder.kt`. Системное событие создаётся в редакторе. В этой версии старые дела можно редактировать и удалять | `tasksPersistSeparatelyForEachProfile`, `calendarDraftContainsTheNoteAndExactMoscowSlot` |

[Прямые ссылки на остальные классы](../README.md#architecture) · [Логика оценок](../README.md#grades) · [Разрешения и данные](../README.md#privacy).

## Что считать эталоном при переносе на iPhone

1. У каждой строки календаря семь позиций. `valid` ограничивает первый и последний ряд месяца. В `SlideTrack` координата превращается в дробную позицию, ближайшая ячейка управляет выделением. `CLOCK_TICK` вызывается при смене допустимой даты. Касание и протягивание обрабатываются отдельно.
2. Во время движения меняется `drag`. `change.consume()` исключает одновременный перелист периода. Отмена сбрасывает предпросмотр. `onDragEnd` вызывает `pickDate` один раз для допустимой ячейки. В 7д открывается день, в 30д остаётся месяц с выбранным днём. При редактировании меняется красная отметка.
3. `BottomTabs` фиксирует `anchor` в начале движения. Центры рассчитаны с учётом широкой активной вкладки. `animateFloatAsState` двигает выделение, `graphicsLayer` переносит фон, действие выбирается на отпускании. Проверяйте обратный ход без смены вкладки и быстрое повторное касание.
4. У `ScheduleHint` скругление 23 dp, обводка 2 dp с прозрачностью цвета 0,75, `shadowElevation = 0.dp`. У подсвечиваемого элемента собственная рамка. Проверьте раскрытие, сворачивание и все пять шагов. `ThemeMenu` находится перед поиском независимо от `bottomControls`.

## Если тормозит планшет

Сначала сравните одну последовательность в `performance` после холодного старта и при повторном открытии. Фиксируйте отдельно задержку данных и пропуски кадров. В `ScheduleLayout` проверьте `LazyColumn`, стабильность ключей, высоту отступа под панелью и `hideWeek`. В журнале проверьте повторное использование месяцев при переходе из расписания. В широкой компоновке нужны минимум 740 × 330 dp. Проверьте портрет, альбом и узкое окно. [Процедура замера](../README.md#android-perf).

## Воспроизведение и доставка

Из корня этой ветки с Temurin 17 и Android SDK 34, минимальный API 26.

```bash
bash gradlew :app:testDebugUnitTest --tests 'ru.vrngmu.lko.NavigationTest.dragAlongDatesCommitsOnceOnRelease'
bash gradlew --no-daemon --console=plain assembleDebug testDebugUnitTest
bash gradlew --no-daemon --console=plain :app:assemblePerformance
```

- [verify-unik.yml](../.github/workflows/verify-unik.yml) срабатывает на push в ветку, включая документацию. [Прогон кода 2.8.4](https://github.com/vrnvsmu/lkovsmu/actions/runs/53188919657) дал 95 тестов в 9 наборах. Снимки `UI-preview` относятся к Debug. Локально смотрите `app/build/preview/` и `app/build/reports/tests/testDebugUnitTest/index.html`.
- [android-performance.yml](../.github/workflows/android-performance.yml) срабатывает на `app/**` или изменение самого workflow. [Проверенный APK](https://github.com/vrnvsmu/lkovsmu/actions/runs/53188919580) берите из `LKO-2.8.4-performance`. Локальный путь `app/build/outputs/apk/performance/app-performance.apk`. R8 включён, отладка выключена, подпись тестовая. Для диагностики обфускации сохраняйте `mapping.txt` от этой же компиляции.
- Перед выпуском согласуйте [Gradle](../app/build.gradle), [название приложения](../app/src/performance/AndroidManifest.xml), проверку package ID и имя файла в workflow. `.fast284` устанавливается рядом с `.fast283` и `.guide284`. Локальные данные раздельные. При другой подписи поверх того же пакета обновление может не установиться. Удалять прежнюю установку без проверки её данных не следует.
Выбранный тип из scheduleTypes сохраняется в пустом месяце. Цвета результата задают examScore и gradeTint, цвета цифр журнала — weekInk.
Зачётка открывается из DashboardScreen через маршрут book. ProgressScreen содержит только журнал. При повторном входе в расписание используйте сохранённый каталог типов, а не только записи загруженного месяца.
