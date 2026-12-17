# Settings and Configuration

DroidClaw offers extensive configuration options to tailor the AI assistant to your needs. You can access these from the side menu or the settings icon in the top bar.

## LLM Providers

You can manage multiple providers to switch between different AI models.

### Adding a Provider
1. Go to **Settings > Providers**.
2. Tap the **+** button.
3. Fill in the fields:
    - **Provider Name**: any label (e.g. `DeepSeek`, `My Local Server`).
    - **Base URL**: the **full endpoint URL**. DroidClaw sends requests to this exact URL — nothing is appended. Example: `https://api.deepseek.com/v1/chat/completions`. See [Configuring Providers](providers.md) for common endpoints.
    - **API Key**: sent as `Authorization: Bearer <key>` (or `x-api-key` for the Anthropic API type).
    - **API Type**: usually **OpenAI Completions** (the default); pick **Anthropic** for Anthropic endpoints.
4. Tap **Save**.

If messages get no response, the Base URL is the usual culprit — it must be the complete endpoint, not just the host.

### Managing Models
Once a provider is added, you can select which specific models are available for use in the **Models** tab within that provider's configuration.

## Agent Behavior

Adjust how the agent interacts and processes tasks:

- **Effort**: Replaces the old "Max Iterations" number. It sets two things at once — the reasoning level sent to the API and the agent's turn budget (how many iterations the loop runs before it stops). Levels:

| Level | Turn budget (iterations) |
| --- | --- |
| Low | 8 |
| Medium | 20 |
| High | 40 |
| Very High | 80 |
| Max | No turn cap |

- **Turn budget**: the loop stops after this many iterations and reports a "Maximum iterations" message. **Max** never imposes a cap and runs without a limit.
- **API parameter**: for reasoning-capable models the effort is sent to the provider (OpenAI `reasoning_effort`, Anthropic `output_config.effort`). It is only sent when the selected model actually flags reasoning; the turn budget always applies regardless of the model.

Pick a higher level for tasks that need more planning or deeper reasoning, and a lower one to save tokens on quick questions.
- **Require Approval**: Ask for confirmation before executing tools that change state.
- **Stream Responses**: When enabled (default), LLM text is streamed live over SSE as it is generated, instead of waiting for the full answer. Disable it if a provider does not support streaming.

## Shell

The agent can run shell commands through the `execute_shell` tool. See [Agent Tools](../features/agent-tools.md) for details.

- **Shell Access**: Master toggle for the shell tool. Off by default.
- **Backend**:
    - `local` — commands run through the installed Ubuntu image via PRoot (see [Linux distro bootstrap](../features/distro.md)). This is the default; there is no plain on-device shell backend.
    - `ssh` — commands run on a remote host you configure.
- **Timeout**: How long a command may run before it is killed (default: 30 seconds).
- **Shell approval mode**:
    - `ask_all` — every command asks for your confirmation (default).
    - `auto` — an LLM judge (`CommandJudge`) reviews each command from the command string alone and either lets safe ones run silently, prompts you for risky ones, or refuses outright. Any judge error fails closed to a prompt.
    - `full_access` — commands run without prompting. Use only on trusted machines; it bypasses all per-command review.

### SSH Backend

When the backend is set to `ssh`, configure the remote connection:

- **Host** and **Port** (default 22), **User**
- **Authentication**: password or a private key file
- **Host key verification**: enabled by default. Disable it only if you know exactly why.

## Tool Approvals

- **Require Approval**: When enabled (default), the agent asks for your confirmation before running tools that can change state.
- **Per-tool overrides**: Each tool can be set to:
    - `Default` — follows the global toggle
    - `Always Approve` — runs without prompting
    - `Always Reject` — the tool is blocked entirely

## Screen Control

- **Screen Control**: Enables the screen tools (tap, swipe, type text, read the UI tree). Requires the Android accessibility service to be enabled. Off by default.
- **Trust Mode**: Skip per-action approval prompts for screen interactions.

## Calendar Access

- **Calendar access**: Enables the calendar tools (`calendar_list_calendars`, `calendar_list_events`, `calendar_create_event`, `calendar_update_event`, `calendar_delete_event`). Requires the Android `READ_CALENDAR` / `WRITE_CALENDAR` permissions, requested when you flip the switch. Off by default. See [Calendar Tools](../features/calendar.md).

## Web tools

- **Web tools**: Enables the `fetch_page` and `web_search` tools. `fetch_page` fetches a public web page and returns its readable content as Markdown or plain text (section targeting, truncation); enabled by default (opt-out), SSRF protection blocks private/loopback addresses, only http(s) URLs with allowlisted content types are fetched. `web_search` runs a query against your own SearXNG instance and returns results — it is only available once you configure a **SearXNG URL** below the toggle (empty = unavailable). Note: requests run from your device's own network. See [Agent Tools](../features/agent-tools.md).

## Self-Improvement (Guidelines Learning)

- **Self-Improvement (GUIDELINES.md)**: When enabled (default), the agent runs one extra structured LLM call after each finished conversation. It distills durable workflow lessons — your corrections, preferred formats, recurring workflows — into `.agent/GUIDELINES.md`, which is then injected into every new conversation.

Notes:

- The analysis call goes to your configured LLM provider, so the recent transcript leaves the device — disable the toggle if you don't want that.
- The file is capped at 8 KB, written atomically with a `.bak` backup, and identical output is never re-written.
- You can inspect and hand-edit the learned guidelines in the Memory Browser.

The agent also keeps a lesson store and long-term memory (`.agent/MEMORY.md`) — see [Memory](../features/memory.md).

## Cron Tasks & Heartbeat

- **Cron jobs**: Schedule prompts to run on a schedule (e.g. `every_2_hours`, `daily`). Failed runs are retried with exponential backoff (1, 2, 4, … minutes, capped at one day); the job is paused after repeated failures.
- **Heartbeat**: Periodic proactive check-ins driven by your `HEARTBEAT.md` instructions.

## Privacy & Security

- **Local Storage**: All API keys and conversation histories are stored locally on your device.
- **Network Access**: DroidClaw communicates with the LLM providers you configure — and with your SSH host, if you enable the remote shell backend.