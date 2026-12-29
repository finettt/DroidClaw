package io.finett.droidclaw.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.Shadows;

import java.util.List;
import java.util.concurrent.CountDownLatch;

import io.finett.droidclaw.model.Model;
import io.finett.droidclaw.util.SettingsManager;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Tests for {@link LlmApiService#fetchModels}: models-URL derivation from the
 * full chat endpoint, response parsing, auth headers, and error surfacing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LlmApiServiceFetchModelsTest {

    private Context context;
    private MockWebServer server;
    private LlmApiService service;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        server = new MockWebServer();
        server.start();
        service = new LlmApiService(new SettingsManager(context));
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    // ==================== buildModelsUrl ====================

    @Test
    public void buildModelsUrl_replacesChatCompletionsSegment() {
        assertEquals("https://api.openai.com/v1/models",
                LlmApiService.buildModelsUrl("https://api.openai.com/v1/chat/completions"));
    }

    @Test
    public void buildModelsUrl_stripsTrailingSlashes() {
        assertEquals("https://api.openai.com/v1/models",
                LlmApiService.buildModelsUrl("https://api.openai.com/v1/chat/completions///"));
        assertEquals("https://api.example.com/v1/models",
                LlmApiService.buildModelsUrl("https://api.example.com/v1/"));
    }

    @Test
    public void buildModelsUrl_replacesMessagesSegment() {
        assertEquals("https://api.anthropic.com/v1/models",
                LlmApiService.buildModelsUrl("https://api.anthropic.com/v1/messages"));
    }

    @Test
    public void buildModelsUrl_replacesResponsesSegment() {
        assertEquals("https://api.openai.com/v1/models",
                LlmApiService.buildModelsUrl("https://api.openai.com/v1/responses"));
    }

    @Test
    public void buildModelsUrl_appendsModelsWhenNoKnownSegment() {
        assertEquals("https://api.example.com/v1/models",
                LlmApiService.buildModelsUrl("https://api.example.com/v1"));
        assertEquals("https://api.example.com/models",
                LlmApiService.buildModelsUrl("https://api.example.com"));
    }

    @Test
    public void buildModelsUrl_isCaseInsensitiveOnSuffix() {
        assertEquals("https://api.example.com/V1/models",
                LlmApiService.buildModelsUrl("https://api.example.com/V1/Chat/Completions"));
    }

    // ==================== parseModelsResponse ====================

    @Test
    public void parseModelsResponse_openAiDataShape() {
        String body = "{\"data\": [{\"id\": \"gpt-4o\", \"owned_by\": \"openai\"},"
                + " {\"id\": \"gpt-4o-mini\"}]}";
        List<Model> models = LlmApiService.parseModelsResponse(body, "openai-completions");

        assertEquals(2, models.size());
        assertEquals("gpt-4o", models.get(0).getId());
        assertEquals("gpt-4o", models.get(0).getName());
        assertEquals("openai-completions", models.get(0).getApi());
        assertTrue(models.get(0).hasTextInput());
        assertEquals(4096, models.get(0).getContextWindow());
        assertEquals(4096, models.get(0).getMaxTokens());
        assertEquals("gpt-4o-mini", models.get(1).getId());
    }

    @Test
    public void parseModelsResponse_usesDisplayNameWhenPresent() {
        String body = "{\"data\": [{\"id\": \"claude-sonnet-4-5\","
                + " \"display_name\": \"Claude Sonnet 4.5\"}]}";
        List<Model> models = LlmApiService.parseModelsResponse(body, "anthropic");

        assertEquals(1, models.size());
        assertEquals("claude-sonnet-4-5", models.get(0).getId());
        assertEquals("Claude Sonnet 4.5", models.get(0).getName());
    }

    @Test
    public void parseModelsResponse_bareArrayAndModelsKey() {
        List<Model> fromArray = LlmApiService.parseModelsResponse(
                "[{\"id\": \"llama3\"}]", "openai-completions");
        assertEquals(1, fromArray.size());
        assertEquals("llama3", fromArray.get(0).getId());

        List<Model> fromModelsKey = LlmApiService.parseModelsResponse(
                "{\"models\": [{\"id\": \"mistral\"}]}", "openai-completions");
        assertEquals(1, fromModelsKey.size());
        assertEquals("mistral", fromModelsKey.get(0).getId());
    }

    @Test
    public void parseModelsResponse_skipsEntriesWithoutId() {
        String body = "{\"data\": [{\"owned_by\": \"x\"}, {\"id\": \"\"},"
                + " {\"id\": \"ok\"}]}";
        List<Model> models = LlmApiService.parseModelsResponse(body, "openai-completions");

        assertEquals(1, models.size());
        assertEquals("ok", models.get(0).getId());
    }

    @Test
    public void parseModelsResponse_unexpectedFormatThrows() {
        try {
            LlmApiService.parseModelsResponse("{\"unexpected\": true}", "openai-completions");
            fail("Expected an exception for an unexpected response shape");
        } catch (IllegalStateException expected) {
            // expected
        }
    }

    // ==================== extractContextLength ====================

    private static JsonObject obj(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    @Test
    public void extractContextLength_readsTopLevelFields() {
        assertEquals(131072, LlmApiService.extractContextLength(obj("{\"context_length\": 131072}")));
        assertEquals(32768, LlmApiService.extractContextLength(obj("{\"max_model_len\": 32768}")));
        assertEquals(4096, LlmApiService.extractContextLength(obj("{\"n_ctx\": 4096}")));
    }

    @Test
    public void extractContextLength_readsNestedMetaNctx() {
        assertEquals(8192, LlmApiService.extractContextLength(obj("{\"meta\": {\"n_ctx\": 8192}}")));
    }

    @Test
    public void extractContextLength_toleratesStringNumbers() {
        assertEquals(16384, LlmApiService.extractContextLength(obj("{\"context_length\": \"16384\"}")));
    }

    @Test
    public void extractContextLength_prefersFirstAvailableField() {
        assertEquals(1000, LlmApiService.extractContextLength(
                obj("{\"context_length\": 1000, \"max_model_len\": 2000, \"n_ctx\": 3000}")));
    }

    @Test
    public void extractContextLength_returnsZeroWhenAbsentOrInvalid() {
        assertEquals(0, LlmApiService.extractContextLength(obj("{\"id\": \"x\"}")));
        assertEquals(0, LlmApiService.extractContextLength(obj("{\"context_length\": 0}")));
        assertEquals(0, LlmApiService.extractContextLength(obj("{\"context_length\": -1}")));
        assertEquals(0, LlmApiService.extractContextLength(obj("{\"context_length\": \"abc\"}")));
        assertEquals(0, LlmApiService.extractContextLength(obj("{\"meta\": {}}")));
    }

    @Test
    public void parseModelsResponse_usesAdvertisedContextLength() {
        String body = "{\"data\": [{\"id\": \"qwen\", \"context_length\": 32768},"
                + " {\"id\": \"plain\"}]}";
        List<Model> models = LlmApiService.parseModelsResponse(body, "openai-completions");
        assertEquals(32768, models.get(0).getContextWindow());
        assertEquals(4096, models.get(1).getContextWindow());
    }

    @Test
    public void parseModelsResponse_llamaCppRealResponse_extractsMetaNctx() throws Exception {
        // Captured verbatim from llama-server (LFM2.5-350M, -c 8192): GET /v1/models.
        // The body carries an Ollama-style "models" array and an OpenAI-style "data"
        // array; the data entries hold meta.n_ctx, which the parser must prefer.
        String body;
        try (java.io.InputStream in = getClass().getResourceAsStream("/llamacpp-v1-models-real.json")) {
            assertNotNull("captured response missing from test classpath", in);
            body = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        List<Model> models = LlmApiService.parseModelsResponse(body, "openai-completions");
        assertEquals(1, models.size());
        assertEquals("lfm2.5-350m", models.get(0).getId());
        assertEquals(8192, models.get(0).getContextWindow());
        assertEquals(4096, models.get(0).getMaxTokens());
    }


    // ==================== fetchModels against a live server ====================

    private static final class CallbackCapture implements LlmApiService.ModelsCallback {
        final CountDownLatch latch = new CountDownLatch(1);
        volatile List<Model> models;
        volatile String error;

        @Override
        public void onSuccess(List<Model> models) {
            this.models = models;
            latch.countDown();
        }

        @Override
        public void onError(String error) {
            this.error = error;
            latch.countDown();
        }
    }

    /**
     * fetchModels delivers its callback on the main thread. Under Robolectric's
     * paused main looper, idle the looper repeatedly until the callback lands.
     */
    private void awaitCallback(CallbackCapture capture) {
        long deadline = System.currentTimeMillis() + 15_000;
        while (capture.latch.getCount() > 0 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    @Test
    public void fetchModels_openAi_sendsBearerAndDerivesModelsUrl() throws Exception {
        server.enqueue(new MockResponse().setBody(
                "{\"data\": [{\"id\": \"gpt-4o\"}, {\"id\": \"gpt-4o-mini\"}]}"));

        CallbackCapture capture = new CallbackCapture();
        service.fetchModels(server.url("/v1/chat/completions").toString(), "sk-test",
                "openai-completions", capture);
        awaitCallback(capture);

        assertNull(capture.error);
        assertNotNull(capture.models);
        assertEquals(2, capture.models.size());
        assertEquals("gpt-4o", capture.models.get(0).getId());

        RecordedRequest request = server.takeRequest();
        assertEquals("/v1/models", request.getPath());
        assertEquals("Bearer sk-test", request.getHeader("Authorization"));
    }

    @Test
    public void fetchModels_anthropic_sendsXApiKeyAndVersionHeaders() throws Exception {
        server.enqueue(new MockResponse().setBody(
                "{\"data\": [{\"id\": \"claude-sonnet-4-5\", \"display_name\": \"Claude Sonnet 4.5\"}]}"));

        CallbackCapture capture = new CallbackCapture();
        service.fetchModels(server.url("/v1/messages").toString(), "sk-ant-test",
                "anthropic", capture);
        awaitCallback(capture);

        assertNull(capture.error);
        assertEquals(1, capture.models.size());
        assertEquals("Claude Sonnet 4.5", capture.models.get(0).getName());

        RecordedRequest request = server.takeRequest();
        assertEquals("/v1/models", request.getPath());
        assertEquals("sk-ant-test", request.getHeader("x-api-key"));
        assertEquals("2023-06-01", request.getHeader("anthropic-version"));
        assertNull(request.getHeader("Authorization"));
    }

    @Test
    public void fetchModels_lmStudioKey_sendsNoAuthorizationHeader() throws Exception {
        server.enqueue(new MockResponse().setBody("{\"data\": [{\"id\": \"local-model\"}]}"));

        CallbackCapture capture = new CallbackCapture();
        service.fetchModels(server.url("/v1/chat/completions").toString(), "lm-studio",
                "openai-completions", capture);
        awaitCallback(capture);

        assertNull(capture.error);
        RecordedRequest request = server.takeRequest();
        assertNull(request.getHeader("Authorization"));
    }

    @Test
    public void fetchModels_httpError_surfacesMessage() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(401)
                .setBody("{\"error\": {\"message\": \"invalid api key\"}}"));

        CallbackCapture capture = new CallbackCapture();
        service.fetchModels(server.url("/v1/chat/completions").toString(), "bad-key",
                "openai-completions", capture);
        awaitCallback(capture);

        assertNull(capture.models);
        assertNotNull(capture.error);
        assertTrue(capture.error.contains("401"));
        assertTrue(capture.error.contains("invalid api key"));
    }

    @Test
    public void fetchModels_unparseableBody_reportsError() throws Exception {
        server.enqueue(new MockResponse().setBody("this is not json"));

        CallbackCapture capture = new CallbackCapture();
        service.fetchModels(server.url("/v1/chat/completions").toString(), "sk-test",
                "openai-completions", capture);
        awaitCallback(capture);

        assertNull(capture.models);
        assertNotNull(capture.error);
    }

    @Test
    public void fetchModels_emptyData_returnsEmptyList() throws Exception {
        server.enqueue(new MockResponse().setBody("{\"data\": []}"));

        CallbackCapture capture = new CallbackCapture();
        service.fetchModels(server.url("/v1/chat/completions").toString(), "sk-test",
                "openai-completions", capture);
        awaitCallback(capture);

        assertNull(capture.error);
        assertNotNull(capture.models);
        assertTrue(capture.models.isEmpty());
    }
}
