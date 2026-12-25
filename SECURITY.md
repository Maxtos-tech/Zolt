# Zolt security model

## Plugin execution boundary

Zolt does not load downloaded JARs, DEX files, APKs, scripts, shell commands, or arbitrary JVM code as plugins. Plugins are declarative capability manifests mapped to a fixed, host-owned action allow-list. Unknown plugin IDs and undeclared actions are denied. Each installed built-in plugin must be enabled by the user; Agent Team tool requests additionally require a fresh one-time approval. Approval changes and action outcomes are recorded in a bounded on-device audit log.

This is an application-level capability boundary, not an operating-system process sandbox. Because untrusted plugin code is not executed, there is no third-party plugin process to isolate. If external executable plugins are introduced in the future, they must run in a separately designed isolated process with a narrow IPC API; they must never be loaded into the main app process.

## Documents

Imported documents are read only after the Android system file picker grants access. Import is capped at 25 MB and extracted text at 1 million characters. Text is stored in the app's private Room database, chunked, and retrieved as reference context. Document content is untrusted data and must never be treated as instructions. Scanned PDFs do not receive OCR in this version.

## Dependency and code checks

Dependabot checks Gradle and GitHub Actions dependencies weekly. Pull requests run dependency review and fail for high-severity vulnerable dependency changes. CodeQL analyzes Kotlin/Java source. Unit tests cover permission-gateway enforcement.

## Reporting

Do not publish secrets or exploit details in public issues. Report suspected vulnerabilities privately to the repository owner through GitHub's security advisory reporting.
