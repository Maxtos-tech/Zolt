# Zolt

Zolt is a native Android hybrid-AI workspace. The project is being built in small, verified stages.

## Download Zolt APK

**[Download the latest Zolt APK](https://github.com/Maxtos-tech/Zolt/releases/download/latest/app-debug.apk)**

If the download link is not ready yet, open [Latest Zolt APK release](https://github.com/Maxtos-tech/Zolt/releases/tag/latest). The APK is published automatically after a successful build on the `main` branch.

This is currently a debug/testing APK, not a production-signed release. Android may ask you to allow installation from your browser or file manager.

## Current foundation

- Kotlin + Jetpack Compose
- Android application module: `:app`
- Minimum Android version: Android 8.0 (API 26)
- Java 17 toolchain
- GitHub Actions cloud APK build and release publishing
- Chat-first starter screen with system light/dark theme support

## Build status and workflow

[Open Android APK build history](https://github.com/Maxtos-tech/Zolt/actions/workflows/android.yml)

Every push to `main` starts the **Android APK** workflow. A new APK release is published only after a successful build.

## Project principles

- Local-first AI with optional online model providers.
- No artificial local usage quota; actual performance depends on device memory, storage, thermals, and model size.
- API credentials must never be committed to the repository.
- Skills and plugins will be reviewed and permission-controlled before execution.
- Sensitive actions require user approval.

## Development roadmap

1. Android foundation and automated APK build.
2. Local model runtime and model management.
3. Online provider connections.
4. Agent engine and agent teams.
5. GitHub skills and permission-controlled plugins.
6. Local memory, Android integrations, security hardening, and performance tuning.

The first build is a starter shell. AI inference and agent execution are not implemented yet.


## Offline AI, Skills and Plugins

### Offline local AI
Zolt includes an on-device LiteRT-LM runtime. Import a `.litertlm` model from Android's file picker in **Local AI**, load it once, then enable **Offline local AI** in the chat screen. Inference uses the device CPU and app-private model/cache storage; no API key or network is needed after the model is imported. Only one local model is loaded at a time.

A small starting model is [Gemma 3 1B IT (LiteRT-LM)](https://huggingface.co/litert-community/Gemma3-1B-IT). The repository is gated by Google's Gemma terms: sign in to Hugging Face and accept the model licence before downloading. Choose a compact `.litertlm` file, not a `.task` or GGUF file. Model size and performance vary by device. The 1B model is a practical starting point for a 6 GB RAM phone, not a guarantee of a particular speed.

**Format note:** this first offline runtime uses LiteRT-LM `.litertlm` models. GGUF/llama.cpp model support is not included in this build.

### Skills
Import GitHub `SKILL.md` files in **Skills**, then explicitly enable the skills you want. Enabled skill content is added as bounded, untrusted task guidance to online chat and to the local model when it is loaded. Skills do not run shell commands or arbitrary code.

### Plugins
Open **Plugins**, approve a plugin, choose an action, and run it. The current host includes offline calculator and text tools. Compatible local models can also call these tools through LiteRT-LM tool calling; every call is checked against the plugin approval. Downloaded scripts, APKs, shell commands, and arbitrary JVM code are never executed.

### Security and limitations
- Plugin approvals are stored locally on the device and can be revoked.
- Imported skills are treated as untrusted instructions and are bounded before being added to model context.
- Online providers remain optional; their usage is subject to their own pricing and rate limits.
- Local model inference has no provider quota, but speed and model size are limited by device hardware and available RAM.
- Device testing is still required before treating this APK as a production release.


## GPT Engineer-style Software Builder

Use **Builder** in the chat controls to switch Zolt into software-engineering mode. Describe an app, feature or bug in plain language. Zolt then follows a prompt-to-project workflow: clarify essential requirements, state assumptions, design the architecture, outline a file tree, generate complete source files, and provide setup/build steps and a verification checklist. Builder guidance is included in online chat, Agent Teams and the configured local model.

This is an original GPT Engineer-inspired workflow, not a bundled copy of the GPT Engineer repository. In this version, generated code is returned in chat using `<<<FILE: relative/path>>>` markers for review and copying. It does not yet write generated files directly into a selected project folder, run a build, or automatically apply code changes. Review generated code before using it; Zolt does not execute generated code.


## Agent Teams, document retrieval and security

### Independent Agent Teams
Agent Teams now uses a manager call to create specialist assignments, then runs Researcher, Planner, Builder, Security and Tester agents concurrently. Agents share a bounded in-memory task board; a final lead call synthesizes the results. The chat screen provides cancellation. Agents can request one of Zolt's allow-listed built-in tools using a structured tool request; the plugin must already be enabled and the user must approve each requested action.

This is model-mediated delegation, not separate operating-system processes or autonomous background workers. It requires an online provider in this release. Agent tool calls are limited to the host actions listed below.

### Documents
Use **Documents** to import PDF, DOCX, TXT, Markdown, CSV, JSON, XML, HTML or RTF files. Text is extracted and indexed in the local Room database, split into chunks, and the most relevant chunks are added to chat context. Imports are limited to 25 MB and extracted text to 1 million characters. Scanned/image-only PDFs are not OCR'd in this version; password-protected PDFs are not supported. Delete a document from the library to remove its indexed chunks.

### Plugin security
Zolt does not execute downloaded plugin code. Its built-in Calculator and Text tools are fixed host implementations with an allow-list, explicit plugin enablement, action/input limits and a bounded on-device audit log. Agent Team tool requests require an additional one-time user approval. This is an application capability boundary, not an OS process sandbox; arbitrary third-party executable plugins are intentionally not supported.

Dependabot checks Gradle and GitHub Actions dependencies weekly. Pull requests run dependency review, and CodeQL scans the Kotlin/Java application. Permission-gateway unit tests run in the security workflow. See [SECURITY.md](SECURITY.md).


## Private local project workspace

Open **Project Workspace • Local** to create projects and manage files inside Zolt's app-private storage. Workspace files are not sent to Maxtos-tech or uploaded to any GitHub repository. The first editor milestone supports project creation, file listing, UTF-8 text files up to 1 MB, reviewed saves, and per-file backup/undo. Sensitive paths such as environment files, local build configuration, and signing keys are blocked from the editor. No project code is executed by this workspace.

**Current boundary:** this is the local workspace foundation. AI-generated structured file operations, repository-specific GitHub connection, and remote build/test of a user's own project are not yet wired into the app. GitHub remains optional and any future connection must target the user's own selected repository. The Zolt app's own APK workflow uses read-only permissions for build/test; only the separate release job receives release-write permission.


## GitHub & project workspace integration

Zolt can work entirely with local projects or connect to a user's own GitHub account.

- Create and edit projects in Zolt's private app storage without connecting GitHub.
- Connect GitHub with a **fine-grained personal access token** created by the user. Grant access only to the repositories Zolt should use and set **Contents: Read** for import or **Contents: Read and write** for import plus push. To dispatch workflows and inspect run/job status and logs, also grant **Actions: Read and write**.
- The token is encrypted on-device with Android Keystore and is not added to AI prompts or project files.
- Browse accessible repositories, choose a branch, and import up to 200 readable text files (up to 1 MB each) into a new local project.
- Review a push confirmation before Zolt creates one Git commit on the selected branch. Protected credential files and hidden folders are excluded; remote-only files are not deleted.
- GitHub is optional. Each user connects their own account; Zolt does not route user projects through the Maxtos-tech/Zolt repository.


- Trigger an existing repository workflow that supports `workflow_dispatch`, refresh recent run status, inspect jobs, and view bounded job logs. This runs on GitHub-hosted runners; the workflow's own code, permissions, and configured secrets remain under the repository owner's control.

The GitHub sync intentionally supports text/source projects. Binary assets, Git LFS, submodules, and automatic build-error repair are not supported yet. A selected workflow must include a `workflow_dispatch` trigger; Zolt never silently starts a remote workflow. Do not grant broad organization access or use a personal classic token when a fine-grained token is sufficient.


## Agent Teams orchestration

Agent Teams now uses a Room-backed task board. Runs, delegated tasks, dependencies, agent messages, approval decisions, and audit events are stored locally and remain available in the Agent Teams workspace after a run finishes or the app restarts.

- Dependency-aware scheduling: Researcher → Planner → Builder and Security → Tester. Independent ready tasks can run concurrently (up to three); downstream tasks wait for their prerequisites.
- Independent profiles: configure each agent's provider endpoint, model, permitted built-in tools, and automatic retry count.
- Individual progress: inspect each agent's state, progress, attempts, output, and last error.
- Controls: pause at task/retry checkpoints, resume, cancel the active coroutine, and reassign queued work to another configured agent.
- Recovery: transient provider, empty-output, and malformed tool-response failures are retried according to each agent's retry setting. Invalid or incomplete manager delegation falls back to deterministic role assignments.
- Communication: agent messages and prerequisite findings are persisted and supplied to downstream agents as untrusted reference context.
- Approval queue and audit: every tool request is recorded; tools must be enabled for that agent, the plugin must be approved in Plugins, and the user must approve each invocation. Decisions and outcomes are audited.

Safety and scope:
- Agent tool access is restricted to the built-in calculator and text tools currently registered by Zolt. This is not arbitrary shell, file-system, browser, or unrestricted network access.
- Pause takes effect at safe scheduling/retry checkpoints; an in-flight provider request is not forcibly paused. Cancel stops the active run.
- Reassignments apply to queued tasks, not a task already executing.
- Historical task state is persisted, but a process interrupted by Android force-stop does not resume an in-flight network request automatically. The saved run remains inspectable and can be retried as a new run.
