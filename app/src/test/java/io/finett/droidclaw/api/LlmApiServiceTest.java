package io.finett.droidclaw.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import android.content.Context;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.finett.droidclaw.model.ChatMessage;
import io.finett.droidclaw.model.Effort;
import io.finett.droidclaw.model.Model;
import io.finett.droidclaw.model.Provider;
import io.finett.droidclaw.util.SettingsManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LlmApiServiceTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
    }

    private final Gson gson = new Gson();

    @Test
    public void buildRequestBody_includesSystemPromptAndConversationHistory() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "Be concise.",
                256,
                0.25f
        );

        ChatMessage userMessage = new ChatMessage("Hello", ChatMessage.TYPE_USER);
        ChatMessage assistantMessage = new ChatMessage("Hi there", ChatMessage.TYPE_ASSISTANT);

        JsonObject requestBody = invokeBuildRequestBody(
                service,
                Arrays.asList(userMessage, assistantMessage)
        );

        assertEquals("test-model", requestBody.get("model").getAsString());
        assertEquals(256, requestBody.get("max_tokens").getAsInt());
        assertEquals(0.25f, requestBody.get("temperature").getAsFloat(), 0.0001f);

        JsonArray messages = requestBody.getAsJsonArray("messages");
        assertEquals(3, messages.size());
        assertEquals("system", messages.get(0).getAsJsonObject().get("role").getAsString());
        assertEquals("Be concise.", messages.get(0).getAsJsonObject().get("content").getAsString());
        assertEquals("user", messages.get(1).getAsJsonObject().get("role").getAsString());
        assertEquals("Hello", messages.get(1).getAsJsonObject().get("content").getAsString());
        assertEquals("assistant", messages.get(2).getAsJsonObject().get("role").getAsString());
        assertEquals("Hi there", messages.get(2).getAsJsonObject().get("content").getAsString());
    }

    @Test
    public void parseResponse_returnsAssistantMessageContent() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String responseJson = "{"
                + "\"choices\":[{"
                + "\"message\":{\"content\":\"Generated reply\"}"
                + "}]"
                + "}";

        String parsed = invokeParseResponse(service, responseJson);

        assertEquals("Generated reply", parsed);
    }

    @Test
    public void parseResponse_returnsFallbackWhenChoicesMissing() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String parsed = invokeParseResponse(service, "{}");

        assertEquals("No response received", parsed);
    }

    @Test
    public void configurationErrorMessage_matchesExpectedText() {
        TestableLlmApiService service = new TestableLlmApiService(
                "",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        assertEquals(
                "API key not configured. Please set it in Settings.",
                service.buildConfigurationError()
        );
    }

    @Test
    public void requestOmitsAuthorizationHeader_forLmStudioApiKey() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "lm-studio",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        okhttp3.Request request = service.buildRequest(Collections.singletonList(
                new ChatMessage("Ping", ChatMessage.TYPE_USER)
        ));

        assertFalse(request.headers().names().contains("Authorization"));
        assertEquals("application/json", request.header("Content-Type"));
        assertEquals("https://example.com/v1/chat/completions", request.url().toString());

        JsonObject requestJson = gson.fromJson(readBody(request), JsonObject.class);
        assertEquals("test-model", requestJson.get("model").getAsString());
    }

    @Test
    public void requestIncludesAuthorizationHeader_forRegularApiKey() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "real-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        okhttp3.Request request = service.buildRequest(Collections.singletonList(
                new ChatMessage("Ping", ChatMessage.TYPE_USER)
        ));

        assertTrue(request.headers().names().contains("Authorization"));
        assertEquals("Bearer real-key", request.header("Authorization"));
    }

    @Test
    public void testToolCall_getters() {
        JsonObject args = new JsonObject();
        args.addProperty("path", "test.txt");
        
        LlmApiService.ToolCall toolCall = new LlmApiService.ToolCall(
            "call_123",
            "file_read",
            args
        );
        
        assertEquals("call_123", toolCall.getId());
        assertEquals("file_read", toolCall.getName());
        assertEquals(args, toolCall.getArguments());
        assertEquals("test.txt", toolCall.getArguments().get("path").getAsString());
    }

    @Test
    public void testLlmResponse_withContentOnly() {
        LlmApiService.LlmResponse response = new LlmApiService.LlmResponse(
            "Hello, how can I help?",
            null
        );
        
        assertEquals("Hello, how can I help?", response.getContent());
        assertFalse("Should not have tool calls", response.hasToolCalls());
        assertTrue("Tool calls list should be empty", response.getToolCalls().isEmpty());
    }

    @Test
    public void testLlmResponse_withToolCalls() {
        JsonObject args = new JsonObject();
        args.addProperty("path", ".");
        
        LlmApiService.ToolCall toolCall = new LlmApiService.ToolCall(
            "call_456",
            "file_list",
            args
        );
        
        List<LlmApiService.ToolCall> toolCalls = Arrays.asList(toolCall);
        
        LlmApiService.LlmResponse response = new LlmApiService.LlmResponse(
            null,
            toolCalls
        );
        
        assertNull("Content should be null", response.getContent());
        assertTrue("Should have tool calls", response.hasToolCalls());
        assertEquals(1, response.getToolCalls().size());
        assertEquals("file_list", response.getToolCalls().get(0).getName());
    }

    @Test
    public void testLlmResponse_withBothContentAndToolCalls() {
        JsonObject args = new JsonObject();
        
        LlmApiService.ToolCall toolCall = new LlmApiService.ToolCall(
            "call_789",
            "shell",
            args
        );
        
        LlmApiService.LlmResponse response = new LlmApiService.LlmResponse(
            "Let me check that for you",
            Arrays.asList(toolCall)
        );
        
        assertEquals("Let me check that for you", response.getContent());
        assertTrue("Should have tool calls", response.hasToolCalls());
        assertEquals(1, response.getToolCalls().size());
    }

    @Test
    public void testLlmResponse_emptyToolCallsList() {
        LlmApiService.LlmResponse response = new LlmApiService.LlmResponse(
            "Just text",
            new ArrayList<>()
        );
        
        assertEquals("Just text", response.getContent());
        assertFalse("Should not have tool calls", response.hasToolCalls());
    }

    @Test
    public void parseResponseWithTools_textOnlyResponse() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String responseJson = "{"
                + "\"choices\":[{"
                + "\"message\":{\"content\":\"Simple text response\"}"
                + "}]"
                + "}";

        LlmApiService.LlmResponse response = invokeParseResponseWithTools(service, responseJson);

        assertEquals("Simple text response", response.getContent());
        assertFalse("Should not have tool calls", response.hasToolCalls());
    }

    @Test
    public void parseResponseWithTools_withToolCalls() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String responseJson = "{"
                + "\"choices\":[{"
                + "\"message\":{"
                + "\"content\":null,"
                + "\"tool_calls\":[{"
                + "\"id\":\"call_abc123\","
                + "\"type\":\"function\","
                + "\"function\":{"
                + "\"name\":\"file_read\","
                + "\"arguments\":\"{\\\"path\\\":\\\"test.txt\\\"}\""
                + "}"
                + "}]"
                + "}"
                + "}]"
                + "}";

        LlmApiService.LlmResponse response = invokeParseResponseWithTools(service, responseJson);

        assertNull("Content should be null for tool call response", response.getContent());
        assertTrue("Should have tool calls", response.hasToolCalls());
        assertEquals(1, response.getToolCalls().size());
        
        LlmApiService.ToolCall toolCall = response.getToolCalls().get(0);
        assertEquals("call_abc123", toolCall.getId());
        assertEquals("file_read", toolCall.getName());
        assertEquals("test.txt", toolCall.getArguments().get("path").getAsString());
    }

    @Test
    public void parseResponseWithTools_multipleToolCalls() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String responseJson = "{"
                + "\"choices\":[{"
                + "\"message\":{"
                + "\"content\":null,"
                + "\"tool_calls\":["
                + "{"
                + "\"id\":\"call_1\","
                + "\"type\":\"function\","
                + "\"function\":{"
                + "\"name\":\"file_read\","
                + "\"arguments\":\"{\\\"path\\\":\\\"file1.txt\\\"}\""
                + "}"
                + "},"
                + "{"
                + "\"id\":\"call_2\","
                + "\"type\":\"function\","
                + "\"function\":{"
                + "\"name\":\"file_list\","
                + "\"arguments\":\"{\\\"path\\\":\\\".\\\",\\\"recursive\\\":true}\""
                + "}"
                + "}"
                + "]"
                + "}"
                + "}]"
                + "}";

        LlmApiService.LlmResponse response = invokeParseResponseWithTools(service, responseJson);

        assertTrue("Should have tool calls", response.hasToolCalls());
        assertEquals(2, response.getToolCalls().size());
        
        assertEquals("file_read", response.getToolCalls().get(0).getName());
        assertEquals("file_list", response.getToolCalls().get(1).getName());
        assertTrue(response.getToolCalls().get(1).getArguments().get("recursive").getAsBoolean());
    }

    @Test
    public void parseResponseWithTools_emptyChoices() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String responseJson = "{\"choices\":[]}";

        LlmApiService.LlmResponse response = invokeParseResponseWithTools(service, responseJson);

        assertEquals("No response received", response.getContent());
        assertFalse(response.hasToolCalls());
    }

    @Test
    public void parseResponseWithTools_noMessage() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                128,
                0.5f
        );

        String responseJson = "{\"choices\":[{}]}";

        LlmApiService.LlmResponse response = invokeParseResponseWithTools(service, responseJson);

        assertEquals("No message in response", response.getContent());
        assertFalse(response.hasToolCalls());
    }

    @Test
    public void buildRequestBody_withTools() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "Be concise.",
                256,
                0.25f
        );

        ChatMessage userMessage = new ChatMessage("Read test.txt", ChatMessage.TYPE_USER);
        
        JsonArray tools = new JsonArray();
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        JsonObject function = new JsonObject();
        function.addProperty("name", "file_read");
        function.addProperty("description", "Read a file");
        JsonObject params = new JsonObject();
        params.addProperty("type", "object");
        function.add("parameters", params);
        tool.add("function", function);
        tools.add(tool);

        JsonObject requestBody = invokeBuildRequestBodyWithTools(service,
            Collections.singletonList(userMessage), tools);

        assertTrue("Should have tools field", requestBody.has("tools"));
        assertEquals(1, requestBody.getAsJsonArray("tools").size());
        assertTrue("Should have tool_choice field", requestBody.has("tool_choice"));
        assertEquals("auto", requestBody.get("tool_choice").getAsString());
    }

    @Test
    public void buildRequestBody_withToolCallMessage() throws Exception {
        TestableLlmApiService service = new TestableLlmApiService(
                "secret-key",
                "https://example.com/v1/chat/completions",
                "test-model",
                "System prompt",
                256,
                0.25f
        );

        ChatMessage userMessage = new ChatMessage("Read file", ChatMessage.TYPE_USER);
        
        JsonObject args = new JsonObject();
        args.addProperty("path", "test.txt");
        LlmApiService.ToolCall toolCall = new LlmApiService.ToolCall("call_123", "file_read", args);
        ChatMessage toolCallMessage = ChatMessage.createToolCallMessage(Arrays.asList(toolCall));
        
        ChatMessage toolResultMessage = ChatMessage.createToolResultMessage(
            "call_123", "file_read", "File content here"
        );

        JsonObject requestBody = invokeBuildRequestBody(service,
            Arrays.asList(userMessage, toolCallMessage, toolResultMessage));

        JsonArray messages = requestBody.getAsJsonArray("messages");
        assertEquals(4, messages.size());

        JsonObject toolCallMsg = messages.get(2).getAsJsonObject();
        assertEquals("assistant", toolCallMsg.get("role").getAsString());
        assertTrue("Should have tool_calls", toolCallMsg.has("tool_calls"));

        JsonObject toolResultMsg = messages.get(3).getAsJsonObject();
        assertEquals("tool", toolResultMsg.get("role").getAsString());
        assertEquals("call_123", toolResultMsg.get("tool_call_id").getAsString());
        assertEquals("File content here", toolResultMsg.get("content").getAsString());
    }

    // ==================== Effort wire mapping (real LlmApiService builders) ====================

    private LlmApiService newService() {
        SettingsManager settingsManager = new SettingsManager(context);
        return new LlmApiService(settingsManager);
    }

    private List<ChatMessage> conversation() {
        return Collections.singletonList(new ChatMessage("hi", ChatMessage.TYPE_USER));
    }

    private Model reasoningModel(boolean reasoning) {
        Model model = new Model();
        model.setId("test-model");
        model.setReasoning(reasoning);
        return model;
    }

    private JsonObject invokeOpenAiBase(LlmApiService service, List<ChatMessage> messages,
            JsonArray tools, List<ChatMessage> identity, Effort effort, boolean reasoning)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("buildOpenAiRequestBody",
            java.util.List.class, JsonArray.class, java.util.List.class, Effort.class, boolean.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools, identity, effort, reasoning);
    }

    private JsonObject invokeOpenAiPerModel(LlmApiService service, List<ChatMessage> messages,
            JsonArray tools, List<ChatMessage> identity, Model model, Effort effort)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("buildOpenAiRequestBody",
            java.util.List.class, JsonArray.class, java.util.List.class, Model.class, Effort.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools, identity, model, effort);
    }

    private JsonObject invokeAnthropicBase(LlmApiService service, List<ChatMessage> messages,
            JsonArray tools, List<ChatMessage> identity, Effort effort, boolean reasoning)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("buildAnthropicRequestBody",
            java.util.List.class, JsonArray.class, java.util.List.class, Effort.class, boolean.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools, identity, effort, reasoning);
    }

    private JsonObject invokeAnthropicPerModel(LlmApiService service, List<ChatMessage> messages,
            JsonArray tools, List<ChatMessage> identity, Model model, Effort effort)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("buildAnthropicRequestBody",
            java.util.List.class, JsonArray.class, java.util.List.class, Model.class, Effort.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools, identity, model, effort);
    }

    @Test
    public void openaiReasoningEffortPresent_whenReasoningEnabled() throws Exception {
        JsonObject body = invokeOpenAiBase(newService(), conversation(), null, null, Effort.HIGH, true);
        assertEquals("high", body.get("reasoning_effort").getAsString());
    }

    @Test
    public void openaiReasoningEffortAbsent_whenReasoningDisabled() throws Exception {
        JsonObject body = invokeOpenAiBase(newService(), conversation(), null, null, Effort.HIGH, false);
        assertFalse(body.has("reasoning_effort"));
    }

    @Test
    public void openaiReasoningEffortAbsent_whenEffortNull() throws Exception {
        JsonObject body = invokeOpenAiBase(newService(), conversation(), null, null, null, true);
        assertFalse(body.has("reasoning_effort"));
    }

    @Test
    public void anthropicOutputConfigEffortPresent_whenReasoningEnabled() throws Exception {
        JsonObject body = invokeAnthropicBase(newService(), conversation(), null, null, Effort.HIGH, true);
        assertTrue(body.has("output_config"));
        assertEquals("high", body.getAsJsonObject("output_config").get("effort").getAsString());
    }

    @Test
    public void anthropicOutputConfigEffortAbsent_whenReasoningDisabled() throws Exception {
        JsonObject body = invokeAnthropicBase(newService(), conversation(), null, null, Effort.HIGH, false);
        assertFalse(body.has("output_config"));
    }

    @Test
    public void openaiPerModelGatesOnModelReasoning() throws Exception {
        LlmApiService service = newService();
        JsonObject on = invokeOpenAiPerModel(service, conversation(), null, null, reasoningModel(true), Effort.HIGH);
        JsonObject off = invokeOpenAiPerModel(service, conversation(), null, null, reasoningModel(false), Effort.HIGH);
        assertTrue("reasoning model should carry reasoning_effort", on.has("reasoning_effort"));
        assertFalse("non-reasoning model must not carry reasoning_effort", off.has("reasoning_effort"));
    }

    @Test
    public void anthropicPerModelGatesOnModelReasoning() throws Exception {
        LlmApiService service = newService();
        JsonObject on = invokeAnthropicPerModel(service, conversation(), null, null, reasoningModel(true), Effort.HIGH);
        JsonObject off = invokeAnthropicPerModel(service, conversation(), null, null, reasoningModel(false), Effort.HIGH);
        assertTrue("reasoning model should carry output_config.effort", on.has("output_config"));
        assertFalse("non-reasoning model must not carry output_config", off.has("output_config"));
    }

    @Test
    public void effortSourcedFromRequestScope() throws Exception {
        LlmApiService service = newService();
        Method resolve = LlmApiService.class.getDeclaredMethod("resolveEffort", RequestScope.class);
        resolve.setAccessible(true);

        RequestScope scope = new RequestScope();
        scope.setEffort(Effort.HIGH);
        assertSame("effort is read from the run scope", Effort.HIGH, resolve.invoke(null, scope));

        scope.setEffort(null);
        assertNull(resolve.invoke(null, scope));
        assertNull(resolve.invoke(null, (Object) null));
    }

    @Test
    public void globalReasoningEnabled_reflectsSelectedReasoningModel() throws Exception {
        SettingsManager settingsManager = new SettingsManager(context);
        LlmApiService service = new LlmApiService(settingsManager);
        Method enabled = LlmApiService.class.getDeclaredMethod("globalReasoningEnabled");
        enabled.setAccessible(true);

        assertFalse("no model selected yet -> reasoning disabled", (Boolean) enabled.invoke(service));

        Provider provider = new Provider();
        provider.setId("test-provider");
        provider.setBaseUrl("https://example.com/v1");
        settingsManager.addProvider(provider);
        settingsManager.addModel("test-provider", reasoningModel(true));
        settingsManager.getAgentConfig().setDefaultModel("test-provider/test-model");

        assertTrue("selected reasoning model enables the effort API parameter",
                (Boolean) enabled.invoke(service));
    }

    private JsonObject invokeBuildRequestBody(TestableLlmApiService service, java.util.List<ChatMessage> messages) throws Exception {
        Method method = TestableLlmApiService.class.getDeclaredMethod("buildRequestBody", java.util.List.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages);
    }

    private JsonObject invokeBuildRequestBodyWithTools(TestableLlmApiService service,
            java.util.List<ChatMessage> messages, JsonArray tools) throws Exception {
        Method method = TestableLlmApiService.class.getDeclaredMethod("buildRequestBody",
            java.util.List.class, JsonArray.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools);
    }

    private String invokeParseResponse(TestableLlmApiService service, String responseBody) throws Exception {
        Method method = TestableLlmApiService.class.getDeclaredMethod("parseResponse", String.class);
        method.setAccessible(true);
        return (String) method.invoke(service, responseBody);
    }

    private LlmApiService.LlmResponse invokeParseResponseWithTools(TestableLlmApiService service,
            String responseBody) throws Exception {
        Method method = TestableLlmApiService.class.getDeclaredMethod("parseResponseWithTools", String.class);
        method.setAccessible(true);
        return (LlmApiService.LlmResponse) method.invoke(service, responseBody);
    }

    private String readBody(okhttp3.Request request) throws Exception {
        okio.Buffer buffer = new okio.Buffer();
        if (request.body() != null) {
            request.body().writeTo(buffer);
        }
        return buffer.readUtf8();
    }

    // ==================== OpenAI Responses API (real LlmApiService builders/parsers) ====================

    private JsonObject invokeResponsesBase(LlmApiService service, List<ChatMessage> messages,
            JsonArray tools, List<ChatMessage> identity, Effort effort, boolean reasoning)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("buildOpenAiResponsesRequestBody",
            java.util.List.class, JsonArray.class, java.util.List.class, Effort.class, boolean.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools, identity, effort, reasoning);
    }

    private JsonObject invokeResponsesPerModel(LlmApiService service, List<ChatMessage> messages,
            JsonArray tools, List<ChatMessage> identity, Model model, Effort effort)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("buildOpenAiResponsesRequestBody",
            java.util.List.class, JsonArray.class, java.util.List.class, Model.class, Effort.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(service, messages, tools, identity, model, effort);
    }

    private LlmApiService.LlmResponse invokeResponsesParse(LlmApiService service, String responseBody)
            throws Exception {
        Method method = LlmApiService.class.getDeclaredMethod("parseOpenAiResponsesResponseWithTools",
            String.class);
        method.setAccessible(true);
        return (LlmApiService.LlmResponse) method.invoke(service, responseBody);
    }

    @Test
    public void responsesBuilder_identityGoesToInstructions() throws Exception {
        List<ChatMessage> identity = Collections.singletonList(
                new ChatMessage("Be concise.", ChatMessage.TYPE_SYSTEM));
        JsonObject body = invokeResponsesBase(newService(), conversation(), null, identity, null, false);

        assertEquals("Be concise.", body.get("instructions").getAsString());
        assertFalse("No messages field in the Responses API", body.has("messages"));
        assertEquals(4096, body.get("max_output_tokens").getAsInt());
        assertEquals(0.7f, body.get("temperature").getAsFloat(), 0.0001f);
    }

    @Test
    public void responsesBuilder_inputItemsForTextToolCallAndToolResult() throws Exception {
        JsonObject args = new JsonObject();
        args.addProperty("path", "a.txt");
        List<ChatMessage> messages = Arrays.asList(
                new ChatMessage("Read file", ChatMessage.TYPE_USER),
                ChatMessage.createToolCallMessage(
                        Collections.singletonList(new LlmApiService.ToolCall("call_1", "file_read", args))),
                ChatMessage.createToolResultMessage("call_1", "file_read", "content here"));

        JsonObject body = invokeResponsesBase(newService(), messages, null, null, null, false);
        JsonArray input = body.getAsJsonArray("input");
        assertEquals(4, input.size());

        JsonObject userItem = input.get(0).getAsJsonObject();
        assertEquals("user", userItem.get("role").getAsString());
        assertEquals("Read file", userItem.get("content").getAsString());

        JsonObject timeItem = input.get(1).getAsJsonObject();
        assertEquals("system", timeItem.get("role").getAsString());
        assertTrue(timeItem.get("content").getAsString().startsWith("Current time:"));

        JsonObject fcItem = input.get(2).getAsJsonObject();
        assertEquals("function_call", fcItem.get("type").getAsString());
        assertEquals("call_1", fcItem.get("call_id").getAsString());
        assertEquals("file_read", fcItem.get("name").getAsString());
        assertEquals("a.txt", gson.fromJson(fcItem.get("arguments").getAsString(), JsonObject.class)
                .get("path").getAsString());

        JsonObject outItem = input.get(3).getAsJsonObject();
        assertEquals("function_call_output", outItem.get("type").getAsString());
        assertEquals("call_1", outItem.get("call_id").getAsString());
        assertEquals("content here", outItem.get("output").getAsString());
    }

    @Test
    public void responsesBuilder_toolsFlattened() throws Exception {
        JsonArray tools = new JsonArray();
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        JsonObject function = new JsonObject();
        function.addProperty("name", "file_read");
        function.addProperty("description", "Read a file");
        JsonObject params = new JsonObject();
        params.addProperty("type", "object");
        function.add("parameters", params);
        function.addProperty("strict", true);
        tool.add("function", function);
        tools.add(tool);

        JsonObject body = invokeResponsesBase(newService(), conversation(), tools, null, null, false);

        JsonArray responsesTools = body.getAsJsonArray("tools");
        assertEquals(1, responsesTools.size());
        JsonObject flat = responsesTools.get(0).getAsJsonObject();
        assertEquals("function", flat.get("type").getAsString());
        assertEquals("file_read", flat.get("name").getAsString());
        assertEquals("Read a file", flat.get("description").getAsString());
        assertTrue(flat.has("parameters"));
        assertTrue(flat.get("strict").getAsBoolean());
        assertFalse("No nested function object in Responses tools", flat.has("function"));
        assertEquals("auto", body.get("tool_choice").getAsString());
    }

    @Test
    public void responsesBuilder_reasoningEffort() throws Exception {
        JsonObject withEffort = invokeResponsesBase(newService(), conversation(), null, null,
                Effort.HIGH, true);
        assertEquals("high", withEffort.getAsJsonObject("reasoning").get("effort").getAsString());

        JsonObject reasoningDisabled = invokeResponsesBase(newService(), conversation(), null, null,
                Effort.HIGH, false);
        assertFalse(reasoningDisabled.has("reasoning"));

        JsonObject noEffort = invokeResponsesBase(newService(), conversation(), null, null, null, true);
        assertFalse(noEffort.has("reasoning"));
    }

    @Test
    public void responsesBuilder_perModelOverrides() throws Exception {
        Model model = new Model();
        model.setId("resp-model");
        model.setReasoning(true);
        model.setMaxTokens(1234);

        JsonObject body = invokeResponsesPerModel(newService(), conversation(), null, null, model,
                Effort.LOW);
        assertEquals("resp-model", body.get("model").getAsString());
        assertEquals(1234, body.get("max_output_tokens").getAsInt());
        assertEquals("low", body.getAsJsonObject("reasoning").get("effort").getAsString());
    }

    @Test
    public void responsesStructured_textFormatAdded() throws Exception {
        LlmApiService service = newService();
        JsonObject body = invokeResponsesBase(service, conversation(), null, null, null, false);
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        Method method = LlmApiService.class.getDeclaredMethod("addResponsesStructuredFormat",
                JsonObject.class, JsonObject.class);
        method.setAccessible(true);
        method.invoke(service, body, schema);

        JsonObject format = body.getAsJsonObject("text").getAsJsonObject("format");
        assertEquals("json_schema", format.get("type").getAsString());
        assertEquals("response", format.get("name").getAsString());
        assertTrue(format.get("strict").getAsBoolean());
        assertEquals(schema, format.get("schema"));
    }

    @Test
    public void responsesParse_textFunctionCallAndUsage() throws Exception {
        String responseBody = "{"
                + "\"status\":\"completed\","
                + "\"output\":["
                + "  {\"type\":\"reasoning\",\"summary\":[]},"
                + "  {\"type\":\"message\",\"role\":\"assistant\",\"content\":["
                + "     {\"type\":\"output_text\",\"text\":\"Hel\"},"
                + "     {\"type\":\"output_text\",\"text\":\"lo\"}]},"
                + "  {\"type\":\"function_call\",\"call_id\":\"call_9\",\"name\":\"file_read\","
                + "     \"arguments\":\"{\\\"path\\\":\\\"a.txt\\\"}\"}"
                + "],"
                + "\"usage\":{\"input_tokens\":7,\"output_tokens\":3,\"total_tokens\":10}"
                + "}";

        LlmApiService.LlmResponse response = invokeResponsesParse(newService(), responseBody);
        assertEquals("Hello", response.getContent());
        assertTrue(response.hasToolCalls());
        assertEquals(1, response.getToolCalls().size());
        assertEquals("call_9", response.getToolCalls().get(0).getId());
        assertEquals("file_read", response.getToolCalls().get(0).getName());
        assertEquals("a.txt", response.getToolCalls().get(0).getArguments().get("path").getAsString());
        assertEquals(10, response.getUsage().getTotalTokens());
        assertEquals(7, response.getUsage().getPromptTokens());
        assertEquals(3, response.getUsage().getCompletionTokens());
    }

    @Test
    public void responsesParse_topLevelErrorBecomesErrorContent() throws Exception {
        LlmApiService.LlmResponse response = invokeResponsesParse(newService(),
                "{\"error\":{\"message\":\"incorrect api key\"}}");
        assertTrue(response.getContent().contains("incorrect api key"));
        assertFalse(response.hasToolCalls());
    }

    @Test
    public void responsesParse_emptyOutputNoResponseReceived() throws Exception {
        LlmApiService.LlmResponse response = invokeResponsesParse(newService(),
                "{\"status\":\"completed\",\"output\":[]}");
        assertEquals("No response received", response.getContent());
        assertFalse(response.hasToolCalls());
        assertNull(response.getUsage());
    }

    private static final class TestableLlmApiService {
        private static final okhttp3.MediaType JSON =
                okhttp3.MediaType.get("application/json; charset=utf-8");

        private final Gson gson = new Gson();
        private final String apiKey;
        private final String apiUrl;
        private final String modelName;
        private final String systemPrompt;
        private final int maxTokens;
        private final float temperature;

        private TestableLlmApiService(
                String apiKey,
                String apiUrl,
                String modelName,
                String systemPrompt,
                int maxTokens,
                float temperature
        ) {
            this.apiKey = apiKey;
            this.apiUrl = apiUrl;
            this.modelName = modelName;
            this.systemPrompt = systemPrompt;
            this.maxTokens = maxTokens;
            this.temperature = temperature;
        }

        private JsonObject buildRequestBody(java.util.List<ChatMessage> conversationHistory) {
            return buildRequestBody(conversationHistory, null);
        }

        private JsonObject buildRequestBody(java.util.List<ChatMessage> conversationHistory, JsonArray tools) {
            JsonObject requestBody = new JsonObject();
            requestBody.addProperty("model", modelName);
            requestBody.addProperty("max_tokens", maxTokens);
            requestBody.addProperty("temperature", temperature);

            JsonArray messages = new JsonArray();

            JsonObject systemMessage = new JsonObject();
            systemMessage.addProperty("role", "system");
            systemMessage.addProperty("content", systemPrompt);
            messages.add(systemMessage);

            for (ChatMessage chatMessage : conversationHistory) {
                messages.add(chatMessage.toApiMessage());
            }

            requestBody.add("messages", messages);

            if (tools != null && tools.size() > 0) {
                requestBody.add("tools", tools);
                requestBody.addProperty("tool_choice", "auto");
            }
            
            return requestBody;
        }

        private String parseResponse(String responseBody) {
            JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
            JsonArray choices = jsonResponse.getAsJsonArray("choices");
            if (choices != null && choices.size() > 0) {
                JsonObject firstChoice = choices.get(0).getAsJsonObject();
                JsonObject message = firstChoice.getAsJsonObject("message");
                if (message != null && message.has("content") && !message.get("content").isJsonNull()) {
                    return message.get("content").getAsString();
                }
            }
            return "No response received";
        }

        private LlmApiService.LlmResponse parseResponseWithTools(String responseBody) {
            JsonObject jsonResponse = gson.fromJson(responseBody, JsonObject.class);
            JsonArray choices = jsonResponse.getAsJsonArray("choices");
            
            if (choices == null || choices.size() == 0) {
                return new LlmApiService.LlmResponse("No response received", null);
            }

            JsonObject firstChoice = choices.get(0).getAsJsonObject();
            JsonObject message = firstChoice.getAsJsonObject("message");
            
            if (message == null) {
                return new LlmApiService.LlmResponse("No message in response", null);
            }

            String content = null;
            if (message.has("content") && !message.get("content").isJsonNull()) {
                content = message.get("content").getAsString();
            }

            List<LlmApiService.ToolCall> toolCalls = null;
            if (message.has("tool_calls")) {
                JsonArray toolCallsArray = message.getAsJsonArray("tool_calls");
                toolCalls = new ArrayList<>();

                for (com.google.gson.JsonElement toolCallElement : toolCallsArray) {
                    JsonObject toolCallObj = toolCallElement.getAsJsonObject();
                    String id = toolCallObj.get("id").getAsString();
                    JsonObject function = toolCallObj.getAsJsonObject("function");
                    String name = function.get("name").getAsString();
                    String argumentsStr = function.get("arguments").getAsString();
                    
                    JsonObject arguments = gson.fromJson(argumentsStr, JsonObject.class);
                    
                    toolCalls.add(new LlmApiService.ToolCall(id, name, arguments));
                }
            }

            return new LlmApiService.LlmResponse(content, toolCalls);
        }

        private okhttp3.Request buildRequest(java.util.List<ChatMessage> messages) {
            JsonObject requestBody = buildRequestBody(messages);
            String jsonBody = gson.toJson(requestBody);

            okhttp3.Request.Builder requestBuilder = new okhttp3.Request.Builder()
                    .url(apiUrl)
                    .addHeader("Content-Type", "application/json");

            if (apiKey != null && !apiKey.trim().isEmpty() && !"lm-studio".equalsIgnoreCase(apiKey.trim())) {
                requestBuilder.addHeader("Authorization", "Bearer " + apiKey);
            }

            return requestBuilder
                    .post(okhttp3.RequestBody.create(jsonBody, JSON))
                    .build();
        }

        private String buildConfigurationError() {
            if (apiKey == null || apiKey.isEmpty()) {
                return "API key not configured. Please set it in Settings.";
            }
            return null;
        }
    }
}