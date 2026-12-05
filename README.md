# TARHUN Glass

TARHUN Glass is a native Android home-screen widget app by TARHUN Technologies. It brings everyday information, such as the time or a manually tracked balance, to the home screen with a consistent frosted-glass design. A shared engine gives each widget the same styling controls while letting users customize individual instances.

The current accepted version is [0.2.1 Alpha](https://github.com/kirieska392/TARHUN-Glass/tree/v0.2.1-alpha). The project runs on Android 12 (API 31) or later.

## Preview

> Screenshot or short GIF of Glass Demo and Kaspi Glass on the home screen to be added.

<!-- Replace the placeholder above with: ![TARHUN Glass widgets on an Android home screen](docs/media/tarhun-glass-preview.png) -->

## What works today

- **Glass Demo** shows a live clock and localized date. The clock follows the system time format and time zone. Choose from compact, square, and wide layouts, subject to your launcher's grid.
- **Kaspi Glass** shows a manually entered balance in Kazakhstani tenge, with a hide control and a last-updated timestamp. Instances share the balance, while each keeps its own appearance. A shortcut opens Kaspi.kz if installed. The widget reads only the value entered in TARHUN Glass.
- **Widget setup** includes an in-app catalog, interactive previews, pinning on supported launchers, and independent themes, tints, opacity, and typography for each instance.
- **Typography** offers 14 bundled font families and the system font, separate settings for primary and secondary text, and local TTF/OTF import. Live clocks use the system font for imported faces. [Typography details](TYPOGRAPHY.md)
- **Offline operation** keeps balances, widget settings, and imported fonts on the device. No account is needed.

Widgets use a translucent surface by default. An optional wallpaper-blur experiment relies on Samsung One UI Home and varies by launcher and device. The 0.2.1 acceptance report records 10 of 10 checks passed on a Samsung Galaxy A36 running Android 17 and One UI 9.0, including confirmation that the previously blurry widget text now renders clearly. [Test results and launcher notes](PROGRESS.md)

## Technology

Kotlin and Gradle Kotlin DSL power the project. Jetpack Compose and Material 3 provide the app UI and previews. Android App Widgets use `AppWidgetProvider`, `RemoteViews`, and native `TextClock` views. Jetpack Preferences DataStore persists settings locally. Tests use JUnit and AndroidJUnitRunner.

## Requirements

- Git and JDK 17 or 21. Set `JAVA_HOME` to the JDK.
- Android SDK Command-line Tools, SDK Platform 36, Build-Tools 35.0.0, and Platform-Tools. Android Studio is optional and can install these packages through SDK Manager.
- An Android 12 (API 31) or newer emulator or device. Enable USB debugging on a physical device.
- Access to this private GitHub repository and an internet connection for the initial build. The included Gradle 8.13 Wrapper resolves the build dependencies automatically.

## Build, install, and run

The commands below use a Bash-style shell. On Windows, run the Gradle commands with `gradlew.bat`.

1. Clone the repository.

   ```bash
   git clone https://github.com/kirieska392/TARHUN-Glass.git
   cd TARHUN-Glass
   ```

2. Set `ANDROID_HOME` to your SDK installation and expose the command-line tools. Adjust the path for your machine.

   ```bash
   export ANDROID_HOME="$HOME/Android/Sdk"
   export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
   sdkmanager --licenses
   sdkmanager "platform-tools" "platforms;android-36" "build-tools;35.0.0"
   ```

3. Resolve dependencies and build the debug APK.

   ```bash
   ./gradlew :app:assembleDebug
   ```

4. Start an emulator or connect your phone. Verify that ADB lists the target, then install and launch the app.

   ```bash
   adb devices
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   adb shell am start -n tech.tarhun.glass/.MainActivity
   ```

5. In **Widgets** (**Виджеты**), choose Glass Demo or Kaspi Glass, then select **Add to Home screen** (**Добавить на экран**). If your launcher does not offer in-app pinning, add the widget from its home-screen widget picker.

Android requires matching signing certificates for an in-place update. If a previously signed alpha is installed, use an emulator or a separate test device for your local debug build. Uninstalling the existing app clears its local data.

### Run tests

```bash
./gradlew testDebugUnitTest lintDebug
./gradlew :app:connectedDebugAndroidTest
```

Run the connected tests on a dedicated test emulator or device. The Kaspi integration test writes a sample balance.

## Project structure

| Path | Responsibility |
| --- | --- |
| `app/` | Compose catalog, widget pinning and configuration, previews, diagnostics, and instrumentation tests |
| `glass-engine/` | Shared palettes, typography and font import, RemoteViews rendering utilities, and per-widget preferences |
| `widget-demo/` | Clock and date widget providers and layouts |
| `widget-kaspi/` | Kaspi balance widget, local balance storage, and actions |
| `gradle/wrapper/` | Pinned Gradle distribution and wrapper |

See the [architecture notes](ARCHITECTURE.md), [widget development guide](WIDGET_DEVELOPMENT.md), and [changelog](CHANGELOG.md).

## Roadmap

- Validate **Glass School** on a physical device, including schedule transitions, reboot recovery, and behavior when exact alarms are unavailable. The implementation is in a separate 0.3.0 Alpha pull request. [Glass School PR](https://github.com/kirieska392/TARHUN-Glass/pull/2)
- Expand launcher compatibility testing for widget sizing, wallpaper blur, and accessibility.

## Кратко по-русски

TARHUN Glass — приложение для виджетов Android с общим стеклянным оформлением. Текущая версия включает часы Glass Demo и Kaspi Glass с ручным вводом баланса. Настройки хранятся на устройстве. [Результаты проверок и ограничения](PROGRESS.md)

## License

Original TARHUN Glass source code is available under the MIT License. Bundled fonts are distributed under the SIL Open Font License 1.1 and retain their own notices. [MIT license](LICENSE) · [Bundled font licenses](glass-engine/src/main/assets/tarhun_fonts/licenses)
