# Zolt

Zolt is a native Android hybrid-AI workspace. The project is being built in small, verified stages.

## Current foundation

- Kotlin + Jetpack Compose
- Android application module: `:app`
- Minimum Android version: Android 8.0 (API 26)
- Java 17 toolchain
- GitHub Actions workflow for cloud-built debug APKs
- Chat-first starter screen

## Build an APK

Every push to `main` starts the **Android APK** GitHub Actions workflow.

To build manually:
1. Open the repository's **Actions** tab.
2. Select **Android APK**.
3. Tap **Run workflow**.
4. Open the completed run and download the `zolt-debug-apk` artifact.

The artifact contains `app-debug.apk`. This is a debug/testing build, not a signed release APK.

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
