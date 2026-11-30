---
name: web_fetch
description: Fetch web pages and convert HTML to clean Markdown. Use when you need to read article content, documentation, or any web page as structured text.
---

# Web Fetch Skill

This skill lets you fetch web pages and read them as clean Markdown. It covers
the built-in `fetch_page` tool plus a Python helper script for deeper processing.

## When to Use This Skill

- You need to read the content of a web page or article
- Fetching documentation or technical references for analysis
- Extracting readable text from a URL for summarizing or processing

## Available Tools

### `fetch_page` (preferred)

Fetches a public URL and returns its readable content as Markdown or text,
with section targeting and truncation. No extra setup needed.

### Python helper: `html_to_markdown.py`

A standalone script at `.agent/skills/web_fetch/html_to_markdown.py` that fetches
HTML and converts it to Markdown (BeautifulSoup4). Run it with the distro
Python through `execute_shell`:

```bash
python3 .agent/skills/web_fetch/html_to_markdown.py "https://example.com"
```

Install the dependency once if missing: `pip install beautifulsoup4`.

## Guidelines

1. Always provide the full URL including `https://`
2. The script automatically strips scripts, styles, nav, footer, and aside elements
3. For JavaScript-heavy sites, only static HTML is fetched
4. Respect rate limits and do not hammer the same server repeatedly
5. If a site blocks requests, try adding a custom User-Agent header
6. For paywalled content, the script will only receive what the server returns

## Example Usage

**User:** "Fetch https://news.ycombinator.com and summarize the top stories"

**Your approach:**
1. Use `fetch_page` with the URL
2. Parse the resulting Markdown
3. Summarize the top stories

**User:** "Convert this documentation page to Markdown: https://docs.python.org/3/tutorial/"

**Your approach:**
1. Run the `html_to_markdown.py` script with the URL (or use `fetch_page`)
2. Present the Markdown to the user

## Limitations

- No JavaScript execution (static content only)
- Some sites may block automated access
