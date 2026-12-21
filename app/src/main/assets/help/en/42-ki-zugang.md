# AI access (Claude, ChatGPT & co.)
With [AI access](action:ai) you connect your Pi to an AI assistant. Then you can simply ask in the chat:
- "How is my Pi doing?"
- "Why is the storage so full?"
- "Which Docker container is causing trouble?"
- "What is in the Pi-hole logs?"

The AI can **only look** at the Pi – it cannot install, delete or restart anything.

## How it works
PiCommand installs a small service on the Pi, a so-called MCP server. MCP (Model Context Protocol) is an open standard understood by many AI programs. The service offers the AI tools: status, health check, services, logs, Docker, storage, network, processes and updates.

## Setup
1. In [AI access](action:ai) tap **Set up AI access**
2. Choose how the AI reaches the Pi:
   - **From the internet (Tailscale Funnel)** – needed for Claude and ChatGPT because they call the Pi from their own servers. [Tailscale](action:tailscale) must be set up on the Pi. The first time Tailscale shows a link to allow "Funnel" once.
   - **Home network only** – for local AI, Gemini CLI and coding tools in the same network. The Pi is then not reachable from the internet.
3. Then tap the button of your AI. It shows step by step where to enter the address, with a copy button.

## Which AI works?
- **Claude** – browser, desktop and phone app (custom connector)
- **ChatGPT** – according to OpenAI currently only with Business, Enterprise or Edu in the browser
- **Gemini** – via the Gemini CLI on the PC; the Gemini app itself cannot add own servers
- **Local AI** – LM Studio or Open WebUI, everything stays at home. The model must support tools (tool calling).
- **Coding tools** – Claude Code, Cursor, VS Code

## Security
- The address contains a **secret key**. Treat it like a password and do not share it.
- **New key** makes the old address invalid immediately.
- **Switch off** stops access immediately, **Remove** deletes everything from the Pi.
- Under "What the AI queried recently" you see every query with its time.
- The service runs with your user's rights, not as root.

Note: what the AI queries (e.g. logs) is sent to the AI provider. If you don't want that, use a local AI in your home network.
