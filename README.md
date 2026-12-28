# 🦞 DroidClaw — Mobile AI Assistant

<div align="center">
	<img src="assets/icon.svg" width="200" height="200" />
	<div>
		<h4>
			<strong>
			Your agent needs to be yours.
			</strong>
		</h4>
	</div>
	<a href="https://github.com/finettt/DroidClaw/actions/workflows/android.yml?branch=main"><img src="https://img.shields.io/github/actions/workflow/status/finettt/DroidClaw/android.yml?branch=main&style=for-the-badge" alt="CI status"></a>
	<a href="https://github.com/finettt/DroidClaw/releases"><img src="https://img.shields.io/github/v/release/finettt/DroidClaw?include_prereleases&style=for-the-badge" alt="GitHub release"></a>
	<p>
		<a href="README.ru.md" style="font-size: 1.1em;">🇷🇺 Русский</a>
	</p>
</div>

**DroidClaw** is a personal AI assistant that runs on your phone **without root**, as a native Android/Java app. You don't need to download enormous Node.js builds.

DroidClaw is designed to be more than just an assistant; it is designed to be a work partner.

You can connect any provider/model to the app. It supports both the OpenAI and Anthropic APIs, so you can easily start working with your favorite model. We support: OpenAI, Anthropic, OpenRouter, Moonshot, Fireworks, Llama.cpp, vLLM, **and much more!**

# News

- **On-device Linux is now fully offline-capable.** The PRoot runtime (5.1.107.104, aarch64 and x86_64) is vendored in the repo under `vendor/proot/` and SHA-256 verified at build time. Builds no longer depend on Termux mirror retention — every fresh clone just works. See `THIRD_PARTY_PROOT.md` and the fetch script for details.
- **Real Ubuntu, no root, no huge downloads.** DroidClaw installs a pinned Ubuntu 24.04.5 base image on your device and runs `execute_shell` inside it through PRoot. You get `apt` and `pip` right on the phone, with a configurable disk limit. See [Linux distro bootstrap](docs/features/distro.md).
- **Much smaller APK.** The embedded Chaquopy Python runtime is gone — Python now ships with the Linux distro image instead. The whole Linux-stack series shrank the APK by ~40 MiB (debug −39.6 MiB, release −40.2 MiB), with a single `execute_shell` tool replacing the old embedded `execute_python`.

# Story

It all starts with an idea. For me, that idea came from wanting to make money. A friend and I wanted to create an all-in-one service with LLMs and image generation models. The biggest advantage of our product was its low price and *file operations*—the agent could create basic text files for you. It could have been a real breakthrough in the agent era. But, due to certain circumstances, the project was closed. About 4 months later, OpenClaw was released. DroidClaw doesn't claim to be an OpenClaw competitor; it is just an educational project.

# Installation

You can download the latest stable version from the [releases page](https://github.com/finettt/DroidClaw/releases/latest) or you can clone and build it manually (see the developer guide).

# Setup (TL;DR)

Go through the onboarding screen, and you are ready to go! If you want to set up things in more detail, see [settings docs](docs/user/settings.md).

# Demo

<table align="center">
<tr align="center">
<th><p align="center">Chat</p></th>
<th><p align="center">Shell in Linux</p></th>
</tr>
<tr>
<td align="center"><p align="center"><img src="assets/gifs/doc_2026-12-27_chat.gif" width="240"></p></td>
<td align="center"><p align="center"><img src="assets/gifs/doc_2026-12-27_shell.gif" width="240"></p></td>
</tr>
<tr>
<td align="center">Streaming answers with live tool-call bubbles</td>
<td align="center">Run commands in a real Ubuntu image via PRoot</td>
</tr>
<tr align="center">
<th><p align="center">Workflows</p></th>
<th><p align="center">Files</p></th>
</tr>
<tr>
<td align="center"><p align="center"><img src="assets/gifs/doc_2026-12-27_workflow.gif" width="240"></p></td>
<td align="center"><p align="center"><img src="assets/gifs/doc_2026-12-27_files.gif" width="240"></p></td>
</tr>
<tr>
<td align="center">Multi-agent pipelines you review before they run</td>
<td align="center">Browse the workspace with syntax highlighting</td>
</tr>
</table>

# Highlights

- **On-device Linux:** A pinned Ubuntu image (PRoot, no root) gives the agent a real shell with `apt` and `pip`. See [Linux distro bootstrap](docs/features/distro.md).
- **Sandboxed environment:** The agent works in its own filesystem and can't touch your data.
- **Shell, on-device or remote:** The agent runs shell commands in the on-device Linux image, or on a remote host over the SSH backend.
- **Device control:** The agent can list and open apps and operate the screen — tap, swipe, type, and read the UI tree. See [agent tools](docs/features/agent-tools.md).
- **Calendar integration:** The agent reads and manages your device calendar — list calendars and events, create, update, and delete events. See [calendar](docs/features/calendar.md).
- **Workflows:** Fan one request out into several focused subagents from a reviewed JSON file — with scoped tools and content-bound approval. Templates included. See [workflows](docs/features/workflows.md).
- **Onboarding:** Users can configure the app for its first run with just a couple of questions.

# Docs

All documentation is stored in the [docs](docs/) directory.

# FAQ

- Why should **I**, as a user, use your app?
> If you want to try the OpenClaw experience but don't have the hardware (even a Raspberry Pi), you can turn your phone into an agent.

- If I find a **bug**, where can I report it?
> You can create an issue and I'll work on it.

- What do I need as a developer to start working on a feature?
> I recommend using Nix, because it is the simplest way to start developing. Alternatively, you can set up Java 21 and Python 3.11.
