# Zolt

Zolt is a native Android hybrid-AI workspace built with Kotlin and Jetpack Compose. It combines optional on-device AI, online model providers, chat sessions, document retrieval, permission-controlled tools, Agent Teams, a local project workspace, and optional GitHub integration.

> **Current app version:** 0.3.0 (versionCode 3)  
> **Latest source update:** `799c503271b77356b3d058ada664461f59aad220` adds phase-specific local-model loader diagnostics and a copyable full stack trace.  
> **Verification:** Unit tests passed for this commit; the Android APK build and other checks were still running when this README was updated. The previously successful APK belongs to an earlier commit and does not contain this diagnostic update.  
> **Release status:** This remains a debug/testing build. It has not yet been installed and validated on a physical Android device, and the review-fixes pull request has not been merged.

## Download the latest testing APK

The loader-diagnostics APK will be available as a GitHub Actions artifact after its build succeeds:

1. Open the [latest Android APK workflow](https://github.com/Maxtos-tech/Zolt/actions/runs/51808213423) for the loader-diagnostics update. Wait for it to complete successfully before downloading its artifact.
2. Scroll to **Artifacts**.
3. Download **zolt-debug-apk** and extract the APK from the downloaded ZIP.

[Open the latest APK workflow](https://github.com/Maxtos-tech/Zolt/actions/runs/51808213423) · [Open all repository Actions runs](https://github.com/Maxtos-tech/Zolt/actions)

The artifact is a debug APK, not a production-signed release. The automatic **latest** release publishing job was skipped for this pull-request build; therefore, do not rely on a `/releases/tag/latest` download link for this version. Android may ask you to allow installation from the browser or file manager.

## Platform and build

- Native Android application, Kotlin + Jetpack Compose
- Application module: `:app`
- Minimum Android version: Android 8.0 (API 26)
- Target SDK: 35
- Java toolchain: 17
- App version: `0.3.0` (`versionCode 3`)
- Local persistence: Room database and app-private storage
- CI: GitHub Actions for unit tests, debug APK build, Dependency Review, and CodeQL

## Current capabilities

### Chat and session history

- Create separate chats, restore saved conversations, open chat history, and delete individual sessions.
- Conversation/session IDs are persisted locally so messages are associated with the correct chat.
- Local AI conversation context is reset and reseeded when switching sessions to prevent one chat's context leaking into another.
- The chat UI supports light and dark system themes.

### Online AI

- Connect supported online model providers using the provider settings in the app.
- Remote provider endpoints must use HTTPS.
- API credentials are not included in prompts or project files.
- Provider requests and responses are size-bounded, and redirects are disabled to prevent credentials being forwarded to another host.
- Online provider availability, pricing, rate limits, and model capabilities depend on the provider.

### Offline local AI

Zolt includes an on-device LiteRT-LM runtime. Import a `.litertlm` model from Android's file picker in **Local AI**, load it, then enable **Offline local AI** in the chat screen. After the model is imported, inference can run without an online provider API key or network connection. Only one local model is loaded at a time.

A compact starting model is [Gemma 3 1B IT (LiteRT-LM)](https://huggingface.co/litert-community/Gemma3-1B-IT). Sign in to Hugging Face and accept the model licence where required before downloading. Choose a compatible `.litertlm` model file, not a `.task` or GGUF file. Performance depends on device memory, storage, thermals, and model size; a 1B model is a starting point, not a speed guarantee.

**Format limitation:** this runtime supports LiteRT-LM `.litertlm` models. GGUF/llama.cpp support is not included.

Local tool calling is model-dependent. Zolt registers its built-in calculator and text tools with the local runtime, but a model must support the required function/tool-calling format and the plugin must be enabled and approved. Do not assume every local model, including Gemma 3 1B, supports these tool calls.  

**Loader diagnostics:** When model loading fails, the Local AI dialog reports the failing stage (file validation, cache preparation, previous-model cleanup, LiteRT-LM engine construction, native initialization, or conversation/tool setup), the exception and cause chain, model path/size/readability, Android API, CPU ABI, and backend. The complete Kotlin stack trace is selectable and can be copied with **Copy full diagnostic report**. This helps isolate the failure; it does not guarantee every model is compatible.

### Skills

- Import supported GitHub `SKILL.md` files in **Skills** and explicitly enable the skills you want.
- Skill content is treated as bounded, untrusted task guidance, not executable code.
- ZIP imports enforce archive, entry-count, per-entry, and expanded-size limits.
- Shell scripts, APKs, binaries, and arbitrary code from skill packages are not executed.

### Plugins and built-in tools

- Enable plugins in **Plugins** and approve actions before use.
- The current built-in tools include calculator and text operations.
- Agent tool requests require the relevant plugin to be enabled and user approval for each invocation.
- Downloaded scripts, APKs, shell commands, and arbitrary JVM code are not executed.
- Plugins run within the app process; they are not isolated in separate operating-system sandboxes. Arbitrary third-party executable plugins are not supported.

### Agent Teams

Agent Teams uses a manager to create specialist assignments and coordinates Researcher, Planner, Builder, Security, and Tester roles. Runs, tasks, dependencies, messages, approval decisions, and audit events are persisted locally.

- Dependency-aware task scheduling; independent ready tasks can run concurrently (up to three).
- Per-agent progress, attempts, output, and error visibility.
- Pause at scheduling/retry checkpoints, resume, cancel, and reassign queued tasks.
- Configurable agent model and permitted built-in tools, with retries for selected transient failures.
- Tool requests are restricted to the trusted global provider configuration and the built-in allow-listed tools; agent-specific endpoint overrides are not used.
- Tool execution requires plugin enablement and explicit user approval.

Agent Teams is model-mediated orchestration, not separate operating-system processes or autonomous background workers. In this release it requires a compatible online provider. Pause does not forcibly interrupt an in-flight provider request. A force-stop does not automatically resume an in-flight network request; saved run state remains inspectable.

### Documents and retrieval

Import PDF, DOCX, TXT, Markdown, CSV, JSON, XML, HTML, or RTF files in **Documents**. Zolt extracts text, splits it into chunks, indexes it in the local Room database, and adds relevant excerpts to chat context.

- Imports and extraction are bounded to reduce memory and decompression risks.
- DOCX archive entries and expanded content are capped.
- PDF extraction is limited to 500 pages and 1 million characters.
- Scanned/image-only PDFs are not OCR'd; password-protected PDFs are not supported.
- Failed imports clean up partial document records and chunks.
- Document search can retrieve matching chunks across older as well as recent documents.

### Builder and local project workspace

**Builder** provides a GPT Engineer-inspired software-planning and code-generation workflow. It can help clarify requirements, outline architecture and files, generate source snippets, and provide setup and verification steps. Generated code is returned in chat for review; this does not mean Zolt automatically builds or executes generated projects.

**Project Workspace • Local** stores projects in Zolt's app-private storage. The current workspace supports project creation, file listing, bounded UTF-8 text files, reviewed saves, and undo/backup for edits and newly created files. It does not execute project code or provide a hardened build sandbox.

### GitHub integration

Users can optionally connect their own GitHub account using a fine-grained personal access token.

- Token storage uses Android Keystore encryption.
- Browse accessible repositories and import supported text/source files into a local project.
- Review a confirmation before pushing a commit to the selected branch.
- Trigger existing workflows that support `workflow_dispatch`, then inspect run status, jobs, and bounded logs.
- Credential/configuration files and likely secret content are screened from import, Builder context, export, and push.
- API responses, repository transfers, project transfers, and decompressed job logs are size-bounded.
- GitHub is optional; Zolt does not route a user's project through the Maxtos-tech/Zolt repository.

The integration focuses on text/source projects. Binary assets, Git LFS, submodules, and automatic build-error repair are not supported. A selected workflow runs under that repository's own code, permissions, and configured secrets.

## Security hardening

The current `review-fixes` branch includes additional safeguards:

- Remote AI endpoints require HTTPS; cleartext is restricted to exact local development hosts.
- Provider and GitHub API redirects are disabled to prevent credential forwarding.
- Agent Teams uses a trusted global provider endpoint rather than per-agent arbitrary endpoints.
- Provider payloads, API responses, repository imports/exports, document extraction, ZIP expansion, and job logs have size limits.
- Workspace path and content checks block common Firebase/service-account/signing files and detect common secret patterns.
- Android network security denies cleartext by default except for explicitly allowed local development hosts.
- The Gradle distribution used by CI is checksum-verified.

See [SECURITY.md](SECURITY.md) for reporting guidance and security policy.

## Verification status and known limitations

**Previously passed on commit `d444a85e113dd22789011511b25709ded1cb0382`:**
- Android unit tests
- Debug APK build and artifact upload
- Dependency Review
- CodeQL analysis
- Security workflow unit tests

Those earlier results are [Android APK run #51797004248](https://github.com/Maxtos-tech/Zolt/actions/runs/51797004248) and [Security run #51797004217](https://github.com/Maxtos-tech/Zolt/actions/runs/51797004217). They predate the loader-diagnostics update.

**Latest loader-diagnostics commit:** `799c503271b77356b3d058ada664461f59aad220`. Its unit-test check passed; the APK build and remaining checks were in progress at the time of this README update. Follow [workflow run #51808213423](https://github.com/Maxtos-tech/Zolt/actions/runs/51808213423) for the new APK artifact and final result.

**Still required or not yet certified:**
- Install and test the APK on physical Android devices, including the target 6 GB RAM device.
- Exercise online providers, local model loading, chat history/session separation/deletion, skills, plugins, and Agent Teams end to end on-device.
- Add deeper Agent Teams engine tests for DAG execution, retries, cancellation, pause/resume, approvals, and persistence.
- Room chat/document data is app-private but is not encrypted at the database level.
- Third-party plugins do not have OS-level process isolation; local project builds/tests do not run in a hardened sandbox.
- Branch protection is not enabled on the base branch.

CI passing confirms the tested source compiles, the configured tests pass, and the configured static/dependency checks pass. It does not certify every feature or replace physical-device testing.

## Development workflow

The current review work is on the `review-fixes` branch and is tracked in [PR #14](https://github.com/Maxtos-tech/Zolt/pull/14). The pull request remains a draft and has not been merged. Do not treat changes on this branch as part of `main` until the pull request is reviewed and merged.

To build locally, open the repository in Android Studio with JDK 17 and a compatible Android SDK, then build the `:app` debug variant. The GitHub Actions workflow provides the verified cloud build path.
