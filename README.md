# Zolt

Zolt is a native Android hybrid-AI workspace with online AI, on-device model support, a project workspace, Agent Teams, document retrieval, skills, and permission-controlled built-in tools.

## Download the latest test APK

**[Open the latest successful APK build (GitHub Actions)](https://github.com/Maxtos-tech/Zolt/actions/runs/51785300801)**

On the workflow page, open **Artifacts** and download **zolt-debug-apk**. GitHub downloads the artifact as a ZIP; extract it and install the APK inside.

- Build branch: `security-hardening`
- Commit: `cc635bd3929e799dd4b11850e201d4acc045aac1`
- Android APK workflow: **passed**.
- Security workflow: **passed**; unit tests and CodeQL analysis both succeeded.
- Dependency Review: **skipped** on this push event; it must be checked on a pull-request event.
- Artifact: `zolt-debug-apk` (about 39.7 MiB); available until **January 24, 2027**.
- This is a **debug/testing build**, not a production-signed release.
- The security-hardening changes are in draft PR [#13](https://github.com/Maxtos-tech/Zolt/pull/13) and have **not been merged into `main`**. The APK is a test build from that branch, not a production release from `main`.

If GitHub asks you to sign in to access the artifact, sign in with an account that can access this repository. Android may ask you to permit installation from the browser or file manager.

## Build and security history

- [Latest APK workflow run — passed](https://github.com/Maxtos-tech/Zolt/actions/runs/51785300801)
- [Latest security workflow run — passed](https://github.com/Maxtos-tech/Zolt/actions/runs/51785300830)
- [All Android APK builds](https://github.com/Maxtos-tech/Zolt/actions/workflows/android.yml)
- [Security hardening pull request #13](https://github.com/Maxtos-tech/Zolt/pull/13)

## Current capabilities in the security-hardening test build

- **AI chat:** online provider support and an on-device local AI option.
- **Local AI:** LiteRT-LM runtime for imported `.litertlm` models. GGUF/llama.cpp is not included. Device performance depends on model size and available RAM.
- **Builder workspace:** structured file-change plans, review/approval before applying changes, local project files, backups and undo, plus optional GitHub repository and Actions integration. It does not provide a hardened local build sandbox or unrestricted command execution.
- **Agent Teams:** persisted task board, specialist roles, task dependencies, retries, approvals, audit history, pause/resume checkpoints and cancellation. Agent Teams requires an online AI provider in this build; it is not a set of independent OS processes.
- **Skills:** import GitHub skills or ZIP packages containing one `SKILL.md` and supported text/reference files. Review before enabling. Scripts, APKs, binaries and arbitrary code are not executed. ZIP limits and file-type restrictions are enforced by the importer.
- **Documents:** import supported PDF, DOCX, TXT, Markdown, CSV, JSON, XML, HTML and RTF files for local text extraction and retrieval. Scanned PDFs are not OCR'd; password-protected PDFs are not supported.
- **Plugins:** built-in calculator and text tools with capability checks, approvals, permission history and revocation. Arbitrary third-party executable plugins are not enabled.
- **Security Center:** view built-in plugin capabilities and permission history. GitHub credentials and provider keys are protected using Android Keystore-backed storage.
- **Appearance:** dark and light themes, including a mobile-oriented workspace UI.
- **Launcher icon:** adaptive Android launcher icon with dark/purple Zolt branding and monochrome support.

## Important security and testing limitations

This APK is suitable for **controlled testing**, not yet a production release.

- The local Room database is stored in app-private storage but is not currently encrypted with a database-level encryption layer.
- Built-in plugins use application-level capability controls; they are not isolated in a separate OS process. Third-party executable plugins remain disabled.
- Remote GitHub Actions build/test execution is not a general-purpose hardened sandbox. Review workflows and permissions before dispatching them.
- Imported documents and skills are treated as untrusted input, but the importer is not a full malware scanner.
- Unit tests, APK build and CodeQL passed for commit `cc635bd3929e799dd4b11850e201d4acc045aac1`. A passing CodeQL run does not prove that an app has no vulnerabilities.
- Dependency Review was skipped on the push workflow run; run/check it on the pull request before merging.
- The APK still needs installation and end-to-end testing on a real Android device, including performance, accessibility, icon display and smaller-screen layouts.

Report security issues privately where possible. See [SECURITY.md](SECURITY.md).

## Development and contribution

- Android app module: `:app`
- Language/UI: Kotlin and Jetpack Compose
- Minimum Android version: Android 8.0 (API 26)
- Java toolchain: 17
- CI: GitHub Actions for APK builds and security checks

Never commit API keys, access tokens, signing credentials or private user data to the repository. Review generated code and project changes before applying them.
