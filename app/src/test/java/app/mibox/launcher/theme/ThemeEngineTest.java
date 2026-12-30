package app.mibox.launcher.theme;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ThemeEngineTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void builtInThemesAndTokenParsingRoundTrip() throws Exception {
        assertEquals(8, BuiltInThemes.all().size());
        assertNotNull(BuiltInThemes.byId("navy"));
        assertNotNull(BuiltInThemes.byId("tokyo-night"));
        assertNotNull(BuiltInThemes.byId("catppuccin"));
        assertNotNull(BuiltInThemes.byId("oled"));

        assertEquals(0xFF112233, ThemeTokens.parseColorHex("#112233"));
        assertEquals(0x80112233, ThemeTokens.parseColorHex("#80112233"));
        assertEquals("#112233", ThemeTokens.formatColorHex(0xFF112233));
        assertEquals("#80112233", ThemeTokens.formatColorHex(0x80112233));

        JSONObject override = new JSONObject()
                .put("colors", new JSONObject().put("accent", "#FF55AA").put("ring", "#FFD166"))
                .put("layout", new JSONObject().put("cardRadiusDp", 20).put("cardColumns", 5).put("focusScale", 1.09))
                .put("backdrop", new JSONObject().put("style", "aurora").put("showHearts", false).put("ribbonIntensity", 1.2));

        ThemeTokens merged = BuiltInThemes.NAVY.withOverrides(override);
        assertEquals(0xFFFF55AA, merged.accent);
        assertEquals(0xFFFFD166, merged.ring);
        assertEquals(20f, merged.cardRadiusDp, 0.01f);
        assertEquals(5, merged.cardColumns);
        assertEquals(ThemeTokens.BACKDROP_AURORA, merged.backdropStyle);
        assertFalse(merged.showHearts);

        JSONObject serialized = merged.toJson();
        assertEquals("#FF55AA", serialized.getJSONObject("colors").getString("accent"));
        assertEquals("aurora", serialized.getJSONObject("backdrop").getString("style"));
    }

    @Test
    public void themeRegistryLoadsFromDeviceFolderSupportsInheritanceAndHotReloads() throws Exception {
        File internalDir = tmp.newFolder("internal-themes");
        File externalDir = tmp.newFolder("external-themes");
        ThemeRegistry registry = new ThemeRegistry(Arrays.asList(internalDir, externalDir));

        // Sample template created in writable external folder
        assertTrue(new File(externalDir, "sample-theme.json.example").exists());
        assertEquals(8, registry.listThemes().size());

        AtomicInteger reloadEvents = new AtomicInteger();
        registry.addListener(reloadEvents::incrementAndGet);

        // Drop a custom JSON theme directly into the device folder
        File dropped = new File(externalDir, "sunset-drop.json");
        String droppedJson = "{\n"
                + "  \"id\": \"sunset-drop\",\n"
                + "  \"name\": \"Sunset Drop\",\n"
                + "  \"extends\": \"tokyo-night\",\n"
                + "  \"colors\": { \"accent\": \"#FF7A59\", \"ring\": \"#FFD166\" },\n"
                + "  \"backdrop\": { \"style\": \"aurora\", \"showHearts\": true }\n"
                + "}\n";
        try (FileOutputStream fos = new FileOutputStream(dropped)) {
            fos.write(droppedJson.getBytes(StandardCharsets.UTF_8));
        }

        int loaded = registry.reloadFromDisk();
        assertEquals(1, loaded);
        assertEquals(1, reloadEvents.get());
        ThemeTokens sunset = registry.getTheme("sunset-drop");
        assertNotNull(sunset);
        assertEquals("Sunset Drop", sunset.name);
        assertEquals(ThemeTokens.SOURCE_FOLDER, sunset.source);
        assertEquals(0xFFFF7A59, sunset.accent);
        assertEquals(BuiltInThemes.TOKYO_NIGHT.bg, sunset.bg); // inherited!

        // Upsert another custom theme via API extending the first folder theme
        ThemeTokens saved = registry.saveCustomTheme("sunset-neon", new JSONObject()
                .put("name", "Sunset Neon")
                .put("extends", "sunset-drop")
                .put("colors", new JSONObject().put("ring", "#00F5D4")));
        assertEquals("sunset-neon", saved.id);
        assertEquals(0xFFFF7A59, saved.accent);
        assertEquals(0xFF00F5D4, saved.ring);
        assertTrue(new File(externalDir, "sunset-neon.json").exists());

        // Cycle themes includes custom themes
        assertNotNull(registry.nextThemeId("oled"));

        // Catalog JSON exposes active resolved tokens + folders
        JSONObject catalog = registry.toCatalogJson("sunset-neon",
                new JSONObject().put("backdrop", new JSONObject().put("style", "solid")));
        assertEquals("solid", catalog.getJSONObject("resolved").getJSONObject("backdrop").getString("style"));
        assertEquals(10, catalog.getInt("count"));

        // Delete custom theme removes file; deleting built-in throws
        assertTrue(registry.deleteCustomTheme("sunset-neon"));
        assertFalse(new File(externalDir, "sunset-neon.json").exists());
        try {
            registry.deleteCustomTheme("navy");
            fail("Expected built-in theme deletion to fail");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void rejectsInvalidThemeIdsColorsAndBackdropStyles() throws Exception {
        ThemeRegistry registry = new ThemeRegistry(Collections.<File>emptyList());
        assertFalse(ThemeTokens.isValidId("../evil"));
        assertFalse(ThemeTokens.isValidId("UPPER"));
        try {
            ThemeTokens.parseColorHex("not-a-color");
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            BuiltInThemes.NAVY.withOverrides(new JSONObject("{\"backdrop\":{\"style\":\"matrix\"}}"));
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        assertEquals(BuiltInThemes.NAVY.id, registry.resolve("nonexistent", null).id);
    }

    @Test
    public void shippedDocsExampleThemesAllLoadCleanlyWithoutErrors() throws Exception {
        File docsThemes = new File("../docs/themes");
        if (!docsThemes.isDirectory()) {
            docsThemes = new File("docs/themes");
        }
        assertTrue("docs/themes directory should exist", docsThemes.isDirectory());
        File copyDir = tmp.newFolder("docs-themes-copy");
        File[] files = docsThemes.listFiles((d, name) -> name.endsWith(".json"));
        assertNotNull(files);
        for (File f : files) {
            java.nio.file.Files.copy(f.toPath(), new File(copyDir, f.getName()).toPath());
        }
        ThemeRegistry registry = new ThemeRegistry(Collections.singletonList(copyDir));
        assertTrue("Example themes had load errors: " + registry.getLastLoadErrors(),
                registry.getLastLoadErrors().isEmpty());
        assertNotNull(registry.getTheme("sunset-glow"));
        assertNotNull(registry.getTheme("nord-frost"));
        assertNotNull(registry.getTheme("cyber-magenta"));
        assertNotNull(registry.getTheme("dracula-tv"));

        JSONObject schema = registry.toAiThemeSchemaJson("sunset-glow", null);
        assertEquals("sunset-glow", schema.getString("activeTheme"));
        assertTrue(schema.getJSONObject("options").getJSONObject("colors").has("accent"));
        assertTrue(schema.getJSONObject("options").getJSONObject("backdrop").has("style"));
        assertTrue(schema.getJSONObject("options").getJSONObject("branding").has("headerTitle"));
        assertTrue(schema.getJSONObject("options").getJSONObject("splash").has("style"));
        assertTrue(schema.getJSONObject("examples").has("editCurrentLive"));

        // Non-RJ themes must never carry forced RJ branding or heart splash
        for (String id : new String[]{
                "midnight", "aurora", "tokyo-night", "catppuccin", "emerald", "crimson", "oled",
                "sunset-glow", "nord-frost", "cyber-magenta", "dracula-tv"}) {
            ThemeTokens t = registry.getTheme(id);
            assertNotNull(t);
            assertFalse("Theme " + id + " should not show R♥J header", t.headerTitle.contains("R♥J"));
            assertFalse("Theme " + id + " should not show R♥J watermark", t.watermarkText.contains("R♥J"));
            assertFalse("Theme " + id + " should not show R♥J splash", t.splashTitle.contains("R♥J"));
            assertFalse("Theme " + id + " should not force hearts splash",
                    ThemeTokens.SPLASH_HEARTS.equals(t.splashStyle));
        }

        // Branding & splash overrides merge cleanly
        JSONObject merged = ThemeRegistry.mergeOverrides(
                new JSONObject("{\"colors\":{\"accent\":\"#112233\"},\"branding\":{\"headerTitle\":\"Cinema\"}}"),
                new JSONObject("{\"colors\":{\"ring\":\"#445566\"},\"splash\":{\"style\":\"minimal\",\"title\":\"Home TV\"}}"));
        assertEquals("#112233", merged.getJSONObject("colors").getString("accent"));
        assertEquals("#445566", merged.getJSONObject("colors").getString("ring"));
        assertEquals("Cinema", merged.getJSONObject("branding").getString("headerTitle"));
        assertEquals("Home TV", merged.getJSONObject("splash").getString("title"));
    }

    @Test
    public void customMediaAssetsParticlesAndPluginTokensValidateAndRoundTrip() throws Exception {
        File dir = tmp.newFolder("media-themes");
        ThemeRegistry registry = new ThemeRegistry(Collections.singletonList(dir));

        // Path validation guards
        assertTrue(ThemeRegistry.isValidMediaPath("wallpapers/cinema.png"));
        assertTrue(ThemeRegistry.isValidMediaPath("splash/intro.gif"));
        assertTrue(ThemeRegistry.isValidMediaPath("bg.webp"));
        assertFalse(ThemeRegistry.isValidMediaPath("../escape.png"));
        assertFalse(ThemeRegistry.isValidMediaPath("/abs/path.png"));
        assertFalse(ThemeRegistry.isValidMediaPath("plugins/starfield.dex"));
        assertTrue(ThemeRegistry.isValidPluginPath("plugins/starfield.dex"));
        assertTrue(ThemeRegistry.isValidPluginPath("plugins/custom.jar"));
        assertFalse(ThemeRegistry.isValidPluginPath("../evil.dex"));

        byte[] fakePng = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
        byte[] fakeGif = new byte[]{
                'G', 'I', 'F', '8', '9', 'a', 0x01, 0x00, 0x01, 0x00, 0x00, 0x00
        };
        byte[] fakeJpg = new byte[]{
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01
        };
        byte[] fakeWebp = new byte[]{
                'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '
        };

        File savedPng = registry.saveMediaAsset("wallpapers/cinema.png", fakePng);
        assertTrue(savedPng.exists());
        File savedGif = registry.saveMediaAsset("splash/intro.gif", fakeGif);
        assertTrue(savedGif.exists());
        assertTrue(registry.saveMediaAsset("wallpapers/photo.jpg", fakeJpg).exists());
        assertTrue(registry.saveMediaAsset("splash/anim.webp", fakeWebp).exists());

        assertNotNull(registry.resolveAssetFile("wallpapers/cinema.png"));
        assertNotNull(registry.resolveAssetFile("splash/intro.gif"));
        assertEquals(4, registry.listAssetFiles().size());

        // Rejects invalid magic header and rejects .dex upload over media API
        try {
            registry.saveMediaAsset("wallpapers/bad.png", "not-an-image-at-all".getBytes(StandardCharsets.UTF_8));
            fail("Expected magic header rejection");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            registry.saveMediaAsset("plugins/evil.dex", fakePng);
            fail("Expected .dex upload rejection");
        } catch (IllegalArgumentException expected) {
            // ok
        }

        // Local .dex file dropped on disk IS discoverable via resolveAssetFile & listAssetFiles
        File pluginsDir = new File(dir, "plugins");
        assertTrue(pluginsDir.mkdirs());
        File localDex = new File(pluginsDir, "starfield.dex");
        try (FileOutputStream fos = new FileOutputStream(localDex)) {
            fos.write(new byte[]{'d', 'e', 'x', '\n', '0', '3', '5', 0});
        }
        assertEquals(localDex.getAbsolutePath(), registry.resolveAssetFile("plugins/starfield.dex").getAbsolutePath());
        assertTrue(registry.listAssetFiles().contains("plugins/starfield.dex"));

        // Tokens support backdrop.image*, splash.particles, splash.media*, splash.plugin*
        String sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        ThemeTokens mediaTheme = BuiltInThemes.TOKYO_NIGHT.withOverrides(new JSONObject()
                .put("backdrop", new JSONObject()
                        .put("image", "wallpapers/cinema.png")
                        .put("imageOpacity", 0.45)
                        .put("imageScaleType", "fit"))
                .put("splash", new JSONObject()
                        .put("style", "media")
                        .put("media", "splash/intro.gif")
                        .put("mediaScaleType", "crop")
                        .put("pluginDex", "plugins/starfield.dex")
                        .put("pluginClass", "custom.splash.StarfieldSplash")
                        .put("pluginSha256", sha)));
        assertEquals("wallpapers/cinema.png", mediaTheme.backdropImage);
        assertEquals(0.45f, mediaTheme.backdropImageOpacity, 0.01f);
        assertEquals(ThemeTokens.SCALE_FIT, mediaTheme.backdropImageScaleType);
        assertEquals(ThemeTokens.SPLASH_MEDIA, mediaTheme.splashStyle);
        assertEquals("splash/intro.gif", mediaTheme.splashMedia);
        assertEquals(ThemeTokens.SCALE_CROP, mediaTheme.splashMediaScaleType);
        assertEquals("plugins/starfield.dex", mediaTheme.splashPluginDex);
        assertEquals("custom.splash.StarfieldSplash", mediaTheme.splashPluginClass);
        assertEquals(sha, mediaTheme.splashPluginSha256);

        ThemeTokens particlesTheme = BuiltInThemes.OLED.withOverrides(new JSONObject()
                .put("splash", new JSONObject().put("style", "particles")));
        assertEquals(ThemeTokens.SPLASH_PARTICLES, particlesTheme.splashStyle);

        JSONObject serialized = mediaTheme.toJson();
        assertEquals("wallpapers/cinema.png", serialized.getJSONObject("backdrop").getString("image"));
        assertEquals("splash/intro.gif", serialized.getJSONObject("splash").getString("media"));
        assertEquals("plugins/starfield.dex", serialized.getJSONObject("splash").getString("pluginDex"));

        // Schema advertises availableAssets and new splash styles
        JSONObject schema = registry.toAiThemeSchemaJson("tokyo-night", null);
        assertTrue(schema.getJSONArray("availableAssets").length() >= 5);
        assertTrue(schema.getJSONObject("options").getJSONObject("backdrop").has("image"));
        assertTrue(schema.getJSONObject("options").getJSONObject("splash").has("media"));

        // Delete media asset cleanly
        assertTrue(registry.deleteMediaAsset("wallpapers/cinema.png"));
        assertFalse(savedPng.exists());
        assertFalse(registry.deleteMediaAsset("wallpapers/cinema.png"));

        // Full HTTP file manager helpers: folder listing, raw read, JSON & opt-in DEX save/delete
        JSONObject rootListing = registry.listFolderJson("", false);
        assertTrue(rootListing.getBoolean("exists"));
        assertTrue(rootListing.getJSONArray("entries").length() >= 3);

        JSONObject subListing = registry.listFolderJson("splash", false);
        assertEquals("splash", subListing.getString("dir"));
        assertEquals(2, subListing.getInt("count"));
        assertTrue(registry.isExistingDirectory("splash"));

        ThemeRegistry.AssetFile readGif = registry.readThemeFile("splash/intro.gif");
        assertNotNull(readGif);
        assertEquals("image/gif", readGif.contentType);
        assertEquals(fakeGif.length, readGif.bytes.length);

        // .dex upload blocked with SecurityException when opt-in is false, allowed with SHA-256 when true
        byte[] fakeDex = new byte[]{'d', 'e', 'x', '\n', '0', '3', '5', 0, 1, 2, 3, 4};
        try {
            registry.saveThemeFile("plugins/http-starfield.dex", fakeDex, false);
            fail("Expected SecurityException when allowLocalDexPlugins=false");
        } catch (SecurityException expected) {
            // ok
        }
        ThemeRegistry.AssetSaveResult savedDex = registry.saveThemeFile("plugins/http-starfield.dex", fakeDex, true);
        assertEquals(64, savedDex.sha256.length());
        assertEquals("application/octet-stream", savedDex.contentType);
        assertNotNull(registry.readThemeFile("plugins/http-starfield.dex"));

        // Raw .json theme saved via file API automatically hot-reloads into registry
        byte[] jsonThemeBytes = "{\"id\":\"http-dropped\",\"name\":\"HTTP Dropped\",\"extends\":\"navy\"}"
                .getBytes(StandardCharsets.UTF_8);
        registry.saveThemeFile("http-dropped.json", jsonThemeBytes, false);
        assertNotNull(registry.getTheme("http-dropped"));
        assertTrue(registry.deleteThemeFile("http-dropped.json"));
        assertTrue(registry.deleteThemeFile("plugins/http-starfield.dex"));
    }
}
