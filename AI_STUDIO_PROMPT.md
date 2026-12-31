# Corbel: build prompt

Build "Corbel", a native Android app (Kotlin, Jetpack Compose, Material 3). Corbel is an AI software engineer workspace, not a generic chat app.

## AI providers: bring your own key, no lock-in
- The app is not tied to any single AI. The user picks a provider and enters their own API key.
- Providers: Anthropic, OpenAI, Google Gemini, and "OpenAI-compatible" (custom base URL, for OpenRouter, local servers and others).
- One `AiProvider` interface (test connection, list models, stream chat, tool calls) with a separate adapter per protocol. The rest of the app never depends on a specific provider.
- Load model lists from each provider's API; allow typing a model ID by hand. Hardcode no model IDs.
- Keep each provider's message format intact inside its adapter (including opaque blocks that must be sent back during tool use).
- Never hardcode any API key. Do not add Firebase AI or any built-in Google key for the app's AI.
- Handle auth errors, rate limits, overload, unsupported region, token limit, cancel and no network with clear messages.

## GitHub
- The user pastes a fine-grained personal access token limited to chosen repositories (Contents: read and write).
- List repositories and branches, import a repository into a project, show changed files with diffs, commit and push, pull.
- Use the GitHub REST API. An empty repository needs a first file through the Contents API before the Git Data API works.
- Never push or overwrite without the user's confirmation. Detect remote changes and never force push.

## Security
- Encrypt API keys and the GitHub token with an Android Keystore AES-GCM key; store only ciphertext in DataStore.
- Never log secrets, never commit them, allowBackup=false, HTTPS only (plain HTTP only for a local address the user explicitly allows).

## Screens
1. Home: recent projects with status, New Project.
2. Projects and New Project (name, description, language, framework, optional GitHub repo).
3. AI Workspace: streaming chat beside the project's files; switch quickly between Chat, Files and Editor.
4. File explorer: create, rename, delete, search, folders.
5. Code editor: monospace, line numbers, syntax highlighting, undo, save.
6. History: every applied change with diff and revert.
7. Build Console and Preview: honest "not available yet" states. Never fake builds, logs or APKs.
8. Providers and API keys, GitHub, Settings.

## AI file tools
list_files, read_file, search, write_file, edit_file, delete_file. Tool loop with at most 15 iterations. Writes appear as a diff and apply only after approval; deletes always need confirmation.

## Look
- A precise, calm developer tool. Dark theme first, light theme too.
- Colors (dark): background #0E1116, surface #161B22, border #262D36, text #E6EDF3, muted #8B949E, accent amber #F2A93B.
- Flat surfaces, thin borders, 10dp corners, dense but readable lists, subtle 150-200ms motion.
- Persian (RTL) and English UI; code and paths always LTR.
- No purple gradients, sparkle icons or glowing cards.

## Logo
The mark is a corbel (a stepped architectural support) with an amber code cursor. Use it as the adaptive launcher icon (background #0E1116) and in the app header. Foreground vector drawable:

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#E6EDF3" android:pathData="M30,31h48v12H30z M30,43h12v34H30z M42,48h24v11H42z M42,64h12v13H42z"/>
    <path android:fillColor="#F2A93B" android:pathData="M66,66h12v11H66z"/>
</vector>
```

## Architecture
Single module, single activity, MVVM with use cases and repositories, Coroutines and Flow, Room, DataStore, OkHttp, kotlinx.serialization. Packages: core, data/{db,files,ai,github,repository}, domain, feature/<screen>. minSdk 26. Project files live in private storage; reject any path outside the project root. Define a `BuildRunner` interface with no implementation yet.

## Order of work
Keep the app compiling after each step: security and providers, chat, projects, files and editor, AI tools and diff, history, GitHub. Real working code only; add unit tests for path safety, stream parsing and the tool loop.
