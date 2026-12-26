# CYBERNEXUS

**A futuristic Android cybersecurity command centre**

Created by **Jafar Muhammad Lawal**.

CYBERNEXUS is a native Android application built with Java. The initial milestone establishes the Android project and an animated command-centre interface.

## Planned modules

- **COMMAND** — security overview and system status
- **NEXUS AI** — AI cybersecurity assistant
- **NETWORK** — network visibility and diagnostics
- **THREAT INTEL** — threat intelligence workspace
- **ACADEMY** — cybersecurity learning hub

## Project structure

- `app/` — Android application
- `app/src/main/java/` — Java source
- `app/src/main/res/` — Android resources

## Build

Open this repository in Android Studio and let Gradle sync. Use JDK 17 and Android SDK 35.

> Network scanning and threat-intelligence integrations will be added as explicit, permission-based features. The current milestone is a UI and project foundation; it does not claim to perform live security scans.


## NEXUS AI backend

The Android NEXUS AI chat client connects to a Cloudflare Worker. The Worker keeps the Groq API key server-side; never place the Groq key in Android source code or the APK.

### Deploy the Worker

1. Install Wrangler and authenticate with Cloudflare:
   `npm install -g wrangler`
   `wrangler login`
2. From the repository root, add the Groq key as a Worker secret:
   `wrangler secret put GROQ_API_KEY`
3. Deploy:
   `wrangler deploy`
4. In CYBERNEXUS, open **NEXUS AI → CONFIGURE CLOUD CONNECTION** and save the HTTPS Worker URL printed by Wrangler.

The Worker exposes `GET /health` and `POST /chat`. It uses the Groq Chat Completions API and defaults to `openai/gpt-oss-20b`; set `GROQ_MODEL` in `wrangler.toml` to change the model.

The Worker is not deployed automatically by the Android APK workflow. Deploy it separately, and keep `GROQ_API_KEY` as a Cloudflare secret.
