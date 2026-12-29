# Configuring Providers

A provider is a connection to an LLM service: a **name**, the **full endpoint URL**, an **API key**, and an **API type**. Each provider holds the models you want to use from that service.

## The Base URL is the full endpoint

DroidClaw sends requests to the **exact URL** you enter in the **Base URL** field. Nothing is appended — no `/v1`, no `/chat/completions`, no `/messages` path is added for you. This gives you full control over the endpoint, but it means you must copy the complete endpoint from your provider's API documentation.

Example: a provider whose docs say "send requests to `https://api.example.com/v1/chat/completions`" needs exactly that string as the Base URL.

If the URL points at the wrong path, requests will fail with HTTP 4xx errors (commonly 404) and the assistant will appear not to respond. When in doubt, check the request line in logcat:

```
D/LlmApiService: sendMessageWithTools: HTTP POST <url>
```

If the logged URL is not what the provider expects, fix the Base URL.

### Common endpoints (API type: OpenAI Completions)

| Provider | Base URL |
| --- | --- |
| OpenAI | `https://api.openai.com/v1/chat/completions` |
| DeepSeek | `https://api.deepseek.com/v1/chat/completions` |
| OpenRouter | `https://openrouter.ai/api/v1/chat/completions` |
| Local OpenAI-compatible server (llama.cpp, vLLM, LM Studio, Ollama) | `http://<host>:<port>/v1/chat/completions` |

### Common endpoints (API type: Anthropic)

| Provider | Base URL |
| --- | --- |
| Anthropic | `https://api.anthropic.com/v1/messages` |

## API types

The **API type** dropdown selects the request format DroidClaw speaks:

- **OpenAI Completions** — the OpenAI Chat Completions format. Works with OpenAI itself and virtually every OpenAI-compatible service (DeepSeek, OpenRouter, local servers, etc.). This is the default.
- **Anthropic** — the Anthropic Messages format (`x-api-key` and `anthropic-version` headers). Use for Anthropic endpoints.
- **OpenAI Responses** and **Google** — selectable in the UI but not implemented in the runtime yet; requests with these types are sent in the OpenAI Completions format.

Per-model API type: a model can override the provider-level API type — see [Adding models](#adding-models).

## Adding a provider

1. Go to **Settings > Providers**.
2. Tap **+**.
3. Enter:
    - **Provider Name** — any label you like (e.g. `DeepSeek`).
    - **Base URL** — the full endpoint URL, see above.
    - **API Key** — sent as `Authorization: Bearer <key>` (or `x-api-key` for Anthropic type).
    - **API Type** — usually leave **OpenAI Completions**.
4. Tap **Save**.

The same fields appear during onboarding on first launch, where DroidClaw also fetches the provider's model list so you can pick the default model.

## Adding models

1. Open the provider and tap **+** in the **Models** section.
2. Enter the **Model ID** exactly as the provider expects it (e.g. `deepseek-chat`, `gpt-4o-mini`), plus an optional display name and context window size.
3. Save, then pick the model as the agent default in **Agent Settings > Default Model**.

## Troubleshooting "not responding"

- **Check the URL.** It must be the full endpoint, not just the base host. `https://api.deepseek.com` alone will not work; use `https://api.deepseek.com/v1/chat/completions`.
- **Check the model ID.** A typo produces API errors like "model not found".
- **Check the API type.** Anthropic endpoints need the **Anthropic** type; everything else almost always uses **OpenAI Completions**.
- **Look at logcat.** `D/LlmApiService` logs the HTTP method, URL, and model for every request, and API errors are surfaced with the HTTP status.
