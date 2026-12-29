package io.finett.droidclaw.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.finett.droidclaw.model.Provider;

/**
 * Tests for the legacy onboarding placeholder repair in {@link SettingsManager}:
 * configs that point at the old "&lt;provider&gt;/default-model" placeholder are
 * repointed at the provider's first real model (and the placeholder is dropped),
 * or cleared when no real model is left. Healthy references are untouched.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SettingsManagerLegacyDefaultModelTest {

    private static final String PREFS_NAME = "legacy_default_model_test";
    private static final String PROVIDER_ID = "pid-1234";

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
    }

    /**
     * Seeds a plain SharedPreferences with {@code json}, injects it into a fresh
     * manager, and runs loadFromJson() against it (same pattern as
     * SettingsManagerTest).
     */
    private SettingsManager loadWithJson(String json) throws Exception {
        SettingsManager manager = new SettingsManager(context);
        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().clear().putString("settings_json", json).apply();
        Field prefsField = SettingsManager.class.getDeclaredField("prefs");
        prefsField.setAccessible(true);
        prefsField.set(manager, prefs);
        Method load = SettingsManager.class.getDeclaredMethod("loadFromJson");
        load.setAccessible(true);
        load.invoke(manager);
        return manager;
    }

    private String readPersisted() {
        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString("settings_json", null);
    }

    private String seedJson(String defaultModelRef, String... modelIds) throws Exception {
        JSONArray models = new JSONArray();
        for (String id : modelIds) {
            models.put(new JSONObject()
                    .put("id", id)
                    .put("name", id)
                    .put("api", "openai-completions")
                    .put("reasoning", false)
                    .put("contextWindow", 4096)
                    .put("maxTokens", 4096)
                    .put("input", new JSONArray().put("text")));
        }
        JSONObject provider = new JSONObject()
                .put("name", "Test Provider")
                .put("baseUrl", "https://api.example.com/v1/chat/completions")
                .put("apiKey", "test-key")
                .put("api", "openai-completions")
                .put("models", models);

        JSONObject root = new JSONObject();
        root.put("providers", new JSONObject().put(PROVIDER_ID, provider));
        root.put("agents", new JSONObject().put("defaults",
                new JSONObject().put("model", defaultModelRef)));
        return root.toString();
    }

    @Test
    public void placeholderReference_repointsToFirstRealModel() throws Exception {
        SettingsManager manager = loadWithJson(
                seedJson(PROVIDER_ID + "/default-model", "default-model", "gpt-4o", "gpt-4o-mini"));

        assertEquals(PROVIDER_ID + "/gpt-4o", manager.getDefaultModel());

        Provider provider = manager.getProvider(PROVIDER_ID);
        assertNotNull(provider);
        assertNull(provider.getModelById("default-model"));
        assertEquals(2, provider.getModelCount());
    }

    @Test
    public void placeholderOnly_clearsDefaultModel() throws Exception {
        SettingsManager manager = loadWithJson(
                seedJson(PROVIDER_ID + "/default-model", "default-model"));

        assertEquals("", manager.getDefaultModel());

        Provider provider = manager.getProvider(PROVIDER_ID);
        assertNotNull(provider);
        assertEquals(0, provider.getModelCount());
    }

    @Test
    public void healthyReference_isUntouched() throws Exception {
        SettingsManager manager = loadWithJson(
                seedJson(PROVIDER_ID + "/gpt-4o", "gpt-4o", "gpt-4o-mini"));

        assertEquals(PROVIDER_ID + "/gpt-4o", manager.getDefaultModel());

        Provider provider = manager.getProvider(PROVIDER_ID);
        assertNotNull(provider);
        assertEquals(2, provider.getModelCount());
    }

    @Test
    public void missingProviderReference_isUntouched() throws Exception {
        SettingsManager manager = loadWithJson(
                seedJson("missing-provider/default-model"));

        assertEquals("missing-provider/default-model", manager.getDefaultModel());
    }

    @Test
    public void repair_isPersisted() throws Exception {
        loadWithJson(seedJson(PROVIDER_ID + "/default-model", "default-model", "gpt-4o"));

        String persisted = readPersisted();
        assertNotNull(persisted);
        // Parse instead of substring-matching: org.json escapes "/" as "\/".
        JSONObject persistedJson = new JSONObject(persisted);
        assertEquals(PROVIDER_ID + "/gpt-4o", persistedJson
                .getJSONObject("agents").getJSONObject("defaults").optString("model"));
        assertFalse(persisted.contains("default-model"));
    }
}
