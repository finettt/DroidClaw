---
name: web_search
description: Search the web for information. Use when you need to find current information, research topics, or fetch web content.
---

# Web Search Skill

This skill enables you to search the web for information using the built-in `web_search` tool.

## When to Use This Skill

Use this skill when:
- You need current or up-to-date information
- Researching a topic that requires web lookup
- Fetching documentation or technical references
- Finding news or recent events
- Looking up APIs, libraries, or frameworks

## Capabilities

- Search the web via the `web_search` tool
- Extract and parse search results
- Fetch pages via the `fetch_page` tool to gather detailed information
- Summarize findings for the user

## Available Tools

### `web_search`

The built-in tool for web searches.

Parameters:
- `query` (required): the search query
- `max_results` (optional): number of results to return (default 10, hard cap 30)

Returns result titles, URLs, and snippets from the user's SearXNG instance.

### `fetch_page`

Fetches a specific page (by URL) and returns its readable content as Markdown
or text, with section targeting and truncation.

## Configuration

The SearXNG instance URL is configured in Agent Settings (**SearXNG URL**).
With an empty URL the `web_search` tool is unavailable — in that case fall back
to `fetch_page` for known URLs.

## Guidelines

1. Always use the `web_search` tool for web searches
2. Cite sources by including URLs in your responses
3. For complex research, break down the query into multiple searches
4. Be mindful of rate limiting and respectful of web resources
5. Always verify information from multiple sources when possible

## Example Usage

**User:** "What is the current weather in Tokyo?"

**Your approach:**
1. Use `web_search` with query "current weather Tokyo"
2. Present the top result to the user with its URL

**User:** "Find recent news about AI"

**Your approach:**
1. Use `web_search` with query "recent AI news"
2. Extract relevant headlines and summaries
3. Present findings to user

## Limitations

- Results depend on the user's SearXNG instance (unavailable if no URL is configured)
- Rate limits on the SearXNG instance
- Some sites may block automated access
- `fetch_page` does not execute JavaScript (static content only)
