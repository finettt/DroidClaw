# Memory

DroidClaw gives the agent two kinds of long-lived memory, both stored in the
workspace and both viewable in the **Memory Browser** (drawer → Memory):

## Long-term memory (`.agent/MEMORY.md`)

A single Markdown file the agent maintains. Its full content is injected into
every conversation as a "Long-term Memory" section. Use it for durable facts:
user preferences, project context, hard-won conclusions.

## Lessons (`.agent/memory/lessons/`)

A per-lesson store (one JSON line per lesson) with a capture → inject →
consolidate pipeline:

1. **Capture** — after each finished chat, an LLM extraction pass (`LessonExtractor`,
   toggle: **Lesson extraction**, on by default) saves durable lessons — your
   corrections, preferences, tool patterns, why something failed. The agent can
   also save and recall lessons itself with the `save_lesson` / `list_lessons`
   tools.
2. **Inject** — fresh (unconsumed) lessons are prepended to new conversations,
   most recent first, capped at 10 lessons / ~1 KB.
3. **Consolidate** — once a day (`LessonConsolidationWorker`, toggle:
   **Lesson consolidation**, on by default) merges fresh lessons into
   `.agent/MEMORY.md` via an LLM call, marks them consumed, and prunes consumed
   lessons past their retention window so the store stays lean. A failed run
   keeps the lessons unconsumed and retries.

Privacy notes:

- Both the extraction and consolidation calls send the recent transcript or
  lesson content to your configured LLM provider — disable the toggles if you
  don't want that.
- Lessons are stored in the app-private workspace; nothing leaves the device
  except the LLM calls described above.

Related: [Self-Improvement (GUIDELINES.md)](../user/settings.md#self-improvement-guidelines-learning) is a separate mechanism that learns *how to work* (workflow guidelines), while memory learns *what was learned* (facts and corrections).
