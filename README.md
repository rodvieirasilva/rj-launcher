# Mi Box Launcher

> Not affiliated with Xiaomi. Mi Box is a trademark of Xiaomi Inc.
> All other app names and trademarks shown in the screenshots belong to
> their respective owners.

A fast, minimal home screen for the **Xiaomi Mi Box 4** (Android TV 9). Five pinned apps up front, every other app one button away, and nothing else in the way.

![Home screen](docs/screenshot-home.png)

![All apps](docs/screenshot-apps.png)

## Features

- **Featured row.** Your five favourite apps as large cards. The hero above shows the focused app.
- **All apps.** The Apps button in the left rail shows every other installed app in a grid. It opens as soon as the button is focused, with no extra click.
- **Remote and mouse.** D-pad and OK work everywhere. A mouse or air mouse moves the selection on hover, and a click launches.
- **Settings gear** in the top bar, also bound to the remote's Menu key.
- **Light on the hardware.** Plain Java and Android Views, no libraries, no network access, no pictures bundled. The background is drawn in code, and animations only use transform and alpha.
- **Stays current.** The app list refreshes when you install or remove apps.
- **TV safe.** Content is inset from the screen edges, so TV overscan does not cut it off.

Arabic UI labels, left-to-right layout. `minSdk 21`, `targetSdk 34`. Tested on a Mi Box 4 running Android 9.

## Install

Download `mibox-launcher.apk` from the [latest release](https://github.com/YASSEROVIC/mibox-launcher/releases/latest).

1. On the box: Settings > Device Preferences > About, press **Build** seven times. Then in Developer options turn on **USB debugging**.
2. From a computer on the same network: `adb connect <box-ip>:5555`, and accept the prompt on the TV.
3. Note the current home app, so you can undo this later:
   ```
   adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
   ```
4. Install: `adb install -r mibox-launcher.apk`
5. Make it the default home:
   ```
   adb shell cmd package set-home-activity app.mibox.launcher/.MainActivity
   ```
6. Press **Home**. On some firmware the Home button still opens the stock launcher. Disable the stock one **after** you have confirmed this launcher works:
   ```
   adb shell pm disable-user --user 0 <package-from-step-3>
   ```

### Undo

```
adb shell pm enable <old-package>
adb shell cmd package set-home-activity <old-component-from-step-3>
adb uninstall app.mibox.launcher
```

## Change the pinned apps

Edit `app/src/main/java/app/mibox/launcher/Pins.java`. Each pin is matched by package name, then exact app name, then part of the name. To list package names on the box:

```
adb shell pm list packages | grep -i -E "youtube|netflix"
```

## Build

You need JDK 17, the Android SDK (platform 34) and Gradle 8.9 or newer:

```
gradle assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

The APK is signed with a fixed debug key committed at `app/debug.keystore` on purpose, so new builds can update an installed copy with `adb install -r`. Do not use this key for anything else.

### Releases

A GitHub Actions workflow (`.github/workflows/build.yml`) builds the APK for you. Every push to `main` produces a downloadable build artifact. Pushing a tag that starts with `v`, such as `v1.0.1`, attaches `mibox-launcher.apk` to a GitHub release, so you never need Android Studio just to get the file.

## Not included

- Rearranging or hiding apps from the TV itself. The pinned list lives in `Pins.java`.
- Custom fonts. The launcher uses the system font.

---

**بالعربي:** شاشة رئيسية خفيفة لجهاز Xiaomi Mi Box 4. خمسة تطبيقات مثبّتة في الأعلى، وزر التطبيقات في الشريط الجانبي يعرض الباقي فوراً بدون ضغط. تعمل بالريموت وبالماوس (التحديد بالتمرير والضغط للفتح).

## License

Released under the [MIT License](LICENSE).
