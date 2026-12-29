package io.finett.droidclaw.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import io.finett.droidclaw.model.AgentConfig;
import io.finett.droidclaw.model.Effort;
import io.finett.droidclaw.model.Model;
import io.finett.droidclaw.model.Provider;

public class SettingsManager {
    private static final String TAG = "SettingsManager";
    /** Legacy plaintext prefs name – kept for migration only. */
    private static final String LEGACY_PREFS_NAME = "droidclaw_settings";
    /** Encrypted prefs file name. */
    private static final String ENCRYPTED_PREFS_NAME = "droidclaw_settings_secure";
    private static final String KEY_SETTINGS_JSON = "settings_json";

    private final SharedPreferences prefs;
    private final Context context;

    // Cached data
    private Map<String, Provider> providers;
    private AgentConfig agentConfig;
    private boolean onboardingCompleted;
    private long lessonConsolidationLastRunMillis;
    private String userName;
    private Map<String, String> envVars;

    /**
     * Set when a state change happens during load (currently only the legacy
     * maxIterations→effort migration). The single deferred save is emitted once
     * {@link #loadFromJson} has fully populated the in-memory state, never
     * mid-load, so a migration never persists a half-loaded file.
     */
    private boolean needsPersist;

    public SettingsManager(Context context) {
        this.context = context;
        this.prefs = getOrCreateEncryptedPrefs(context);
        loadFromJson();
    }

    /**
     * Returns an EncryptedSharedPreferences instance backed by the Android Keystore.
     * On first run after the migration, existing plaintext data is copied over and the
     * legacy file is deleted.
     */
    private SharedPreferences getOrCreateEncryptedPrefs(Context ctx) {
        try {
            MasterKey masterKey = new MasterKey.Builder(ctx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            SharedPreferences encryptedPrefs = EncryptedSharedPreferences.create(
                    ctx,
                    ENCRYPTED_PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );

            // Migrate from legacy plaintext prefs if they still exist
            migrateLegacyPrefsIfNeeded(ctx, encryptedPrefs);

            return encryptedPrefs;
        } catch (GeneralSecurityException | IOException e) {
            // Fallback to plaintext prefs if encryption fails (should not happen on API 23+)
            Log.e(TAG, "Failed to create EncryptedSharedPreferences, falling back to plaintext", e);
            return ctx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE);
        }
    }

    /**
     * One-time migration: copy data from the old plaintext SharedPreferences to the new
     * encrypted store and then delete the legacy file.
     */
    private void migrateLegacyPrefsIfNeeded(Context ctx, SharedPreferences encryptedPrefs) {
        SharedPreferences legacyPrefs = ctx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE);
        String legacyJson = legacyPrefs.getString(KEY_SETTINGS_JSON, null);

        if (legacyJson != null) {
            // Only migrate if encrypted store is empty (first run after upgrade)
            if (!encryptedPrefs.contains(KEY_SETTINGS_JSON)) {
                encryptedPrefs.edit().putString(KEY_SETTINGS_JSON, legacyJson).apply();
                Log.i(TAG, "Migrated settings from plaintext to encrypted storage");
            }
            // Clear legacy prefs so migration doesn't repeat
            legacyPrefs.edit().clear().apply();

            // Attempt to delete the legacy file from disk
            try {
                java.io.File legacyFile = new java.io.File(
                        ctx.getApplicationInfo().dataDir + "/shared_prefs/" + LEGACY_PREFS_NAME + ".xml");
                if (legacyFile.exists() && legacyFile.delete()) {
                    Log.i(TAG, "Deleted legacy plaintext prefs file");
                }
            } catch (SecurityException se) {
                Log.w(TAG, "Could not delete legacy prefs file", se);
            }
        }
    }

    // ==================== JSON Serialization ====================

    private void loadFromJson() {
        // Initialize every collection up front so that any branch below — the
        // deferred migration save, the JSON-parse catch, and the empty/partial
        // inputs — always observes non-null state. This is what makes the
        // migration save below safe: envVars (and the other collections) can
        // never be null when saveToJson() runs.
        needsPersist = false;
        initializeDefaults();

        String json = prefs.getString(KEY_SETTINGS_JSON, null);
        if (json == null) {
            return;
        }

        try {
            JSONObject root = new JSONObject(json);

            // Load providers
            providers = new HashMap<>();
            if (root.has("providers")) {
                JSONObject providersObj = root.getJSONObject("providers");
                Iterator<String> keys = providersObj.keys();
                while (keys.hasNext()) {
                    String providerId = keys.next();
                    JSONObject providerJson = providersObj.getJSONObject(providerId);
                    Provider provider = parseProvider(providerId, providerJson);
                    providers.put(providerId, provider);
                }
            }

            // Load agent config
            if (root.has("agents") && root.getJSONObject("agents").has("defaults")) {
                JSONObject agentJson = root.getJSONObject("agents").getJSONObject("defaults");
                // Existing installs may still carry the legacy maxIterations key.
                // Derive the effort level from it once, then persist the new format.
                boolean effortAbsent = !agentJson.has("effort")
                        || agentJson.optString("effort", "").isEmpty();
                boolean legacyMaxPresent = agentJson.has("maxIterations");
                agentConfig = parseAgentConfig(agentJson);
                if (effortAbsent && legacyMaxPresent) {
                    Log.d(TAG, "Migrated legacy maxIterations to effort level "
                            + agentConfig.getEffort());
                    // Defer persistence until loadFromJson() has fully populated
                    // the in-memory state, so the migration is written out once,
                    // in the new format, with the rest of the state intact.
                    needsPersist = true;
                }
            } else {
                agentConfig = AgentConfig.getDefaults();
            }

            // Load onboarding state
            if (root.has("onboarding")) {
                JSONObject onboardingJson = root.getJSONObject("onboarding");
                onboardingCompleted = onboardingJson.optBoolean("completed", false);
                userName = onboardingJson.optString("userName", "");
            } else {
                onboardingCompleted = false;
                userName = "";
            }

            if (root.has("lessonConsolidation")) {
                lessonConsolidationLastRunMillis = root.getJSONObject("lessonConsolidation")
                        .optLong("lastRunMillis", 0L);
            } else {
                lessonConsolidationLastRunMillis = 0L;
            }

            // Load env vars
            envVars = new HashMap<>();
            if (root.has("envVars")) {
                JSONObject envVarsObj = root.getJSONObject("envVars");
                Iterator<String> envKeys = envVarsObj.keys();
                while (envKeys.hasNext()) {
                    String key = envKeys.next();
                    envVars.put(key, envVarsObj.getString(key));
                }
            }

        } catch (JSONException e) {
            Log.e(TAG, "Failed to parse settings JSON", e);
            initializeDefaults();
        }

        repairLegacyOnboardingDefaultModel();

        // Persist once, after load is complete. The flag is cleared before the
        // save so a re-entrant load can never re-trigger it.
        if (needsPersist) {
            needsPersist = false;
            saveToJson();
        }
    }

    private void initializeDefaults() {
        providers = new HashMap<>();
        agentConfig = AgentConfig.getDefaults();
        onboardingCompleted = false;
        userName = "";
        envVars = new HashMap<>();
    }

    private Provider parseProvider(String id, JSONObject json) throws JSONException {
        Provider provider = new Provider();
        provider.setId(id);
        provider.setName(json.optString("name", ""));
        provider.setBaseUrl(json.optString("baseUrl", ""));
        provider.setApiKey(json.optString("apiKey", ""));
        provider.setApi(json.optString("api", "openai-completions"));

        if (json.has("models")) {
            JSONArray modelsArray = json.getJSONArray("models");
            for (int i = 0; i < modelsArray.length(); i++) {
                JSONObject modelJson = modelsArray.getJSONObject(i);
                Model model = parseModel(modelJson);
                provider.addModel(model);
            }
        }

        return provider;
    }

    private Model parseModel(JSONObject json) throws JSONException {
        Model model = new Model();
        model.setId(json.optString("id", ""));
        model.setName(json.optString("name", ""));
        model.setApi(json.optString("api", "openai-completions"));
        model.setReasoning(json.optBoolean("reasoning", false));
        model.setContextWindow(json.optInt("contextWindow", 4096));
        model.setMaxTokens(json.optInt("maxTokens", 4096));

        List<String> inputTypes = new ArrayList<>();
        if (json.has("input")) {
            JSONArray inputArray = json.getJSONArray("input");
            for (int i = 0; i < inputArray.length(); i++) {
                inputTypes.add(inputArray.getString(i));
            }
        } else {
            inputTypes.add("text");
        }
        model.setInput(inputTypes);

        return model;
    }

    /**
     * Resolve the persisted effort string, migrating from a legacy
     * {@code maxIterations} value when {@code effort} is absent. Falls back to the
     * default level for a missing or blank value.
     */
    private String resolveEffort(JSONObject json) throws JSONException {
        String effort = json.optString("effort", "");
        if (effort == null || effort.isEmpty()) {
            int legacyMax = json.optInt("maxIterations", -1);
            effort = legacyMax >= 0 ? Effort.fromMaxIterations(legacyMax).persistedName()
                    : Effort.getDefault().persistedName();
        }
        return effort;
    }

    /**
     * Resolve the shell-approval mode for a stored agent-config JSON object.
     *
     * <p>An explicit value always wins and is normalised; unknown values fall back to
     * {@code auto}. When the key is absent (an upgrade from before this setting existed),
     * migrate from the legacy sandbox mode: old {@code relaxed}/{@code full} users move to
     * {@code ask_all} (a safer direction — they may see prompts they did not before),
     * while {@code strict} and fresh installs default to {@code auto}.
     */
    private String resolveShellApprovalMode(JSONObject agentJson) {
        if (agentJson.has("shellApprovalMode")) {
            String v = agentJson.optString("shellApprovalMode", "").trim().toLowerCase(java.util.Locale.ROOT);
            if ("ask_all".equals(v) || "auto".equals(v) || "full_access".equals(v)) {
                return v;
            }
            Log.w(TAG, "Invalid shellApprovalMode '" + v + "', defaulting to auto");
            return "auto";
        }
        String sandbox = agentJson.optString("sandboxMode", "strict").trim().toLowerCase(java.util.Locale.ROOT);
        if ("relaxed".equals(sandbox) || "full".equals(sandbox)) {
            return "ask_all";
        }
        return "auto";
    }

    private AgentConfig parseAgentConfig(JSONObject json) throws JSONException {
        AgentConfig config = new AgentConfig();
        config.setDefaultModel(json.optString("model", ""));
        config.setShellAccess(json.optBoolean("shellAccess", false));
        config.setSandboxMode(json.optString("sandboxMode", "strict"));
        config.setShellApprovalMode(resolveShellApprovalMode(json));
        config.setEffort(resolveEffort(json));
        config.setRequireApproval(json.optBoolean("requireApproval", true));
        config.setShellTimeout(json.optInt("shellTimeout", 30));
        config.setBackgroundShellEnabled(json.optBoolean("backgroundShellEnabled", false));
        config.setBackgroundExecEnabled(json.optBoolean("backgroundExecEnabled", false));
        config.setScreenControlEnabled(json.optBoolean("screenControlEnabled", false));
        config.setScreenControlTrustMode(json.optBoolean("screenControlTrustMode", false));
        config.setStreamResponses(json.optBoolean("streamResponses", true));
        config.setCalendarEnabled(json.optBoolean("calendarEnabled", false));
        config.setWebToolsEnabled(json.optBoolean("webToolsEnabled", true));
        config.setSearxngUrl(json.optString("searxngUrl", ""));
        config.setGuidelinesLearningEnabled(json.optBoolean("guidelinesLearningEnabled", true));
        // Migrate a stored "local" value to the distro backend (the new default, null).
        String storedBackend = json.optString("shellBackend", null);
        if ("local".equals(storedBackend)) {
            storedBackend = null;
        }
        config.setShellBackend(storedBackend);
        config.setDistroNoSeccomp(json.optBoolean("distroNoSeccomp", true));
        config.setSshHost(json.optString("sshHost", ""));
        config.setSshPort(json.optInt("sshPort", 22));
        config.setSshUser(json.optString("sshUser", ""));
        config.setSshAuthType(json.optString("sshAuthType", "password"));
        config.setSshPassword(json.optString("sshPassword", ""));
        config.setSshPrivateKeyPath(json.optString("sshPrivateKeyPath", ""));
        config.setSshVerifyHostKey(json.optBoolean("sshVerifyHostKey", true));
        config.setDistroDiskLimitMb(json.optInt("distroDiskLimitMb", 2048));

        Map<String, String> toolApprovalOverrides = new HashMap<>();
        if (json.has("toolApprovalOverrides")) {
            JSONObject obj = json.getJSONObject("toolApprovalOverrides");
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                toolApprovalOverrides.put(key, obj.getString(key));
            }
        }
        config.setToolApprovalOverrides(toolApprovalOverrides);

        return config;
    }

    /**
     * Onboarding used to create a placeholder "default-model" entry and point
     * the agent config at it. That placeholder never existed at the provider,
     * so the first chat message failed. Repair legacy configs: drop the
     * placeholder model and repoint the default at the provider's first
     * remaining model, or clear it when none is left.
     */
    private void repairLegacyOnboardingDefaultModel() {
        String ref = agentConfig.getDefaultModel();
        if (ref == null || !ref.contains("/")) {
            return;
        }
        String[] parts = ref.split("/", 2);
        if (!"default-model".equals(parts[1])) {
            return;
        }
        Provider provider = providers.get(parts[0]);
        if (provider == null) {
            return;
        }
        Model placeholder = provider.getModelById("default-model");
        if (placeholder != null) {
            provider.removeModel(placeholder);
        }
        String repaired = "";
        for (Model model : provider.getModels()) {
            repaired = parts[0] + "/" + model.getId();
            break;
        }
        agentConfig.setDefaultModel(repaired);
        needsPersist = true;
    }

    public void saveToJson() {
        try {
            JSONObject root = new JSONObject();

            JSONObject providersObj = new JSONObject();
            for (Map.Entry<String, Provider> entry : providers.entrySet()) {
                providersObj.put(entry.getKey(), serializeProvider(entry.getValue()));
            }
            root.put("providers", providersObj);

            JSONObject agentsObj = new JSONObject();
            agentsObj.put("defaults", serializeAgentConfig(agentConfig));
            root.put("agents", agentsObj);

            JSONObject onboardingObj = new JSONObject();
            onboardingObj.put("completed", onboardingCompleted);
            onboardingObj.put("userName", userName);
            root.put("onboarding", onboardingObj);

            JSONObject lessonConsolidationObj = new JSONObject();
            lessonConsolidationObj.put("lastRunMillis", lessonConsolidationLastRunMillis);
            root.put("lessonConsolidation", lessonConsolidationObj);

            JSONObject envVarsObj = new JSONObject();
            for (Map.Entry<String, String> entry : envVars.entrySet()) {
                envVarsObj.put(entry.getKey(), entry.getValue());
            }
            root.put("envVars", envVarsObj);

            prefs.edit().putString(KEY_SETTINGS_JSON, root.toString()).apply();
            Log.d(TAG, "Settings saved to JSON");

        } catch (JSONException e) {
            Log.e(TAG, "Failed to save settings JSON", e);
        }
    }

    private JSONObject serializeProvider(Provider provider) throws JSONException {
        JSONObject json = new JSONObject();
        json.put("name", provider.getName());
        json.put("baseUrl", provider.getBaseUrl());
        json.put("apiKey", provider.getApiKey());
        json.put("api", provider.getApi());

        JSONArray modelsArray = new JSONArray();
        for (Model model : provider.getModels()) {
            modelsArray.put(serializeModel(model));
        }
        json.put("models", modelsArray);

        return json;
    }

    private JSONObject serializeModel(Model model) throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", model.getId());
        json.put("name", model.getName());
        json.put("api", model.getApi());
        json.put("reasoning", model.isReasoning());
        json.put("contextWindow", model.getContextWindow());
        json.put("maxTokens", model.getMaxTokens());

        JSONArray inputArray = new JSONArray();
        for (String input : model.getInput()) {
            inputArray.put(input);
        }
        json.put("input", inputArray);

        return json;
    }

    private JSONObject serializeAgentConfig(AgentConfig config) throws JSONException {
        JSONObject json = new JSONObject();
        json.put("model", config.getDefaultModel());
        json.put("shellAccess", config.isShellAccess());
        json.put("sandboxMode", config.getSandboxMode());
        json.put("shellApprovalMode", config.getShellApprovalMode());
        json.put("effort", config.getEffort());
        json.put("requireApproval", config.isRequireApproval());
        json.put("shellTimeout", config.getShellTimeout());
        json.put("backgroundShellEnabled", config.isBackgroundShellEnabled());
        json.put("backgroundExecEnabled", config.isBackgroundExecEnabled());
        json.put("screenControlEnabled", config.isScreenControlEnabled());
        json.put("screenControlTrustMode", config.isScreenControlTrustMode());
        json.put("streamResponses", config.isStreamResponses());
        json.put("calendarEnabled", config.isCalendarEnabled());
        json.put("webToolsEnabled", config.isWebToolsEnabled());
        json.put("searxngUrl", config.getSearxngUrl());
        json.put("guidelinesLearningEnabled", config.isGuidelinesLearningEnabled());
        json.put("shellBackend", config.getShellBackend());
        json.put("distroNoSeccomp", config.isDistroNoSeccomp());
        json.put("sshHost", config.getSshHost());
        json.put("sshPort", config.getSshPort());
        json.put("sshUser", config.getSshUser());
        json.put("sshAuthType", config.getSshAuthType());
        json.put("sshPassword", config.getSshPassword());
        json.put("sshPrivateKeyPath", config.getSshPrivateKeyPath());
        json.put("sshVerifyHostKey", config.isSshVerifyHostKey());
        json.put("distroDiskLimitMb", config.getDistroDiskLimitMb());

        JSONObject overridesJson = new JSONObject();
        for (Map.Entry<String, String> entry : config.getToolApprovalOverrides().entrySet()) {
            overridesJson.put(entry.getKey(), entry.getValue());
        }
        json.put("toolApprovalOverrides", overridesJson);

        return json;
    }

    // ==================== Provider Management ====================

    public List<Provider> getProviders() {
        return new ArrayList<>(providers.values());
    }

    public Provider getProvider(String id) {
        return providers.get(id);
    }

    public void addProvider(Provider provider) {
        if (provider != null && provider.getId() != null) {
            providers.put(provider.getId(), provider);
            saveToJson();
        }
    }

    public void updateProvider(Provider provider) {
        if (provider != null && provider.getId() != null) {
            providers.put(provider.getId(), provider);
            saveToJson();
        }
    }

    public void deleteProvider(String id) {
        if (id != null && providers.containsKey(id)) {
            providers.remove(id);
            saveToJson();
        }
    }

    public int getProviderCount() {
        return providers.size();
    }

    // ==================== Model Management ====================

    public Model getModel(String providerId, String modelId) {
        Provider provider = providers.get(providerId);
        if (provider != null) {
            return provider.getModelById(modelId);
        }
        return null;
    }

    public void addModel(String providerId, Model model) {
        Provider provider = providers.get(providerId);
        if (provider != null && model != null) {
            provider.addModel(model);
            saveToJson();
        }
    }

    public void updateModel(String providerId, Model model) {
        Provider provider = providers.get(providerId);
        if (provider != null && model != null) {
            // Remove old model and add updated one
            Model existing = provider.getModelById(model.getId());
            if (existing != null) {
                provider.removeModel(existing);
            }
            provider.addModel(model);
            saveToJson();
        }
    }

    public void deleteModel(String providerId, String modelId) {
        Provider provider = providers.get(providerId);
        if (provider != null) {
            Model model = provider.getModelById(modelId);
            if (model != null) {
                provider.removeModel(model);
                saveToJson();
            }
        }
    }

    // ==================== Agent Configuration ====================

    public AgentConfig getAgentConfig() {
        return agentConfig;
    }

    public void setAgentConfig(AgentConfig config) {
        this.agentConfig = config;
        saveToJson();
    }

    // Convenience methods for agent settings
    public String getDefaultModel() {
        return agentConfig.getDefaultModel();
    }

    public void setDefaultModel(String model) {
        agentConfig.setDefaultModel(model);
        saveToJson();
    }

    public boolean isShellAccessEnabled() {
        return agentConfig.isShellAccess();
    }

    public void setShellAccessEnabled(boolean enabled) {
        agentConfig.setShellAccess(enabled);
        saveToJson();
    }

    public String getSandboxMode() {
        return agentConfig.getSandboxMode();
    }

    public void setSandboxMode(String mode) {
        agentConfig.setSandboxMode(mode);
        saveToJson();
    }

    /**
     * The global turn budget in effect, derived from the current effort level.
     * This caps a node run when the node sets neither an effort override nor a
     * {@code max_turns}; a node's own {@code max_turns} can only tighten that cap,
     * never raise it above the effort budget, and a node can exceed the global only
     * by setting a higher effort. Effort Max is unbounded here.
     */
    public int getMaxAgentIterations() {
        return currentEffortBudget();
    }

    private int currentEffortBudget() {
        try {
            return Effort.fromString(agentConfig.getEffort()).turnBudget();
        } catch (IllegalArgumentException e) {
            return Effort.getDefault().turnBudget();
        }
    }

    public String getEffort() {
        return agentConfig.getEffort();
    }

    public void setEffort(String effort) {
        agentConfig.setEffort(effort);
        saveToJson();
    }

    public boolean isRequireApproval() {
        return agentConfig.isRequireApproval();
    }

    public void setRequireApproval(boolean require) {
        agentConfig.setRequireApproval(require);
        saveToJson();
    }

    public int getShellTimeoutSeconds() {
        return agentConfig.getShellTimeout();
    }

    // ==================== Onboarding ====================

    public boolean isOnboardingCompleted() {
        return onboardingCompleted;
    }

    public void setOnboardingCompleted(boolean completed) {
        this.onboardingCompleted = completed;
        saveToJson();
    }

    // ==================== Lesson consolidation ====================

    /** Epoch millis of the last successful lesson consolidation run; 0 = never ran. */
    public long getLessonConsolidationLastRunMillis() {
        return lessonConsolidationLastRunMillis;
    }

    public void setLessonConsolidationLastRunMillis(long millis) {
        this.lessonConsolidationLastRunMillis = millis;
        saveToJson();
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String name) {
        this.userName = name;
        saveToJson();
    }

    public void resetOnboarding() {
        onboardingCompleted = false;
        userName = "";
        saveToJson();
    }

    // ==================== Helper Methods ====================

    public boolean isConfigured() {
        // Check if at least one provider with API key exists
        for (Provider provider : providers.values()) {
            if (provider.getApiKey() != null && !provider.getApiKey().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Get the currently selected provider and model based on agent config.
     * @return Array of [Provider, Model] or null if not configured
     */
    public Object[] getSelectedProviderAndModel() {
        String defaultModel = agentConfig.getDefaultModel();
        if (defaultModel == null || !defaultModel.contains("/")) {
            return null;
        }

        String providerId = agentConfig.getDefaultProviderId();
        String modelId = agentConfig.getDefaultModelId();

        Provider provider = providers.get(providerId);
        if (provider == null) {
            return null;
        }

        Model model = provider.getModelById(modelId);
        if (model == null) {
            return null;
        }

        return new Object[]{provider, model};
    }

    /**
     * Get API URL for current default model.
     */
    public String getApiUrl() {
        Object[] selected = getSelectedProviderAndModel();
        if (selected != null) {
            return ((Provider) selected[0]).getBaseUrl();
        }
        return "";
    }

    /**
     * Get API key for current default model.
     */
    public String getApiKey() {
        Object[] selected = getSelectedProviderAndModel();
        if (selected != null) {
            return ((Provider) selected[0]).getApiKey();
        }
        return "";
    }

    /**
     * Get the API type string for the currently selected provider.
     * Returns {@code "anthropic-messages"} for Anthropic providers,
     * or {@code "openai-completions"} for OpenAI-compatible providers.
     */
    public String getApiType() {
        Object[] selected = getSelectedProviderAndModel();
        if (selected != null) {
            String api = ((Provider) selected[0]).getApi();
            if (api != null && !api.isEmpty()) {
                return api;
            }
        }
        return "openai-completions";
    }

    /**
     * Get model name for current default model.
     */
    public String getModelName() {
        Object[] selected = getSelectedProviderAndModel();
        if (selected != null) {
            return ((Model) selected[1]).getId();
        }
        return "";
    }

    /**
     * Get max tokens for current default model.
     */
    public int getMaxTokens() {
        Object[] selected = getSelectedProviderAndModel();
        if (selected != null) {
            return ((Model) selected[1]).getMaxTokens();
        }
        return 4096;
    }

    /**
     * Get all models across all providers as a flat list.
     * Each entry is formatted as "providerId/modelId"
     */
    public List<String> getAllModelReferences() {
        List<String> refs = new ArrayList<>();
        for (Map.Entry<String, Provider> entry : providers.entrySet()) {
            String providerId = entry.getKey();
            for (Model model : entry.getValue().getModels()) {
                refs.add(providerId + "/" + model.getId());
            }
        }
        return refs;
    }

    /**
     * Get display name for a model reference (providerId/modelId)
     */
    public String getModelDisplayName(String modelRef) {
        if (modelRef == null || !modelRef.contains("/")) {
            return modelRef;
        }
        String[] parts = modelRef.split("/", 2);
        Provider provider = providers.get(parts[0]);
        if (provider == null) {
            return modelRef;
        }
        Model model = provider.getModelById(parts[1]);
        if (model == null) {
            return modelRef;
        }
        return provider.getName() + " / " + model.getName();
    }

    // ==================== Environment Variables ====================

    /**
     * Get all environment variables as an unmodifiable copy.
     */
    public Map<String, String> getAllEnvVars() {
        return new HashMap<>(envVars);
    }

    /**
     * Get a specific environment variable value, or null if not set.
     */
    public String getEnvVar(String key) {
        if (key == null) return null;
        return envVars.get(key);
    }

    /**
     * Set (add or update) an environment variable.
     */
    public void setEnvVar(String key, String value) {
        if (key != null && !key.isEmpty()) {
            envVars.put(key, value != null ? value : "");
            saveToJson();
        }
    }

    /**
     * Remove an environment variable.
     */
    public void removeEnvVar(String key) {
        if (key != null && envVars.containsKey(key)) {
            envVars.remove(key);
            saveToJson();
        }
    }

    // ==================== Test / Reset Helpers ====================

    /**
     * Clears all settings from the encrypted storage and resets in-memory state.
     * Use this in tests or for a factory reset, rather than reaching for the
     * underlying SharedPreferences file directly.
     */
    public void clear() {
        prefs.edit().clear().apply();
        initializeDefaults();
    }
}
