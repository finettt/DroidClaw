# Настройки и конфигурация

DroidClaw предлагает обширные настройки, чтобы настроить ИИ-ассистента под вас. Открыть их можно из бокового меню или из иконки настроек в верхней панели.

## Провайдеры LLM

Вы можете управлять несколькими провайдерами для переключения между разными ИИ-моделями.

### Добавление провайдера
1. Перейдите в **Настройки > Провайдеры**.
2. Нажмите кнопку **+**.
3. Заполните поля:
    - **Provider Name**: любая метка (например, `DeepSeek`, `My Local Server`).
    - **Base URL**: **полный URL эндпоинта**. DroidClaw отправляет запросы по этому точному URL — ничего не добавляется автоматически. Пример: `https://api.deepseek.com/v1/chat/completions`. Типичные эндпоинты — см. [Настройка провайдеров](providers.ru.md).
    - **API Key**: отправляется как `Authorization: Bearer <key>` (или `x-api-key` для типа API Anthropic).
    - **API Type**: обычно **OpenAI Completions** (по умолчанию); выберите **Anthropic** для эндпоинтов Anthropic.
4. Нажмите **Save**.

Если сообщения остаются без ответа, обычно проблема в Base URL — это должен быть полный эндпоинт, а не только хост.

### Управление моделями
Once a provider is added, you can select which specific models are available for use in the **Models** tab within that provider's configuration.

## Поведение агента

Настройте, как агент взаимодействует и обрабатывает задачи:

- **Effort**: Заменяет старое число "Max Iterations". Задаёт две вещи сразу — уровень рассуждений, отправляемый в API, и лимит ходов агента (сколько итераций проходит цикл перед остановкой). Уровни:

| Уровень | Лимит ходов (итерации) |
| --- | --- |
| Low | 8 |
| Medium | 20 |
| High | 40 |
| Very High | 80 |
| Max | Без лимита |

- **Лимит ходов**: цикл останавливается после этого числа итераций и выводит сообщение "Maximum iterations". **Max** никогда не устанавливает лимит и работает без ограничений.
- **Параметр API**: для моделей, поддерживающих рассуждения, усилие отправляется провайдеру (OpenAI `reasoning_effort`, Anthropic `output_config.effort`). Оно отправляется только если выбранная модель действительно поддерживает рассуждения; лимит ходов применяется всегда, независимо от модели.

Выберите более высокий уровень для задач, требующих больше рассуждений или планирования, и более низкий, чтобы сэкономить токены на простых вопросах.

- **Require Approval**: Ask for confirmation before executing tools that can change state.
- **Stream Responses**: When enabled (default), LLM text is streamed live over SSE as it is generated, instead of waiting for the full answer. Disable it if a provider does not support streaming.

## Shell

The agent can run shell commands through the `execute_shell` tool. See [Agent Tools](../features/agent-tools.md) for details.

- **Shell Access**: Master toggle for the shell tool. Off by default.
- **Backend**:
    - `local` — команды запускаются через установленный образ Ubuntu через PRoot (см. [Установка окружения Linux](../features/distro.ru.md)). Это значение по умолчанию; обычного shell-бэкенда устройства нет.
    - `ssh` — commands run on a remote host you configure.
- **Timeout**: How long a command may run before it is killed (default: 30 seconds).
- **Режим одобрения shell**:
    - `ask_all` — каждая команда запрашивает подтверждение (по умолчанию).
    - `auto` — LLM-судья (`CommandJudge`) оценивает каждую команду только по строке команды и либо прогоняет безопасные без вопроса, либо спрашивает вас о рискованных, либо отказывает. Любая ошибка судьи приводит к вопросу (fail closed).
    - `full_access` — команды выполняются без вопросов. Используйте только на доверенных устройствах; этот режим полностью обходит покомандный контроль.

### Backend SSH

When the backend is set to `ssh`, configure the remote connection:

- **Host** and **Port** (default 22), **User**
- **Authentication**: password or a private key file
- **Host key verification**: enabled by default. Disable it only if you know exactly why.

## Одобрение инструментов

- **Require Approval**: When enabled (default), the agent asks for your confirmation before running tools that can change state.
- **Per-tool overrides**: Each tool can be set to:
    - `Default` — follows the global toggle
    - `Always Approve` — runs without prompting
    - `Always Reject` — the tool is blocked entirely

## Управление экраном

- **Screen Control**: Enables the screen tools (tap, swipe, type text, read the UI tree). Requires the Android accessibility service to be enabled. Off by default.
- **Trust Mode**: Skip per-action approval prompts for screen interactions.

## Доступ к календарю

- **Calendar access**: Enables the calendar tools (`calendar_list_calendars`, `calendar_list_events`, `calendar_create_event`, `calendar_update_event`, `calendar_delete_event`). Requires the Android `READ_CALENDAR` / `WRITE_CALENDAR` permissions, requested when you flip the switch. Off by default. See [Calendar Tools](../features/calendar.md).

## Веб-инструменты

- **Web tools**: Enables the `fetch_page` and `web_search` tools. `fetch_page` fetches a public web page and returns its readable content as Markdown or plain text (section targeting, truncation); enabled by default (opt-out), SSRF protection blocks private/loopback addresses, only http(s) URLs with allowlisted content types are fetched. `web_search` runs a query against your own SearXNG instance and returns results — it is only available once you configure a **SearXNG URL** below the toggle (empty = unavailable). Note: requests run from your device's own network. See [Agent Tools](../features/agent-tools.md).

## Самоулучшение (обучение GUIDELINES.md)

- **Self-Improvement (GUIDELINES.md)**: When enabled (default), the agent runs one extra structured LLM call after each finished conversation. It distills durable workflow lessons — your corrections, preferred formats, recurring workflows — into `.agent/GUIDELINES.md`, which is then injected into every new conversation.

Примечания:

- The analysis call goes to your configured LLM provider, so the recent transcript leaves the device — disable the toggle if you don't want that.
- The file is capped at 8 KB, written atomically with a `.bak` backup, and identical output is never re-written.
- You can inspect and hand-edit the learned guidelines in the Memory Browser.

Агент также ведёт хранилище уроков и долговременную память (`.agent/MEMORY.md`) — см. [Память](../features/memory.md).

## Задачи по расписанию (Cron) и Heartbeat

- **Cron jobs**: Schedule prompts to run on a schedule (e.g. `every_2_hours`, `daily`). Failed runs are retried with exponential backoff (1, 2, 4, … minutes, capped at one day); the job is paused after repeated failures.
- **Heartbeat**: Periodic proactive check-ins driven by your `HEARTBEAT.md` instructions.

## Конфиденциальность и безопасность

- **Local Storage**: All API keys and conversation histories are stored locally on your device.
- **Network Access**: DroidClaw communicates with the LLM providers you configure — and with your SSH host, if you enable the remote shell backend.
