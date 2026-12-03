# Подключение нового виджета

Используйте `:widget-demo` как пример системного провайдера. Для нового виджета достаточно добавить Gradle-модуль, зарегистрировать его провайдеры и подключить запись каталога. Модель Glass Engine остаётся общей для всех модулей.

## 1. Добавьте Android Library

1. Создайте отдельный каталог с `build.gradle.kts`, собственным namespace и манифестом. Укажите `com.android.library`, Kotlin, SDK 36 и `minSdk = 31`. Добавьте зависимость `implementation(project(":glass-engine"))`.
2. Зарегистрируйте модуль в `settings.gradle.kts` и добавьте `implementation(project(":имя-модуля"))` в `:app`.
3. Объявите `AppWidgetProvider` в манифесте библиотеки с `exported="false"`, событием `APPWIDGET_UPDATE`, названием и ссылкой `android.appwidget.provider` на XML. Используйте уникальные имена ресурсов.

## 2. Опишите размеры и RemoteViews

Задайте `initialLayout`, `previewLayout`, `targetCellWidth` и `targetCellHeight`, минимальные и максимальные границы в dp, `resizeMode` и категорию `home_screen`. Для разных стартовых размеров можно регистрировать разные провайдеры поверх одной реализации. Укажите подходящий вариант для малых габаритов. Проверяйте фактический выбор `SizeF` у хоста на разных сетках и в обеих ориентациях.

Разметка хоста поддерживает стандартные RemoteViews-компоненты. Поместите заливку, границу и содержимое в отдельные слои внутри скруглённого контейнера по примеру `demo_widget.xml`. Переиспользуйте `@drawable/glass_clip` и `@drawable/glass_reflection`. Каждому варианту передайте один и тот же `GlassStyle` и примените палитру к тексту и заливке.

```kotlin
val capabilities = LauncherCapabilities.read(context)
val mode = resolveGlassMode(style.requestLauncherBlur, capabilities.samsungHome)
val surface = GlassRemoteViews(style, mode)

surface.applyBackground(views, surfaceId)
surface.applyText(views, clockId, surface.day.text, surface.night.text)
```

Для обычного варианта передайте ID собственного слоя заливки. Если модуль участвует в эксперименте Samsung, экспериментальный вариант должен иметь отдельный слой `@android:id/background` и штатные метаданные ресурсов, описанные в [PROGRESS.md](PROGRESS.md). В альтернативном макете используйте обычный ID. Проверяйте эксперимент отдельно на совместимом устройстве. Для обычного предпросмотра в Compose применяйте `GlassSurface.palette(style, isSystemInDarkTheme())`.

## 3. Настройки, конфигурация и обновления

- Получайте стиль через `GlassPreferences.initializeWidget(id)` при первом рендеринге. Метод сохраняет текущие общие настройки за этим Android ID. Вызов `saveWidget(id, style)` меняет только этот экземпляр.
- При конфигурации примите `EXTRA_APPWIDGET_ID`, проверьте, что он числится за одним из ваших провайдеров, и заранее установите `RESULT_CANCELED`. После сохранения обновите `AppWidgetManager` и верните `RESULT_OK` с тем же ID. Привяжите к виджету неизменяемый `PendingIntent` с уникальным request code.
- При удалении вызывайте `removeWidgets`. При получении `APPWIDGET_RESTORED` перенесите стиль через `restoreWidgets(oldIds, newIds)` до публикации представлений для новых ID. Координируйте обновления и записи в контроллере модуля, чтобы параллельный рендер не опубликовал старое состояние.
- Собственные параметры виджета храните в ключах, включающих имя модуля и Android ID. Сохраняйте совместимость старых записей через значения по умолчанию и миграции. Обновляйте представление по системным событиям и при сохранении. Для долгой работы применяйте подходящий системный планировщик.

## 4. Зарегистрируйте модуль в каталоге

Добавьте запись `WidgetCatalogEntry` в `WidgetCatalog.kt` с уникальным ключом, названием, описанием, непустым списком форматов и функцией Compose-предпросмотра. В `pin` передайте выбранный по индексу `ComponentName` в `AppWidgetManager.requestPinAppWidget`. `refresh` обновляет экземпляры модуля, `installed` возвращает стиль каждого размещённого ID, а `edit` открывает Activity конфигурации для ID. Общие экраны используют эту запись для каталога, предпросмотра и списка экземпляров.

## 5. Добавьте типографику

Применяйте `GlassStyle.typography.value` к основному значению и `GlassStyle.typography.supporting` ко второстепенным данным. Для статического текста передайте в `GlassWidgetText.apply` границы в dp, доступное описание и `WidgetTextSlot` с идентификаторами обычного TextView, резервного ImageView и FrameLayout для выбранной нативной гарнитуры. У резервного ImageView задайте `adjustViewBounds="false"` и `scaleType="centerInside"`. Для часов используйте `GlassRemoteViews.applyClock` с исходным `TextClock` и контейнером для выбранного варианта. Оба пути работают через RemoteViews. Пример статического текста находится в `KaspiRenderer.kt`, пример часов в `DemoRenderer.kt`. Для закрытых данных формируйте описание и пиксели после применения маски. [TYPOGRAPHY.md](TYPOGRAPHY.md)

Параметры, которые нужно восстановить и удалить вместе со стилем, можно записать через опциональный аргумент модуля в `GlassPreferences.saveWidget`. Зарегистрируйте обработчики удаления и смены ID с тем же идентификатором модуля.

## 6. Проверьте модуль

Соберите `:app:assembleDebug` и запустите `testDebugUnitTest`, `lintDebug` и доступные инструментальные тесты. Добавьте два экземпляра, измените оформление одного, перезапустите приложение, смените системную тему и часовой пояс. Проверьте доступные размеры, поведение на обычном лаунчере, сохранение настроек при обновлении APK и удаление экземпляра.

Каталог Alpha содержит Glass Demo и Kaspi Glass. Будущие модули — Glass Battery, Glass Weather, Glass Music, Glass System, Glass Subscriptions и Glass Calendar.
