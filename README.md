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
