package io.finett.droidclaw.api;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import io.finett.droidclaw.model.ChatMessage;
import io.finett.droidclaw.model.Model;
import io.finett.droidclaw.model.Effort;
import io.finett.droidclaw.model.Provider;
import io.finett.droidclaw.util.SettingsManager;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSource;

/**
 * Unified LLM API service supporting both OpenAI Chat Completions and Anthropic Messages APIs.
 *
 * <p>The API type is determined at runtime from {@link SettingsManager#getApiType()}.
 * Use {@link #API_OPENAI} for OpenAI-compatible endpoints and {@link #API_ANTHROPIC}
 * for Anthropic's Messages API.</p>
 */
public class LlmApiService {
    private static final String TAG = "LlmApiService";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    /** Anthropic-version header value required by the Anthropic Messages API. */
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    /** API type constant for OpenAI Chat Completions (and compatible) endpoints. */
    public static final String API_OPENAI = "openai-completions";

    /** API type constant for Anthropic Messages API. Matches the value stored by ProviderDetailFragment. */
    public static final String API_ANTHROPIC = "anthropic";

    /**
     * API type constant for the OpenAI Responses API. The Base URL must be the full
     * Responses endpoint (e.g. {@code https://api.openai.com/v1/responses}); nothing
     * is appended to it.
     */
    public static final String API_OPENAI_RESPONSES = "openai-responses";

    private final OkHttpClient client;
    private final Gson gson;
    private final SettingsManager settingsManager;
    private final Handler mainHandler;

    public static class ToolCall {
        private final String id;
        private final String name;
        private final JsonObject arguments;

        public ToolCall(String id, String name, JsonObject arguments) {
            this.id = id;
            this.name = name;
            this.arguments = arguments;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public JsonObject getArguments() {
            return arguments;
        }
    }

    /**
     * Represents the parsed response from the LLM, containing either text content
     * or tool calls (or both for some providers).
     */
    public static class LlmResponse {
        private final String content;
        private final List<ToolCall> toolCalls;
        private final boolean hasToolCalls;
        private final TokenUsage usage;

        public LlmResponse(String content, List<ToolCall> toolCalls) {
            this(content, toolCalls, null);
        }

        public LlmResponse(String content, List<ToolCall> toolCalls, TokenUsage usage) {
            this.content = content;
            this.toolCalls = toolCalls != null ? toolCalls : new ArrayList<>();
            this.hasToolCalls = !this.toolCalls.isEmpty();
            this.usage = usage;
        }

        public String getContent() {
            return content;
        }

        public List<ToolCall> getToolCalls() {
            return toolCalls;
        }

        public boolean hasToolCalls() {
            return hasToolCalls;
        }

        public TokenUsage getUsage() {
            return usage;
        }
    }

    /**
     * Represents a response that may contain a refusal (OpenAI Structured Outputs).
     * Anthropic does not have explicit refusals; that field will always be null.
     */
    public static class StructuredResponse {
        private final String content;
        private final String refusal;
        private final List<ToolCall> toolCalls;
        private final boolean hasToolCalls;
        private final TokenUsage usage;

        public StructuredResponse(String content, String refusal, List<ToolCall> toolCalls, TokenUsage usage) {
            this.content = content;
            this.refusal = refusal;
            this.toolCalls = toolCalls != null ? toolCalls : new ArrayList<>();
            this.hasToolCalls = !this.toolCalls.isEmpty();
            this.usage = usage;
        }

        public String getContent() {
            return content;
        }

        public String getRefusal() {
            return refusal;
        }

        public boolean isRefusal() {
            return refusal != null && !refusal.isEmpty();
        }

        public List<ToolCall> getToolCalls() {
            return toolCalls;
        }

        public boolean hasToolCalls() {
            return hasToolCalls;
        }

        public TokenUsage getUsage() {
            return usage;
        }
    }

    public interface ChatCallback {
        void onSuccess(String response);
        void onError(String error);
    }

    public interface ChatCallbackWithTools {
        void onSuccess(LlmResponse response);
        void onError(String error);
    }

    public interface StructuredResponseCallback {
        void onSuccess(StructuredResponse response);
        void onError(String error);
    }

    /**
     * Callback for streaming (SSE) responses: incremental text deltas for live
     * rendering, plus the final assembled response with tool calls and usage.
     */
    public interface StreamingChatCallback {
        /** Incremental text delta (called on the main thread). */
        void onDelta(String textChunk);

        /** Final assembled response, same shape as the non-streaming path. */
        void onSuccess(LlmResponse response);

        void onError(String error);
    }

    /**
     * Callback for {@link #fetchModels}: the models reported by the provider's
     * models endpoint, or an error message. Delivered on the main thread.
     */
    public interface ModelsCallback {
        void onSuccess(List<Model> models);

        void onError(String error);
    }

    public LlmApiService(SettingsManager settingsManager) {
        this.settingsManager = settingsManager;
        this.gson = new Gson();
        this.mainHandler = new Handler(Looper.getMainLooper());

        io.finett.droidclaw.model.AgentConfig config = settingsManager.getAgentConfig();
        long connectTimeout = config != null ? config.getLlmConnectTimeout() : 30;
        long readTimeout = config != null ? config.getLlmReadTimeout() : 120;
        long writeTimeout = config != null ? config.getLlmWriteTimeout() : 30;

        this.client = new OkHttpClient.Builder()
                .connectTimeout(connectTimeout, TimeUnit.SECONDS)
                .readTimeout(readTimeout, TimeUnit.SECONDS)
                .writeTimeout(writeTimeout, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    public void sendMessage(List<ChatMessage> conversationHistory, ChatCallback callback) {
        sendMessage(conversationHistory, null, null, callback);
    }

    public void sendMessage(List<ChatMessage> conversationHistory, JsonArray tools, ChatCallback callback) {
        sendMessage(conversationHistory, tools, null, callback);
    }

    public void sendMessage(List<ChatMessage> conversationHistory, JsonArray tools,
                            List<ChatMessage> identityMessages, ChatCallback callback) {
        sendMessage(conversationHistory, tools, identityMessages, null, callback);
    }

    public void sendMessage(List<ChatMessage> conversationHistory, JsonArray tools,
                            List<ChatMessage> identityMessages, RequestScope scope,
                            ChatCallback callback) {
        if (!settingsManager.isConfigured()) {
            Log.w(TAG, "sendMessage: isConfigured() returned false");
            mainHandler.post(() -> callback.onError("API key not configured. Please set it in Settings."));
            return;
        }

        String apiType = settingsManager.getApiType();
        String apiUrl = settingsManager.getApiUrl();
        String apiKey = settingsManager.getApiKey();
        Log.d(TAG, "sendMessage: apiType=" + apiType + ", apiUrl=" + apiUrl
                + ", apiKey=" + (apiKey != null && !apiKey.isEmpty() ? "(set)" : "(empty)")
                + ", model=" + settingsManager.getModelName());

        if (apiUrl == null || apiUrl.isEmpty()) {
            mainHandler.post(() -> callback.onError("No API URL configured for selected model. Please check Settings."));
            return;
        }
        String jsonBody;
        Request.Builder requestBuilder;

        if (API_ANTHROPIC.equals(apiType)) {
            jsonBody = gson.toJson(buildAnthropicRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildAnthropicRequestBuilder(jsonBody);
        } else if (API_OPENAI_RESPONSES.equals(apiType)) {
            jsonBody = gson.toJson(buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        } else {
            jsonBody = gson.toJson(buildOpenAiRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        }

        Request request = requestBuilder.build();
        Log.d(TAG, "sendMessage: HTTP " + request.method() + " " + request.url());

        enqueueScoped(request, scope, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "Network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try {
                    String responseBody = response.body() != null ? response.body().string() : "";

                    if (!response.isSuccessful()) {
                        String errMsg = parseApiError(responseBody, response.code(), apiType);
                        Log.e(TAG, "API error: " + response.code() + " - " + responseBody);
                        mainHandler.post(() -> callback.onError(errMsg));
                        return;
                    }

                    String assistantMessage;
                    if (API_ANTHROPIC.equals(apiType)) {
                        assistantMessage = parseAnthropicResponseText(responseBody);
                    } else if (API_OPENAI_RESPONSES.equals(apiType)) {
                        assistantMessage = parseOpenAiResponsesResponseText(responseBody);
                    } else {
                        assistantMessage = parseOpenAiResponseText(responseBody);
                    }
                    mainHandler.post(() -> callback.onSuccess(assistantMessage));
                } catch (Exception e) {
                    Log.e(TAG, "Parse error", e);
                    mainHandler.post(() -> callback.onError("Parse error: " + e.getMessage()));
                }
            }
        });
    }

    public void sendMessageWithTools(List<ChatMessage> conversationHistory, JsonArray tools,
                                     ChatCallbackWithTools callback) {
        sendMessageWithTools(conversationHistory, tools, null, callback);
    }

    public void sendMessageWithTools(List<ChatMessage> conversationHistory, JsonArray tools,
                                     List<ChatMessage> identityMessages, ChatCallbackWithTools callback) {
        sendMessageWithTools(conversationHistory, tools, identityMessages, (RequestScope) null, callback);
    }

    public void sendMessageWithTools(List<ChatMessage> conversationHistory, JsonArray tools,
                                     List<ChatMessage> identityMessages, RequestScope scope,
                                     ChatCallbackWithTools callback) {
        if (!settingsManager.isConfigured()) {
            Log.w(TAG, "sendMessageWithTools: isConfigured() returned false");
            mainHandler.post(() -> callback.onError("API key not configured. Please set it in Settings."));
            return;
        }

        String apiType = settingsManager.getApiType();
        String apiUrl = settingsManager.getApiUrl();
        String apiKey = settingsManager.getApiKey();
        Log.d(TAG, "sendMessageWithTools: apiType=" + apiType + ", apiUrl=" + apiUrl
                + ", apiKey=" + (apiKey != null && !apiKey.isEmpty() ? "(set)" : "(empty)")
                + ", model=" + settingsManager.getModelName());

        if (apiUrl == null || apiUrl.isEmpty()) {
            mainHandler.post(() -> callback.onError("No API URL configured for selected model. Please check Settings."));
            return;
        }
        String jsonBody;
        Request.Builder requestBuilder;

        if (API_ANTHROPIC.equals(apiType)) {
            jsonBody = gson.toJson(buildAnthropicRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildAnthropicRequestBuilder(jsonBody);
        } else if (API_OPENAI_RESPONSES.equals(apiType)) {
            jsonBody = gson.toJson(buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        } else {
            jsonBody = gson.toJson(buildOpenAiRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        }

        Request request = requestBuilder.build();
        Log.d(TAG, "sendMessageWithTools: HTTP " + request.method() + " " + request.url());

        enqueueScoped(request, scope, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (call.isCanceled()) {
                    Log.d(TAG, "Request canceled");
                    return;
                }
                Log.e(TAG, "Network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try {
                    String responseBody = response.body() != null ? response.body().string() : "";

                    if (!response.isSuccessful()) {
                        String errMsg = parseApiError(responseBody, response.code(), apiType);
                        Log.e(TAG, "API error: " + response.code() + " - " + responseBody);
                        mainHandler.post(() -> callback.onError(errMsg));
                        return;
                    }

                    LlmResponse llmResponse;
                    if (API_ANTHROPIC.equals(apiType)) {
                        llmResponse = parseAnthropicResponseWithTools(responseBody);
                    } else if (API_OPENAI_RESPONSES.equals(apiType)) {
                        llmResponse = parseOpenAiResponsesResponseWithTools(responseBody);
                    } else {
                        llmResponse = parseOpenAiResponseWithTools(responseBody);
                    }
                    mainHandler.post(() -> callback.onSuccess(llmResponse));
                } catch (Exception e) {
                    Log.e(TAG, "Parse error", e);
                    mainHandler.post(() -> callback.onError("Parse error: " + e.getMessage()));
                }
            }
        });
    }

    // ==================== Per-model overloads ====================

    /**
     * Send a message with tools using an explicit provider/model instead of the
     * global default. Used by workflow nodes that specify a per-node model.
     */
    public void sendMessageWithTools(List<ChatMessage> conversationHistory, JsonArray tools,
                                     List<ChatMessage> identityMessages,
                                     io.finett.droidclaw.model.Provider provider,
                                     io.finett.droidclaw.model.Model model,
                                     ChatCallbackWithTools callback) {
        sendMessageWithTools(conversationHistory, tools, identityMessages, provider, model, null, callback);
    }

    public void sendMessageWithTools(List<ChatMessage> conversationHistory, JsonArray tools,
                                     List<ChatMessage> identityMessages,
                                     io.finett.droidclaw.model.Provider provider,
                                     io.finett.droidclaw.model.Model model,
                                     RequestScope scope,
                                     ChatCallbackWithTools callback) {
        if (provider == null || model == null) {
            sendMessageWithTools(conversationHistory, tools, identityMessages, scope, callback);
            return;
        }

        String apiUrl = provider.getBaseUrl();
        if (apiUrl == null || apiUrl.isEmpty()) {
            mainHandler.post(() -> callback.onError("No API URL configured for provider " + provider.getId()));
            return;
        }

        String apiType = resolveApiType(provider, model);
        String jsonBody;
        Request.Builder requestBuilder;

        if (API_ANTHROPIC.equals(apiType)) {
            jsonBody = gson.toJson(buildAnthropicRequestBody(conversationHistory, tools, identityMessages, model,
                    resolveEffort(scope)));
            requestBuilder = buildRequestBuilderForProvider(jsonBody, provider, apiType);
        } else if (API_OPENAI_RESPONSES.equals(apiType)) {
            jsonBody = gson.toJson(buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages,
                    model, resolveEffort(scope)));
            requestBuilder = buildRequestBuilderForProvider(jsonBody, provider, apiType);
        } else {
            jsonBody = gson.toJson(buildOpenAiRequestBody(conversationHistory, tools, identityMessages, model,
                    resolveEffort(scope)));
            requestBuilder = buildRequestBuilderForProvider(jsonBody, provider, apiType);
        }

        Request request = requestBuilder.build();
        Log.d(TAG, "sendMessageWithTools (per-model): HTTP " + request.method() + " " + request.url()
                + " model=" + model.getId());

        enqueueScoped(request, scope, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (call.isCanceled()) {
                    Log.d(TAG, "Request canceled");
                    return;
                }
                Log.e(TAG, "Network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try {
                    String responseBody = response.body() != null ? response.body().string() : "";
                    if (!response.isSuccessful()) {
                        String errMsg = parseApiError(responseBody, response.code(), apiType);
                        Log.e(TAG, "API error: " + response.code() + " - " + responseBody);
                        mainHandler.post(() -> callback.onError(errMsg));
                        return;
                    }
                    LlmResponse llmResponse;
                    if (API_ANTHROPIC.equals(apiType)) {
                        llmResponse = parseAnthropicResponseWithTools(responseBody);
                    } else if (API_OPENAI_RESPONSES.equals(apiType)) {
                        llmResponse = parseOpenAiResponsesResponseWithTools(responseBody);
                    } else {
                        llmResponse = parseOpenAiResponseWithTools(responseBody);
                    }
                    mainHandler.post(() -> callback.onSuccess(llmResponse));
                } catch (Exception e) {
                    Log.e(TAG, "Parse error", e);
                    mainHandler.post(() -> callback.onError("Parse error: " + e.getMessage()));
                }
            }
        });
    }

    public void sendMessageStructured(List<ChatMessage> conversationHistory, JsonArray tools,
                                      List<ChatMessage> identityMessages,
                                      JsonObject responseSchema,
                                      io.finett.droidclaw.model.Provider provider,
                                      io.finett.droidclaw.model.Model model,
                                      StructuredResponseCallback callback) {
        sendMessageStructured(conversationHistory, tools, identityMessages, responseSchema,
                provider, model, null, callback);
    }

    public void sendMessageStructured(List<ChatMessage> conversationHistory, JsonArray tools,
                                      List<ChatMessage> identityMessages,
                                      JsonObject responseSchema,
                                      io.finett.droidclaw.model.Provider provider,
                                      io.finett.droidclaw.model.Model model,
                                      RequestScope scope,
                                      StructuredResponseCallback callback) {
        if (provider == null || model == null) {
            sendMessageStructured(conversationHistory, tools, identityMessages, responseSchema, scope, callback);
            return;
        }

        String apiUrl = provider.getBaseUrl();
        if (apiUrl == null || apiUrl.isEmpty()) {
            mainHandler.post(() -> callback.onError("No API URL configured for provider " + provider.getId()));
            return;
        }

        String apiType = resolveApiType(provider, model);
        String jsonBody;
        Request.Builder requestBuilder;

        if (API_ANTHROPIC.equals(apiType)) {
            List<ChatMessage> augmentedIdentity = buildAnthropicSchemaInstructions(identityMessages, responseSchema);
            jsonBody = gson.toJson(buildAnthropicRequestBody(conversationHistory, tools, augmentedIdentity, model,
                    resolveEffort(scope)));
            requestBuilder = buildRequestBuilderForProvider(jsonBody, provider, apiType);
        } else if (API_OPENAI_RESPONSES.equals(apiType)) {
            JsonObject body = buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages, model,
                    resolveEffort(scope));
            addResponsesStructuredFormat(body, responseSchema);
            jsonBody = gson.toJson(body);
            requestBuilder = buildRequestBuilderForProvider(jsonBody, provider, apiType);
        } else {
            JsonObject body = buildOpenAiRequestBody(conversationHistory, tools, identityMessages, model,
                resolveEffort(scope));
            JsonObject responseFormat = new JsonObject();
            responseFormat.addProperty("type", "json_schema");
            JsonObject jsonSchema = new JsonObject();
            jsonSchema.addProperty("strict", true);
            jsonSchema.add("schema", responseSchema);
            responseFormat.add("json_schema", jsonSchema);
            body.add("response_format", responseFormat);
            jsonBody = gson.toJson(body);
            requestBuilder = buildRequestBuilderForProvider(jsonBody, provider, apiType);
        }

        enqueueScoped(requestBuilder.build(), scope, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (call.isCanceled()) {
                    Log.d(TAG, "Request canceled");
                    return;
                }
                Log.e(TAG, "Network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try {
                    String responseBody = response.body() != null ? response.body().string() : "";
                    if (!response.isSuccessful()) {
                        String errMsg = parseApiError(responseBody, response.code(), apiType);
                        Log.e(TAG, "API error: " + response.code() + " - " + responseBody);
                        mainHandler.post(() -> callback.onError(errMsg));
                        return;
                    }
                    StructuredResponse structuredResponse;
                    if (API_ANTHROPIC.equals(apiType)) {
                        LlmResponse llmResp = parseAnthropicResponseWithTools(responseBody);
                        structuredResponse = new StructuredResponse(
                                llmResp.getContent(), null, llmResp.getToolCalls(), llmResp.getUsage());
                    } else if (API_OPENAI_RESPONSES.equals(apiType)) {
                        structuredResponse = parseOpenAiResponsesStructuredResponse(responseBody);
                    } else {
                        structuredResponse = parseOpenAiStructuredResponse(responseBody);
                    }
                    mainHandler.post(() -> callback.onSuccess(structuredResponse));
                } catch (Exception e) {
                    Log.e(TAG, "Parse error", e);
                    mainHandler.post(() -> callback.onError("Parse error: " + e.getMessage()));
                }
            }
        });
    }

    // ==================== Per-model helpers ====================

    private String resolveApiType(io.finett.droidclaw.model.Provider provider,
                                   io.finett.droidclaw.model.Model model) {
        // Model-level api takes precedence, then provider-level, then global
        if (model.getApi() != null && !model.getApi().isEmpty()) return model.getApi();
        if (provider.getApi() != null && !provider.getApi().isEmpty()) return provider.getApi();
        return settingsManager.getApiType();
    }

    /** Effort set on the run's request scope, or null when the run set none. */
    private static Effort resolveEffort(RequestScope scope) {
        return scope != null ? scope.getEffort() : null;
    }

    /** Whether the default model has the reasoning flag, which gates the effort API param. */
    private boolean globalReasoningEnabled() {
        Object[] selected = settingsManager.getSelectedProviderAndModel();
        if (selected == null || selected.length < 2 || !(selected[1] instanceof Model)) {
            return false;
        }
        return ((Model) selected[1]).isReasoning();
    }

    private Request.Builder buildRequestBuilderForProvider(String jsonBody,
                                                            io.finett.droidclaw.model.Provider provider,
                                                            String apiType) {
        Request.Builder builder = new Request.Builder()
                .url(provider.getBaseUrl())
                .addHeader("Content-Type", "application/json");

        String apiKey = provider.getApiKey();
        if (API_ANTHROPIC.equals(apiType)) {
            builder.addHeader("anthropic-version", ANTHROPIC_VERSION);
            if (apiKey != null && !apiKey.trim().isEmpty()) {
                builder.addHeader("x-api-key", apiKey);
            }
        } else {
            if (apiKey != null && !apiKey.trim().isEmpty() && !"lm-studio".equalsIgnoreCase(apiKey.trim())) {
                builder.addHeader("Authorization", "Bearer " + apiKey);
            }
        }

        builder.post(RequestBody.create(jsonBody, JSON));
        return builder;
    }

    private JsonObject buildOpenAiRequestBody(List<ChatMessage> conversationHistory,
                                               JsonArray tools,
                                               List<ChatMessage> identityMessages,
                                               io.finett.droidclaw.model.Model model,
                                               Effort effort) {
        JsonObject body = buildOpenAiRequestBody(conversationHistory, tools, identityMessages,
                effort, model.isReasoning());
        body.addProperty("model", model.getId());
        if (model.getMaxTokens() > 0) {
            body.addProperty("max_tokens", model.getMaxTokens());
        }
        return body;
    }

    private JsonObject buildAnthropicRequestBody(List<ChatMessage> conversationHistory,
                                                   JsonArray tools,
                                                   List<ChatMessage> identityMessages,
                                                   io.finett.droidclaw.model.Model model,
                                                   Effort effort) {
        JsonObject body = buildAnthropicRequestBody(conversationHistory, tools, identityMessages,
                effort, model.isReasoning());
        body.addProperty("model", model.getId());
        if (model.getMaxTokens() > 0) {
            body.addProperty("max_tokens", model.getMaxTokens());
        }
        return body;
    }

    // ==================== Structured outputs ====================

    /**
     * Send a message with structured outputs support.
     *
     * <p>For OpenAI: uses {@code response_format} with {@code json_schema} and {@code strict: true}
     * to guarantee JSON schema adherence.</p>
     * <p>For Anthropic: structured output schema is not natively supported; the schema is injected
     * as a system instruction instead.</p>
     *
     * @param conversationHistory Full conversation history
     * @param tools               Tool definitions (can be null)
     * @param identityMessages    System messages for identity context (soul.md, user.md)
     * @param responseSchema      JSON Schema for Structured Outputs
     * @param callback            Callback with {@link StructuredResponse}
     */
    public void sendMessageStructured(List<ChatMessage> conversationHistory, JsonArray tools,
                                      List<ChatMessage> identityMessages,
                                      JsonObject responseSchema, StructuredResponseCallback callback) {
        sendMessageStructured(conversationHistory, tools, identityMessages, responseSchema,
                (RequestScope) null, callback);
    }

    public void sendMessageStructured(List<ChatMessage> conversationHistory, JsonArray tools,
                                      List<ChatMessage> identityMessages,
                                      JsonObject responseSchema, RequestScope scope,
                                      StructuredResponseCallback callback) {
        if (!settingsManager.isConfigured()) {
            Log.w(TAG, "sendMessageStructured: isConfigured() returned false");
            mainHandler.post(() -> callback.onError("API key not configured. Please set it in Settings."));
            return;
        }

        String apiType = settingsManager.getApiType();
        String apiUrl = settingsManager.getApiUrl();
        Log.d(TAG, "sendMessageStructured: apiType=" + apiType + ", apiUrl=" + apiUrl
                + ", model=" + settingsManager.getModelName());

        if (apiUrl == null || apiUrl.isEmpty()) {
            mainHandler.post(() -> callback.onError("No API URL configured for selected model. Please check Settings."));
            return;
        }

        String jsonBody;
        Request.Builder requestBuilder;

        if (API_ANTHROPIC.equals(apiType)) {
            // Inject schema as a system instruction appended to identity messages
            List<ChatMessage> augmentedIdentity = buildAnthropicSchemaInstructions(
                    identityMessages, responseSchema);
            jsonBody = gson.toJson(buildAnthropicRequestBody(conversationHistory, tools, augmentedIdentity,
                    resolveEffort(scope), globalReasoningEnabled()));
            requestBuilder = buildAnthropicRequestBuilder(jsonBody);
        } else if (API_OPENAI_RESPONSES.equals(apiType)) {
            JsonObject body = buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled());
            addResponsesStructuredFormat(body, responseSchema);
            jsonBody = gson.toJson(body);
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        } else {
            JsonObject body = buildOpenAiRequestBodyWithStructuredOutput(
                    conversationHistory, tools, identityMessages, responseSchema,
                    resolveEffort(scope));
            jsonBody = gson.toJson(body);
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        }

        enqueueScoped(requestBuilder.build(), scope, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (call.isCanceled()) {
                    Log.d(TAG, "Request canceled");
                    return;
                }
                Log.e(TAG, "Network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try {
                    String responseBody = response.body() != null ? response.body().string() : "";

                    if (!response.isSuccessful()) {
                        String errMsg = parseApiError(responseBody, response.code(), apiType);
                        Log.e(TAG, "API error: " + response.code() + " - " + responseBody);
                        mainHandler.post(() -> callback.onError(errMsg));
                        return;
                    }

                    StructuredResponse structuredResponse;
                    if (API_ANTHROPIC.equals(apiType)) {
                        // Anthropic has no explicit refusal; wrap LlmResponse
                        LlmResponse llmResp = parseAnthropicResponseWithTools(responseBody);
                        structuredResponse = new StructuredResponse(
                                llmResp.getContent(), null, llmResp.getToolCalls(), llmResp.getUsage());
                    } else if (API_OPENAI_RESPONSES.equals(apiType)) {
                        structuredResponse = parseOpenAiResponsesStructuredResponse(responseBody);
                    } else {
                        structuredResponse = parseOpenAiStructuredResponse(responseBody);
                    }
                    mainHandler.post(() -> callback.onSuccess(structuredResponse));
                } catch (Exception e) {
                    Log.e(TAG, "Parse error", e);
                    mainHandler.post(() -> callback.onError("Parse error: " + e.getMessage()));
                }
            }
        });
    }

    /**
     * Streaming variant of {@link #sendMessageWithTools(List, JsonArray, List, ChatCallbackWithTools)}.
     *
     * <p>Sends the request with {@code stream: true} and parses the Server-Sent-Events
     * response incrementally: text deltas are delivered to
     * {@link StreamingChatCallback#onDelta(String)} as they arrive, and the final
     * assembled response (text + tool calls + token usage) is delivered to
     * {@link StreamingChatCallback#onSuccess(LlmResponse)} with the same shape as the
     * non-streaming path.</p>
     *
     * <p>For OpenAI-compatible endpoints, {@code stream_options.include_usage} is
     * requested so token usage arrives in the final chunk; servers that ignore the
     * field simply produce a response without usage.</p>
     */
    public void sendMessageWithToolsStreaming(List<ChatMessage> conversationHistory, JsonArray tools,
                                              List<ChatMessage> identityMessages,
                                              StreamingChatCallback callback) {
        sendMessageWithToolsStreaming(conversationHistory, tools, identityMessages, null, callback);
    }

    public void sendMessageWithToolsStreaming(List<ChatMessage> conversationHistory, JsonArray tools,
                                              List<ChatMessage> identityMessages,
                                              RequestScope scope,
                                              StreamingChatCallback callback) {
        if (!settingsManager.isConfigured()) {
            Log.w(TAG, "sendMessageWithToolsStreaming: isConfigured() returned false");
            mainHandler.post(() -> callback.onError("API key not configured. Please set it in Settings."));
            return;
        }

        String apiType = settingsManager.getApiType();
        String apiUrl = settingsManager.getApiUrl();
        Log.d(TAG, "sendMessageWithToolsStreaming: apiType=" + apiType + ", apiUrl=" + apiUrl
                + ", model=" + settingsManager.getModelName());

        if (apiUrl == null || apiUrl.isEmpty()) {
            mainHandler.post(() -> callback.onError("No API URL configured for selected model. Please check Settings."));
            return;
        }

        String jsonBody;
        Request.Builder requestBuilder;

        if (API_ANTHROPIC.equals(apiType)) {
            JsonObject body = buildAnthropicRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled());
            body.addProperty("stream", true);
            jsonBody = gson.toJson(body);
            requestBuilder = buildAnthropicRequestBuilder(jsonBody);
        } else if (API_OPENAI_RESPONSES.equals(apiType)) {
            JsonObject body = buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled());
            body.addProperty("stream", true);
            jsonBody = gson.toJson(body);
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        } else {
            JsonObject body = buildOpenAiRequestBody(conversationHistory, tools, identityMessages,
                    resolveEffort(scope), globalReasoningEnabled());
            body.addProperty("stream", true);
            JsonObject streamOptions = new JsonObject();
            streamOptions.addProperty("include_usage", true);
            body.add("stream_options", streamOptions);
            jsonBody = gson.toJson(body);
            requestBuilder = buildOpenAiRequestBuilder(jsonBody);
        }

        requestBuilder.addHeader("Accept", "text/event-stream");
        Request request = requestBuilder.build();
        Log.d(TAG, "sendMessageWithToolsStreaming: HTTP " + request.method() + " " + request.url());

        enqueueScoped(request, scope, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (call.isCanceled()) {
                    Log.d(TAG, "Streaming request canceled");
                    return;
                }
                Log.e(TAG, "Network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    String responseBody = response.body() != null ? response.body().string() : "";
                    String errMsg = parseApiError(responseBody, response.code(), apiType);
                    Log.e(TAG, "API error: " + response.code() + " - " + responseBody);
                    mainHandler.post(() -> callback.onError(errMsg));
                    return;
                }
                if (response.body() == null) {
                    mainHandler.post(() -> callback.onError("Empty response body"));
                    return;
                }

                final SseStreamAccumulator accumulator = new SseStreamAccumulator(apiType,
                        new SseStreamAccumulator.Listener() {
                            @Override
                            public void onTextDelta(String text) {
                                mainHandler.post(() -> callback.onDelta(text));
                            }
                        });

                try {
                    BufferedSource source = response.body().source();
                    String line;
                    while ((line = source.readUtf8Line()) != null) {
                        if (call.isCanceled()) {
                            Log.d(TAG, "Stream canceled mid-read");
                            return;
                        }
                        accumulator.feedLine(line);
                        if (accumulator.hasError()) break;
                    }
                } catch (IOException e) {
                    if (call.isCanceled()) {
                        Log.d(TAG, "Stream canceled (read aborted)");
                        return;
                    }
                    Log.e(TAG, "Stream read error", e);
                    mainHandler.post(() -> callback.onError("Stream read error: " + e.getMessage()));
                    return;
                } finally {
                    response.close();
                }
                accumulator.finish();

                if (accumulator.hasError()) {
                    final String err = accumulator.getError();
                    Log.e(TAG, "Stream error: " + err);
                    mainHandler.post(() -> callback.onError(err));
                    return;
                }

                final LlmResponse llmResponse = accumulator.buildResponse();
                mainHandler.post(() -> callback.onSuccess(llmResponse));
            }
        });
    }

    /**
     * Create the call for {@code request}, register it in {@code scope} (when non-null)
     * so a run-level cancel aborts only its own requests, and unregister it once the
     * callback fires. See {@link RequestScope}.
     */
    private void enqueueScoped(Request request, RequestScope scope, Callback callback) {
        Call call = client.newCall(request);
        if (scope != null) {
            scope.register(call);
        }
        call.enqueue(new Callback() {
            @Override
            public void onFailure(Call c, IOException e) {
                if (scope != null) {
                    scope.unregister(c);
                }
                callback.onFailure(c, e);
            }

            @Override
            public void onResponse(Call c, Response response) throws IOException {
                try {
                    callback.onResponse(c, response);
                } finally {
                    if (scope != null) {
                        scope.unregister(c);
                    }
                }
            }
        });
    }

    /**
     * Cancel every request on the shared OkHttp client, including requests that
     * belong to unrelated concurrent runs.
     *
     * @deprecated Cancelling the shared dispatcher aborts unrelated chats and
     * workflow nodes (issue #144). Pass a {@link RequestScope} to the send methods
     * and cancel that scope instead. Retained only for a genuine
     * "stop everything now" action.
     */
    @Deprecated
    public void cancelAllRequests() {
        client.dispatcher().cancelAll();
    }

    /**
     * Fetches the model list from a provider's models endpoint.
     *
     * <p>The Base URL follows the app-wide convention: it is the full chat
     * endpoint. The models URL is derived by replacing a trailing
     * {@code /chat/completions}, {@code /messages} or {@code /responses} segment
     * with {@code /models}; any other URL gets {@code /models} appended.</p>
     *
     * @param baseUrl full chat endpoint URL (e.g. {@code .../v1/chat/completions})
     * @param apiKey  provider API key (may be empty for local servers)
     * @param apiType one of {@link #API_OPENAI}, {@link #API_OPENAI_RESPONSES},
     *                {@link #API_ANTHROPIC}
     */
    public void fetchModels(String baseUrl, String apiKey, String apiType, ModelsCallback callback) {
        Request.Builder builder = new Request.Builder().url(buildModelsUrl(baseUrl));

        if (API_ANTHROPIC.equals(apiType)) {
            builder.addHeader("anthropic-version", ANTHROPIC_VERSION);
            if (apiKey != null && !apiKey.trim().isEmpty()) {
                builder.addHeader("x-api-key", apiKey.trim());
            }
        } else if (apiKey != null && !apiKey.trim().isEmpty()
                && !"lm-studio".equalsIgnoreCase(apiKey.trim())) {
            builder.addHeader("Authorization", "Bearer " + apiKey.trim());
        }

        client.newCall(builder.build()).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "fetchModels: network error", e);
                mainHandler.post(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                try {
                    String responseBody = response.body() != null ? response.body().string() : "";
                    if (!response.isSuccessful()) {
                        String errMsg = parseApiError(responseBody, response.code(), apiType);
                        Log.e(TAG, "fetchModels: API error " + response.code());
                        mainHandler.post(() -> callback.onError(errMsg));
                        return;
                    }
                    List<Model> models = parseModelsResponse(responseBody, apiType);
                    mainHandler.post(() -> callback.onSuccess(models));
                } catch (Exception e) {
                    Log.e(TAG, "fetchModels: parse error", e);
                    mainHandler.post(() -> callback.onError("Could not read the model list: " + e.getMessage()));
                }
            }
        });
    }

    /**
     * Derives the models-list URL from a full chat endpoint URL. The trailing
     * endpoint segment ({@code chat/completions}, {@code messages},
     * {@code responses}) is replaced with {@code models}; anything else gets
     * {@code /models} appended. Package-private for tests.
     */
    static String buildModelsUrl(String baseUrl) {
        String url = baseUrl == null ? "" : baseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.endsWith("/chat/completions")) {
            return url.substring(0, url.length() - "/chat/completions".length()) + "/models";
        }
        if (lower.endsWith("/messages") || lower.endsWith("/responses")) {
            return url.substring(0, url.lastIndexOf('/')) + "/models";
        }
        return url + "/models";
    }

    /**
     * Parses a models-list response body into {@link Model} objects. Supports
     * the OpenAI shape ({@code {"data": [...]}}), a bare JSON array, and the
     * older {@code {"models": [...]}} shape. Entries without an id are skipped;
     * the display name falls back to the id. The context window is best-effort
     * extracted from backend-specific fields when present (see
     * {@link #extractContextLength}); max tokens keep the app-wide default of
     * 4096 because /models rarely advertises an output cap.
     * Package-private for tests.
     */
    static List<Model> parseModelsResponse(String responseBody, String apiType) {
        JsonElement root = JsonParser.parseString(responseBody);
        JsonArray items = null;
        if (root.isJsonArray()) {
            items = root.getAsJsonArray();
        } else if (root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();
            if (obj.has("data") && obj.get("data").isJsonArray()) {
                items = obj.getAsJsonArray("data");
            } else if (obj.has("models") && obj.get("models").isJsonArray()) {
                items = obj.getAsJsonArray("models");
            }
        }
        if (items == null) {
            throw new IllegalStateException("Unexpected models response format");
        }

        List<Model> models = new ArrayList<>();
        for (JsonElement element : items) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject entry = element.getAsJsonObject();
            if (!entry.has("id") || entry.get("id").isJsonNull()) {
                continue;
            }
            String id = entry.get("id").getAsString().trim();
            if (id.isEmpty()) {
                continue;
            }
            String name = id;
            if (entry.has("display_name") && !entry.get("display_name").isJsonNull()) {
                String display = entry.get("display_name").getAsString().trim();
                if (!display.isEmpty()) {
                    name = display;
                }
            }
            Model model = new Model();
            model.setId(id);
            model.setName(name);
            model.setApi(apiType);
            model.setReasoning(false);
            model.setTextInput(true);
            int contextWindow = extractContextLength(entry);
            model.setContextWindow(contextWindow > 0 ? contextWindow : 4096);
            model.setMaxTokens(4096);
            models.add(model);
        }
        return models;
    }

    /**
     * Best-effort extraction of a model context length from one /models entry.
     * OpenAI-compatible backends disagree on the field name and where it sits:
     * some expose {@code context_length}, vLLM-style servers use
     * {@code max_model_len}, and llama.cpp servers surface {@code n_ctx} either
     * at the top level or nested under a {@code meta} object. Returns the first
     * positive value found, or 0 when the entry carries no usable context
     * information. Package-private for tests.
     */
    static int extractContextLength(JsonObject entry) {
        String[] topLevelFields = {"context_length", "max_model_len", "n_ctx"};
        for (String field : topLevelFields) {
            int value = readPositiveInt(entry, field);
            if (value > 0) {
                return value;
            }
        }
        if (entry.has("meta") && entry.get("meta").isJsonObject()) {
            int nested = readPositiveInt(entry.getAsJsonObject("meta"), "n_ctx");
            if (nested > 0) {
                return nested;
            }
        }
        return 0;
    }

    /** Reads a positive int from {@code field}, tolerating numbers sent as strings. */
    private static int readPositiveInt(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            return 0;
        }
        JsonElement value = obj.get(field);
        if (!value.isJsonPrimitive()) {
            return 0;
        }
        int parsed;
        try {
            if (value.getAsJsonPrimitive().isNumber()) {
                parsed = value.getAsInt();
            } else {
                parsed = Integer.parseInt(value.getAsString().trim());
            }
        } catch (NumberFormatException ignored) {
            return 0;
        }
        return parsed > 0 ? parsed : 0;
    }

    private Request.Builder buildOpenAiRequestBuilder(String jsonBody) {
        Request.Builder builder = new Request.Builder()
                .url(settingsManager.getApiUrl())
                .addHeader("Content-Type", "application/json");

        String apiKey = settingsManager.getApiKey();
        if (apiKey != null && !apiKey.trim().isEmpty() && !"lm-studio".equalsIgnoreCase(apiKey.trim())) {
            builder.addHeader("Authorization", "Bearer " + apiKey);
        }

        builder.post(RequestBody.create(jsonBody, JSON));
        return builder;
    }

    private Request.Builder buildAnthropicRequestBuilder(String jsonBody) {
        String apiKey = settingsManager.getApiKey();
        Request.Builder builder = new Request.Builder()
                .url(settingsManager.getApiUrl())
                .addHeader("Content-Type", "application/json")
                .addHeader("anthropic-version", ANTHROPIC_VERSION);

        if (apiKey != null && !apiKey.trim().isEmpty()) {
            builder.addHeader("x-api-key", apiKey);
        }

        builder.post(RequestBody.create(jsonBody, JSON));
        return builder;
    }

    private JsonObject buildOpenAiRequestBody(List<ChatMessage> conversationHistory,
                                              JsonArray tools,
                                              List<ChatMessage> identityMessages,
                                              Effort effort,
                                              boolean reasoning) {
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", settingsManager.getModelName());
        requestBody.addProperty("max_tokens", settingsManager.getMaxTokens());
        requestBody.addProperty("temperature", 0.7f);

        JsonArray messages = new JsonArray();

        if (identityMessages != null) {
            for (ChatMessage msg : identityMessages) {
                messages.add(msg.toApiMessage());
            }
        }

        for (ChatMessage chatMessage : conversationHistory) {
            messages.add(chatMessage.toApiMessage());
            if (chatMessage.getType() == ChatMessage.TYPE_USER) {
                JsonObject timeMessage = new JsonObject();
                timeMessage.addProperty("role", "system");
                timeMessage.addProperty("content", formatCurrentTime());
                messages.add(timeMessage);
            }
        }

        requestBody.add("messages", messages);

        if (tools != null && tools.size() > 0) {
            requestBody.add("tools", tools);
            requestBody.addProperty("tool_choice", "auto");
        }

        if (effort != null && reasoning) {
            requestBody.addProperty("reasoning_effort", effort.wire());
        }

        return requestBody;
    }

    private JsonObject buildOpenAiRequestBodyWithStructuredOutput(List<ChatMessage> conversationHistory,
                                                                   JsonArray tools,
                                                                   List<ChatMessage> identityMessages,
                                                                   JsonObject responseSchema,
                                                                   Effort effort) {
        JsonObject requestBody = buildOpenAiRequestBody(conversationHistory, tools, identityMessages,
                effort, globalReasoningEnabled());

        JsonObject responseFormat = new JsonObject();
        responseFormat.addProperty("type", "json_schema");

        JsonObject jsonSchema = new JsonObject();
        jsonSchema.addProperty("strict", true);
        jsonSchema.add("schema", responseSchema);
        responseFormat.add("json_schema", jsonSchema);

        requestBody.add("response_format", responseFormat);
        return requestBody;
    }

    // ==================== OpenAI Responses API ====================

    /**
     * Build the JSON request body for the OpenAI Responses API.
     *
     * <p>Key differences from Chat Completions:
     * <ul>
     *   <li>System/identity content goes in the top-level {@code instructions} field</li>
     *   <li>Conversation becomes an {@code input} item list: message items for user and
     *       assistant text, {@code function_call} items for tool calls, and
     *       {@code function_call_output} items for tool results</li>
     *   <li>Tools are flat objects ({@code name}/{@code parameters}) instead of a
     *       nested {@code function} object</li>
     *   <li>{@code max_output_tokens} replaces {@code max_tokens}</li>
     * </ul>
     * </p>
     */
    private JsonObject buildOpenAiResponsesRequestBody(List<ChatMessage> conversationHistory,
                                                       JsonArray tools,
                                                       List<ChatMessage> identityMessages,
                                                       Effort effort,
                                                       boolean reasoning) {
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", settingsManager.getModelName());
        requestBody.addProperty("max_output_tokens", settingsManager.getMaxTokens());
        requestBody.addProperty("temperature", 0.7f);

        StringBuilder instructions = new StringBuilder();
        if (identityMessages != null) {
            for (ChatMessage msg : identityMessages) {
                if (msg.getType() == ChatMessage.TYPE_SYSTEM && msg.getContent() != null) {
                    if (instructions.length() > 0) instructions.append("\n\n");
                    instructions.append(msg.getContent());
                }
            }
        }
        if (instructions.length() > 0) {
            requestBody.addProperty("instructions", instructions.toString());
        }

        JsonArray input = new JsonArray();
        for (ChatMessage chatMessage : conversationHistory) {
            for (JsonElement item : chatMessage.toResponsesApiItems()) {
                input.add(item);
            }
            if (chatMessage.getType() == ChatMessage.TYPE_USER) {
                JsonObject timeItem = new JsonObject();
                timeItem.addProperty("role", "system");
                timeItem.addProperty("content", formatCurrentTime());
                input.add(timeItem);
            }
        }
        requestBody.add("input", input);

        if (tools != null && tools.size() > 0) {
            JsonArray responsesTools = convertToolsToResponsesFormat(tools);
            if (responsesTools.size() > 0) {
                requestBody.add("tools", responsesTools);
                requestBody.addProperty("tool_choice", "auto");
            }
        }

        if (effort != null && reasoning) {
            JsonObject reasoningObj = new JsonObject();
            reasoningObj.addProperty("effort", effort.wire());
            requestBody.add("reasoning", reasoningObj);
        }

        return requestBody;
    }

    private JsonObject buildOpenAiResponsesRequestBody(List<ChatMessage> conversationHistory,
                                                       JsonArray tools,
                                                       List<ChatMessage> identityMessages,
                                                       io.finett.droidclaw.model.Model model,
                                                       Effort effort) {
        JsonObject body = buildOpenAiResponsesRequestBody(conversationHistory, tools, identityMessages,
                effort, model.isReasoning());
        body.addProperty("model", model.getId());
        if (model.getMaxTokens() > 0) {
            body.addProperty("max_output_tokens", model.getMaxTokens());
        }
        return body;
    }

    /**
     * Add Structured Outputs via the Responses API {@code text.format} field
     * (the counterpart of Chat Completions' {@code response_format}).
     */
    private JsonObject addResponsesStructuredFormat(JsonObject requestBody, JsonObject responseSchema) {
        JsonObject format = new JsonObject();
        format.addProperty("type", "json_schema");
        format.addProperty("name", "response");
        format.add("schema", responseSchema);
        format.addProperty("strict", true);

        JsonObject text = new JsonObject();
        text.add("format", format);
        requestBody.add("text", text);
        return requestBody;
    }

    /**
     * Convert OpenAI Chat Completions tool definitions to the flat Responses API form.
     *
     * <p>Completions: {@code {type:"function", function:{name, description, parameters, strict}}}</p>
     * <p>Responses: {@code {type:"function", name, description, parameters, strict}}</p>
     */
    private JsonArray convertToolsToResponsesFormat(JsonArray openAiTools) {
        JsonArray responsesTools = new JsonArray();
        for (JsonElement toolEl : openAiTools) {
            try {
                JsonObject openAiTool = toolEl.getAsJsonObject();
                if (!openAiTool.has("function")) continue;
                JsonObject function = openAiTool.getAsJsonObject("function");

                JsonObject tool = new JsonObject();
                tool.addProperty("type", "function");
                tool.addProperty("name", function.get("name").getAsString());
                if (function.has("description")) {
                    tool.addProperty("description", function.get("description").getAsString());
                }
                if (function.has("parameters")) {
                    tool.add("parameters", function.get("parameters"));
                } else {
                    JsonObject emptySchema = new JsonObject();
                    emptySchema.addProperty("type", "object");
                    tool.add("parameters", emptySchema);
                }
                if (function.has("strict")) {
                    tool.addProperty("strict", function.get("strict").getAsBoolean());
                }
                responsesTools.add(tool);
            } catch (Exception e) {
                Log.w(TAG, "Failed to convert tool to Responses format", e);
            }
        }
        return responsesTools;
    }

    /**
     * Build the JSON request body for the Anthropic Messages API.
     *
     * <p>Key differences from OpenAI:
     * <ul>
     *   <li>System content goes in the top-level {@code system} field (string or array)</li>
     *   <li>Messages only contain {@code user} and {@code assistant} roles</li>
     *   <li>Tool results are sent as {@code user} messages with {@code tool_result} content blocks</li>
     *   <li>Tool definitions use {@code input_schema} instead of {@code parameters}</li>
     * </ul>
     * </p>
     */
    private JsonObject buildAnthropicRequestBody(List<ChatMessage> conversationHistory,
                                                  JsonArray openAiTools,
                                                  List<ChatMessage> identityMessages,
                                                  Effort effort,
                                                  boolean reasoning) {
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", settingsManager.getModelName());
        requestBody.addProperty("max_tokens", settingsManager.getMaxTokens());

        // Build system prompt from identity messages
        StringBuilder systemBuilder = new StringBuilder();
        if (identityMessages != null) {
            for (ChatMessage msg : identityMessages) {
                if (msg.getType() == ChatMessage.TYPE_SYSTEM && msg.getContent() != null) {
                    if (systemBuilder.length() > 0) systemBuilder.append("\n\n");
                    systemBuilder.append(msg.getContent());
                }
            }
        }
        if (systemBuilder.length() > 0) {
            requestBody.addProperty("system", systemBuilder.toString());
        }

        JsonArray messages = new JsonArray();
        for (ChatMessage chatMessage : conversationHistory) {
            JsonObject anthropicMsg = chatMessage.toAnthropicApiMessage();
            if (anthropicMsg != null) {
                messages.add(anthropicMsg);
            }
            if (chatMessage.getType() == ChatMessage.TYPE_USER) {
                JsonObject timeMsg = new JsonObject();
                timeMsg.addProperty("role", "user");
                JsonArray timeContent = new JsonArray();
                JsonObject timeBlock = new JsonObject();
                timeBlock.addProperty("type", "text");
                timeBlock.addProperty("text", "[System: " + formatCurrentTime() + "]");
                timeContent.add(timeBlock);
                timeMsg.add("content", timeContent);
                messages.add(timeMsg);
            }
        }

        messages = mergeConsecutiveSameRoleMessages(messages);
        requestBody.add("messages", messages);

        if (openAiTools != null && openAiTools.size() > 0) {
            JsonArray anthropicTools = convertToolsToAnthropicFormat(openAiTools);
            if (anthropicTools.size() > 0) {
                requestBody.add("tools", anthropicTools);
                // tool_choice: {"type": "auto"} is the default; explicit for clarity
                JsonObject toolChoice = new JsonObject();
                toolChoice.addProperty("type", "auto");
                requestBody.add("tool_choice", toolChoice);
            }
        }

        if (effort != null && reasoning) {
            JsonObject outputConfig = new JsonObject();
            outputConfig.addProperty("effort", effort.wire());
            requestBody.add("output_config", outputConfig);
        }

        return requestBody;
    }

    private List<ChatMessage> buildAnthropicSchemaInstructions(List<ChatMessage> identityMessages,
                                                                JsonObject responseSchema) {
        List<ChatMessage> augmented = new ArrayList<>();
        if (identityMessages != null) {
            augmented.addAll(identityMessages);
        }
        if (responseSchema != null) {
            String schemaInstruction = "IMPORTANT: Your final response MUST be valid JSON that conforms " +
                    "to the following JSON Schema. Output ONLY the JSON object, no other text:\n" +
                    responseSchema.toString();
            augmented.add(new ChatMessage(schemaInstruction, ChatMessage.TYPE_SYSTEM));
        }
        return augmented;
    }

    /**
     * Convert OpenAI-format tool definitions to Anthropic format.
     *
     * <p>OpenAI: {@code {type:"function", function:{name, description, parameters, strict}}}</p>
     * <p>Anthropic: {@code {name, description, input_schema}}</p>
     */
    private JsonArray convertToolsToAnthropicFormat(JsonArray openAiTools) {
        JsonArray anthropicTools = new JsonArray();
        for (JsonElement toolEl : openAiTools) {
            try {
                JsonObject openAiTool = toolEl.getAsJsonObject();
                // Only handle function-type tools
                if (!openAiTool.has("function")) continue;
                JsonObject function = openAiTool.getAsJsonObject("function");

                JsonObject anthropicTool = new JsonObject();
                anthropicTool.addProperty("name", function.get("name").getAsString());
                if (function.has("description")) {
                    anthropicTool.addProperty("description", function.get("description").getAsString());
                }
                // Anthropic uses "input_schema" where OpenAI uses "parameters"
                if (function.has("parameters")) {
                    anthropicTool.add("input_schema", function.get("parameters"));
                } else {
                    // Minimal valid schema
                    JsonObject emptySchema = new JsonObject();
                    emptySchema.addProperty("type", "object");
                    anthropicTool.add("input_schema", emptySchema);
                }

                anthropicTools.add(anthropicTool);
            } catch (Exception e) {
                Log.w(TAG, "Failed to convert tool to Anthropic format", e);
            }
        }
        return anthropicTools;
    }

    private JsonArray mergeConsecutiveSameRoleMessages(JsonArray messages) {
        if (messages.size() == 0) return messages;

        JsonArray merged = new JsonArray();
        String currentRole = null;
        JsonArray currentContent = null;

        for (JsonElement el : messages) {
            JsonObject msg = el.getAsJsonObject();
            String role = msg.has("role") ? msg.get("role").getAsString() : "user";

            if (role.equals(currentRole)) {
                // Merge content into the current message
                appendContentToArray(currentContent, msg);
            } else {
                // Flush previous message
                if (currentRole != null && currentContent != null) {
                    JsonObject mergedMsg = new JsonObject();
                    mergedMsg.addProperty("role", currentRole);
                    if (currentContent.size() == 1 && currentContent.get(0).getAsJsonObject().has("text")
                            && currentContent.get(0).getAsJsonObject().get("type").getAsString().equals("text")) {
                        // Single text block: use string shorthand for cleaner JSON
                        mergedMsg.addProperty("content",
                                currentContent.get(0).getAsJsonObject().get("text").getAsString());
                    } else {
                        mergedMsg.add("content", currentContent);
                    }
                    merged.add(mergedMsg);
                }
                currentRole = role;
                currentContent = new JsonArray();
                appendContentToArray(currentContent, msg);
            }
        }

        // Flush last message
        if (currentRole != null && currentContent != null) {
            JsonObject mergedMsg = new JsonObject();
            mergedMsg.addProperty("role", currentRole);
            if (currentContent.size() == 1 && currentContent.get(0).getAsJsonObject().has("type")
                    && currentContent.get(0).getAsJsonObject().get("type").getAsString().equals("text")) {
                mergedMsg.addProperty("content",
                        currentContent.get(0).getAsJsonObject().get("text").getAsString());
            } else {
                mergedMsg.add("content", currentContent);
            }
            merged.add(mergedMsg);
        }

        return merged;
    }

    private void appendContentToArray(JsonArray contentArray, JsonObject msg) {
        if (msg.has("content")) {
            JsonElement contentEl = msg.get("content");
            if (contentEl.isJsonArray()) {
                // Already an array of blocks
                for (JsonElement block : contentEl.getAsJsonArray()) {
                    contentArray.add(block);
                }
            } else if (!contentEl.isJsonNull()) {
                // String content — wrap in a text block
                JsonObject textBlock = new JsonObject();
                textBlock.addProperty("type", "text");
                textBlock.addProperty("text", contentEl.getAsString());
                contentArray.add(textBlock);
            }
        }

        if (msg.has("tool_calls")) {
            // Already handled via toAnthropicApiMessage(); content should be tool_use blocks
        }
    }

    private String parseOpenAiResponseText(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
        JsonArray choices = jsonResponse.getAsJsonArray("choices");
        if (choices != null && choices.size() > 0) {
            JsonObject firstChoice = choices.get(0).getAsJsonObject();
            JsonObject message = firstChoice.getAsJsonObject("message");
            if (message != null && message.has("content")) {
                JsonElement contentElement = message.get("content");
                if (!contentElement.isJsonNull()) {
                    return contentElement.getAsString();
                }
            }
        }
        return "No response received";
    }

    private LlmResponse parseOpenAiResponseWithTools(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
        JsonArray choices = jsonResponse.getAsJsonArray("choices");

        if (choices == null || choices.size() == 0) {
            return new LlmResponse("No response received", null, null);
        }

        JsonObject firstChoice = choices.get(0).getAsJsonObject();
        JsonObject message = firstChoice.getAsJsonObject("message");

        if (message == null) {
            return new LlmResponse("No message in response", null, null);
        }

        // Extract text content (may be null when there are tool calls)
        String content = null;
        if (message.has("content") && !message.get("content").isJsonNull()) {
            content = message.get("content").getAsString();
        }

        // Extract tool calls
        List<ToolCall> toolCalls = parseOpenAiToolCalls(message);

        // Extract token usage
        TokenUsage usage = parseOpenAiUsage(jsonResponse);

        return new LlmResponse(content, toolCalls, usage);
    }

    private StructuredResponse parseOpenAiStructuredResponse(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
        JsonArray choices = jsonResponse.getAsJsonArray("choices");

        if (choices == null || choices.size() == 0) {
            return new StructuredResponse("No response received", null, null, null);
        }

        JsonObject firstChoice = choices.get(0).getAsJsonObject();
        JsonObject message = firstChoice.getAsJsonObject("message");

        if (message == null) {
            return new StructuredResponse("No message in response", null, null, null);
        }

        String content = null;
        if (message.has("content") && !message.get("content").isJsonNull()) {
            content = message.get("content").getAsString();
        }

        String refusal = null;
        if (message.has("refusal") && !message.get("refusal").isJsonNull()) {
            refusal = message.get("refusal").getAsString();
        }

        List<ToolCall> toolCalls = parseOpenAiToolCalls(message);
        TokenUsage usage = parseOpenAiUsage(jsonResponse);

        return new StructuredResponse(content, refusal, toolCalls, usage);
    }

    private List<ToolCall> parseOpenAiToolCalls(JsonObject message) {
        if (!message.has("tool_calls")) return null;

        JsonArray toolCallsArray = message.getAsJsonArray("tool_calls");
        List<ToolCall> toolCalls = new ArrayList<>();

        for (JsonElement toolCallElement : toolCallsArray) {
            try {
                JsonObject toolCallObj = toolCallElement.getAsJsonObject();
                String id = toolCallObj.get("id").getAsString();
                JsonObject function = toolCallObj.getAsJsonObject("function");
                String name = function.get("name").getAsString();
                String argumentsStr = function.get("arguments").getAsString();
                JsonObject arguments = gson.fromJson(argumentsStr, JsonObject.class);
                toolCalls.add(new ToolCall(id, name, arguments));
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse OpenAI tool call", e);
            }
        }

        return toolCalls.isEmpty() ? null : toolCalls;
    }

    private TokenUsage parseOpenAiUsage(JsonObject jsonResponse) {
        if (!jsonResponse.has("usage")) return null;
        JsonObject usageObj = jsonResponse.getAsJsonObject("usage");
        int promptTokens = usageObj.has("prompt_tokens") ? usageObj.get("prompt_tokens").getAsInt() : 0;
        int completionTokens = usageObj.has("completion_tokens") ? usageObj.get("completion_tokens").getAsInt() : 0;
        int totalTokens = usageObj.has("total_tokens") ? usageObj.get("total_tokens").getAsInt()
                : promptTokens + completionTokens;
        return new TokenUsage(totalTokens, promptTokens, completionTokens);
    }

    // ==================== OpenAI Responses API parsing ====================

    /** Collect the text of all {@code message} output items (text-only send path). */
    private String parseOpenAiResponsesResponseText(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
        String text = extractResponsesOutputText(jsonResponse);
        return text != null ? text : "No response received";
    }

    private LlmResponse parseOpenAiResponsesResponseWithTools(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);

        if (jsonResponse.has("error") && jsonResponse.get("error").isJsonObject()) {
            JsonObject err = jsonResponse.getAsJsonObject("error");
            String msg = err.has("message") ? err.get("message").getAsString() : responseBody;
            return new LlmResponse("Responses API error: " + msg, null, null);
        }

        String text = extractResponsesOutputText(jsonResponse);
        List<ToolCall> toolCalls = parseResponsesFunctionCalls(jsonResponse);
        TokenUsage usage = parseResponsesUsage(jsonResponse);

        String content = text != null ? text : null;
        if (content == null && toolCalls.isEmpty()) {
            String status = jsonResponse.has("status") ? jsonResponse.get("status").getAsString() : "";
            content = "failed".equals(status)
                    ? "Responses API returned no output (status: failed)"
                    : "No response received";
        }

        return new LlmResponse(content, toolCalls.isEmpty() ? null : toolCalls, usage);
    }

    private StructuredResponse parseOpenAiResponsesStructuredResponse(String responseBody) {
        // The Responses API has no refusal field; wrap the shared parse like the
        // Anthropic structured path does.
        LlmResponse llmResp = parseOpenAiResponsesResponseWithTools(responseBody);
        return new StructuredResponse(llmResp.getContent(), null, llmResp.getToolCalls(), llmResp.getUsage());
    }

    /** Concatenated text of all {@code output_text} parts of {@code message} items, or null. */
    private String extractResponsesOutputText(JsonObject jsonResponse) {
        JsonArray output = jsonResponse.has("output") && jsonResponse.get("output").isJsonArray()
                ? jsonResponse.getAsJsonArray("output") : null;
        if (output == null) return null;

        StringBuilder sb = new StringBuilder();
        for (JsonElement itemEl : output) {
            try {
                JsonObject item = itemEl.getAsJsonObject();
                if (!"message".equals(item.has("type") ? item.get("type").getAsString() : "")) continue;
                if (!item.has("content") || !item.get("content").isJsonArray()) continue;
                for (JsonElement partEl : item.getAsJsonArray("content")) {
                    JsonObject part = partEl.getAsJsonObject();
                    String partType = part.has("type") ? part.get("type").getAsString() : "";
                    if ("output_text".equals(partType) && part.has("text")) {
                        sb.append(part.get("text").getAsString());
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse Responses output item", e);
            }
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    /** {@code function_call} output items mapped to {@link ToolCall} (arguments arrive as a JSON string). */
    private List<ToolCall> parseResponsesFunctionCalls(JsonObject jsonResponse) {
        List<ToolCall> toolCalls = new ArrayList<>();
        JsonArray output = jsonResponse.has("output") && jsonResponse.get("output").isJsonArray()
                ? jsonResponse.getAsJsonArray("output") : null;
        if (output == null) return toolCalls;

        for (JsonElement itemEl : output) {
            try {
                JsonObject item = itemEl.getAsJsonObject();
                if (!"function_call".equals(item.has("type") ? item.get("type").getAsString() : "")) continue;
                String callId = item.has("call_id") ? item.get("call_id").getAsString() : "";
                String name = item.has("name") ? item.get("name").getAsString() : "";
                String argsStr = item.has("arguments") && !item.get("arguments").isJsonNull()
                        ? item.get("arguments").getAsString() : "";
                JsonObject arguments = new JsonObject();
                if (!argsStr.trim().isEmpty()) {
                    try {
                        arguments = gson.fromJson(argsStr, JsonObject.class);
                    } catch (Exception e) {
                        Log.w(TAG, "Responses function_call arguments were not valid JSON", e);
                    }
                }
                toolCalls.add(new ToolCall(callId, name, arguments));
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse Responses function_call item", e);
            }
        }
        return toolCalls;
    }

    private TokenUsage parseResponsesUsage(JsonObject jsonResponse) {
        if (!jsonResponse.has("usage") || !jsonResponse.get("usage").isJsonObject()) return null;
        JsonObject usageObj = jsonResponse.getAsJsonObject("usage");
        int inputTokens = usageObj.has("input_tokens") ? usageObj.get("input_tokens").getAsInt() : 0;
        int outputTokens = usageObj.has("output_tokens") ? usageObj.get("output_tokens").getAsInt() : 0;
        int totalTokens = usageObj.has("total_tokens") ? usageObj.get("total_tokens").getAsInt()
                : inputTokens + outputTokens;
        return new TokenUsage(totalTokens, inputTokens, outputTokens);
    }

    private String parseAnthropicResponseText(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
        return extractAnthropicTextContent(jsonResponse);
    }

    private LlmResponse parseAnthropicResponseWithTools(String responseBody) {
        JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);

        if (!jsonResponse.has("content")) {
            return new LlmResponse("No response received", null, null);
        }

        JsonArray contentBlocks = jsonResponse.getAsJsonArray("content");
        String stopReason = jsonResponse.has("stop_reason")
                ? jsonResponse.get("stop_reason").getAsString() : "";

        StringBuilder textContent = new StringBuilder();
        List<ToolCall> toolCalls = new ArrayList<>();

        for (JsonElement blockEl : contentBlocks) {
            try {
                JsonObject block = blockEl.getAsJsonObject();
                String blockType = block.has("type") ? block.get("type").getAsString() : "";

                if ("text".equals(blockType)) {
                    String text = block.has("text") ? block.get("text").getAsString() : "";
                    if (!text.isEmpty()) {
                        if (textContent.length() > 0) textContent.append("\n");
                        textContent.append(text);
                    }
                } else if ("tool_use".equals(blockType)) {
                    String id = block.has("id") ? block.get("id").getAsString() : "";
                    String name = block.has("name") ? block.get("name").getAsString() : "";
                    JsonObject input = block.has("input") ? block.getAsJsonObject("input") : new JsonObject();
                    toolCalls.add(new ToolCall(id, name, input));
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse Anthropic content block", e);
            }
        }

        String content = textContent.length() > 0 ? textContent.toString() : null;
        TokenUsage usage = parseAnthropicUsage(jsonResponse);

        return new LlmResponse(content, toolCalls.isEmpty() ? null : toolCalls, usage);
    }

    private String extractAnthropicTextContent(JsonObject jsonResponse) {
        if (!jsonResponse.has("content")) return "No response received";

        StringBuilder sb = new StringBuilder();
        for (JsonElement blockEl : jsonResponse.getAsJsonArray("content")) {
            try {
                JsonObject block = blockEl.getAsJsonObject();
                if ("text".equals(block.get("type").getAsString()) && block.has("text")) {
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(block.get("text").getAsString());
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse Anthropic text block", e);
            }
        }
        return sb.length() > 0 ? sb.toString() : "No response received";
    }

    private TokenUsage parseAnthropicUsage(JsonObject jsonResponse) {
        if (!jsonResponse.has("usage")) return null;
        JsonObject usageObj = jsonResponse.getAsJsonObject("usage");
        int inputTokens = usageObj.has("input_tokens") ? usageObj.get("input_tokens").getAsInt() : 0;
        int outputTokens = usageObj.has("output_tokens") ? usageObj.get("output_tokens").getAsInt() : 0;
        int total = inputTokens + outputTokens;
        // Map to TokenUsage(total, prompt=input, completion=output)
        return new TokenUsage(total, inputTokens, outputTokens);
    }

    private String parseApiError(String responseBody, int httpCode, String apiType) {
        try {
            JsonObject errorJson = gson.fromJson(responseBody, JsonObject.class);
            if (API_ANTHROPIC.equals(apiType)) {
                // Anthropic: {"type":"error","error":{"type":"...","message":"..."}}
                if (errorJson.has("error")) {
                    JsonObject err = errorJson.getAsJsonObject("error");
                    String msg = err.has("message") ? err.get("message").getAsString() : responseBody;
                    String type = err.has("type") ? err.get("type").getAsString() : "";
                    return "Anthropic API error (" + httpCode + "): " + type + " - " + msg;
                }
            } else {
                // OpenAI: {"error":{"message":"...","type":"...","code":"..."}}
                if (errorJson.has("error")) {
                    JsonObject err = errorJson.getAsJsonObject("error");
                    String msg = err.has("message") ? err.get("message").getAsString() : responseBody;
                    return "API error (" + httpCode + "): " + msg;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not parse API error body", e);
        }
        return "API error: " + httpCode + " - " + responseBody;
    }

    private String formatCurrentTime() {
        Date now = new Date();
        SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        String isoTime = isoFormat.format(now);
        SimpleDateFormat readableFormat = new SimpleDateFormat("EEEE, MMMM d, yyyy 'at' h:mm a z", Locale.US);
        String readableTime = readableFormat.format(now);
        return "Current time: " + isoTime + " (" + readableTime + ")";
    }
}
