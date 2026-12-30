# Custom Runtime Splash Plugins (`.dex` / `.jar`) — 100% Over LAN HTTP

RJ Super Launcher lets you customize everything **over LAN HTTP without plugging USB/ADB into the TV**:

1. **Built-in Animated Styles (zero files needed)**: `hearts`, `glow`, `minimal`, `particles`, `none`.
2. **Custom Media & Theme Files over HTTP**: browse folders (`GET /api/v1/themes/assets?dir=...`), download files (`GET /api/v1/themes/assets/{path}`), upload (`PUT /api/v1/themes/assets/{path}`), and delete (`DELETE /api/v1/themes/assets/{path}`) for `PNG`/`JPG`/`WebP`/`GIF`/`JSON` files.
3. **Opt-in Java/DEX `SplashPlugin` (`DexClassLoader`) over HTTP**: compile a `SplashPlugin` class on your PC into a `.dex` (or `.jar`), enable `allowLocalDexPlugins: true`, upload it directly via `PUT /api/v1/themes/assets/plugins/starfield.dex`, pin the returned `sha256`, and activate via `PATCH /api/v1/themes/current`!

> **Security Model**:
> - `allowLocalDexPlugins` defaults to **`false`** (fail-closed). Uploading `.dex`/`.jar` files returns **`403 Forbidden`** until explicitly opted in.
> - When enabled, uploads are validated for DEX (`dex\n`) or JAR (`PK`) magic headers, capped at `2 MB`, and copied to app-private read-only `codeCacheDir` before loading. Any runtime exception safely falls back to the built-in `glow` splash.

---

## Build & Deploy `StarfieldSplash.java` Over HTTP (Zero USB/ADB)

### 1. Compile `.java` -> `.class` -> `.dex`

Requires `javac` (JDK 8+ targeting bytecode 8) and the Android SDK (`android.jar` + `d8`):

```bash
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
D8="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -n1)/d8"
OUT_DIR="$(mktemp -d)"

# Compile the plugin against Android API + SplashPlugin interface
javac --release 8 \
  -cp "$ANDROID_JAR:app/src/main/java" \
  -d "$OUT_DIR" \
  docs/plugins/StarfieldSplash.java

# Package only the plugin classes into starfield.dex (do NOT bundle SplashPlugin itself)
"$D8" --min-api 21 --output "$OUT_DIR" \
  "$OUT_DIR/custom/splash/StarfieldSplash.class"
mv "$OUT_DIR/classes.dex" "$OUT_DIR/starfield.dex"
```

### 2. Opt In, Upload `.dex` Over HTTP & Activate (Hot-Reloads Live)

```bash
export RJ_LAUNCHER_URL="http://mibox4.home.arpa:8788"

# 1) Enable opt-in DEX plugins
curl -fsS -X PUT -H 'Content-Type: application/json' \
  -d '{"allowLocalDexPlugins":true}' \
  "$RJ_LAUNCHER_URL/api/v1/ui/config"

# 2) Upload starfield.dex over HTTP (returns exact sha256!)
SHA256="$(curl -fsS -X PUT -H 'Content-Type: application/octet-stream' \
  --data-binary @"$OUT_DIR/starfield.dex" \
  "$RJ_LAUNCHER_URL/api/v1/themes/assets/plugins/starfield.dex" | jq -r '.sha256')"

# 3) Inspect plugins/ folder contents over HTTP
curl -fsS "$RJ_LAUNCHER_URL/api/v1/themes/assets?dir=plugins"

# 4) Activate splash plugin (with SHA-256 pinning)
curl -fsS -X PATCH -H 'Content-Type: application/json' \
  -d "{
    \"splash\": {
      \"enabled\": true,
      \"style\": \"plugin\",
      \"title\": \"Living Room\",
      \"subtitle\": \"Mi Box 4\",
      \"pluginDex\": \"plugins/starfield.dex\",
      \"pluginClass\": \"custom.splash.StarfieldSplash\",
      \"pluginSha256\": \"$SHA256\",
      \"showDemoTile\": true
    }
  }" \
  "$RJ_LAUNCHER_URL/api/v1/themes/current"
```

You can also retrieve any file back from the TV (`curl -fsS -o starfield.dex "$RJ_LAUNCHER_URL/api/v1/themes/assets/plugins/starfield.dex"`) or delete it (`curl -fsS -X DELETE "$RJ_LAUNCHER_URL/api/v1/themes/assets/plugins/starfield.dex"`).
