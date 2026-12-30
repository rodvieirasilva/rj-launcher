# Release Process (`rj-launcher`)

## Versioning
- Semantic Versioning (`MAJOR.MINOR.PATCH`) in `app/build.gradle` (`versionName`) and monotonically increasing integer `versionCode`.
- Build metadata (`versionName`, `versionCode`, 7-char `GIT_SHA`, `BUILD_TIME_UTC`) is injected into `BuildConfig` at build time and exposed on `GET /version` and inside the TV Super Launcher Settings overlay.

## Pre-Release Checklist
1. Update `versionCode` and `versionName` in `app/build.gradle`.
2. Run full verification locally:
   ```bash
   mise run check
   ```
   This verifies Android Lint, `bash -n`, `shellcheck`, `shfmt`, `actionlint`, JUnit tests, JaCoCo >= 80% line coverage, R8 minified release build, and `gitleaks` history scan.
3. If Mi Box 4 is reachable on LAN, install and smoke-test:
   ```bash
   ./scripts/deploy-adb.sh --build
   ./scripts/smoke-api.sh --url http://192.168.15.211:8788
   ```
4. Verify no local secrets (`local.properties`, `.env`) are staged in `git status`.

## Signing & Distribution
- Direct sideload builds are signed with the fixed `app/debug.keystore` so `adb install -r` upgrades in place on Mi Box 4 without losing the default HOME activity.
- Pushing a `v*` tag (e.g. `git tag v2.0.0 && git push origin v2.0.0`) triggers `.github/workflows/build.yml`, which runs Gitleaks, tests, coverage, lint, builds the R8 release APK, generates `rj-super-launcher.apk.sha256`, and attaches both to the GitHub Release.

## Rollback Procedure
1. Download the previous release APK (`rj-super-launcher.apk`) and verify its SHA-256 checksum.
2. Downgrade over ADB:
   ```bash
   adb install -r -d rj-super-launcher.apk
   ```
3. Or restore the stock Android TV launcher:
   ```bash
   adb shell pm enable com.google.android.tvlauncher
   adb shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity
   ```
