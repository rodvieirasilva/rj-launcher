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
        assertTrue(schema.getJSONObject("examples").has("editCurrentLive"));

        JSONObject merged = ThemeRegistry.mergeOverrides(
                new JSONObject("{\"colors\":{\"accent\":\"#112233\"},\"layout\":{\"cardRadiusDp\":16}}"),
                new JSONObject("{\"colors\":{\"ring\":\"#445566\"}}"));
        assertEquals("#112233", merged.getJSONObject("colors").getString("accent"));
        assertEquals("#445566", merged.getJSONObject("colors").getString("ring"));
        assertEquals(16, merged.getJSONObject("layout").getInt("cardRadiusDp"));
    }
}
