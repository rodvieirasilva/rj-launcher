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
- Direct sideload builds are signed with the fixed `app/debug.keystore` so `adb install -r` and in-app self-updates upgrade in place on Mi Box 4 without losing the default HOME activity.
- Pushing a `v*` tag matching `app/build.gradle`'s `versionName` (e.g. `git tag -a v2.0.0 -m "v2.0.0" && git push origin v2.0.0`) triggers `.github/workflows/build.yml`:
  1. `secrets` (Gitleaks) and `verify-and-build` (shellcheck, shfmt, actionlint, BATS, JUnit + >=80% JaCoCo, Android Lint `warningsAsErrors`, debug + minified R8 release APKs + R8 `mapping.txt`) run with `contents: read`.
  2. Only after both pass, the tag-only `release` job (`contents: write`) verifies tag == `versionName` and `sha256sum -c`, then publishes the GitHub Release with `rj-super-launcher.apk` and `rj-super-launcher.apk.sha256`.
- Installed launchers automatically discover new GitHub Releases over HTTPS, verify the `.sha256` digest, notify on screen when foregrounded, and install in place via `SuperSettingsOverlay`, `POST /api/v1/update/install`, or MCP `install_update`.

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
