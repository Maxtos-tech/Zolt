# Zolt Security Model

## Current guarantees in this branch

- Built-in plugins are declarative Kotlin host actions. No downloaded plugin APK, script, reflection-based extension, or shell command is executed.
- The calculator and text tools have no network, project-file, clipboard, notification, or device permission.
- Plugin enablement is off by default and every action is allow-listed and input-bounded.
- The permission centre displays the effective access of the currently installed built-ins and records local permission/plugin events.
- Imported document passages are bounded and framed as untrusted reference data. Prompt-injection regression tests cover forged closing/opening delimiters.
- Project workspace paths are canonicalized and checked against the project root; sensitive file names and credential extensions are blocked.
- GitHub tokens are stored locally using AES-GCM with an Android Keystore key. The integration uses the connected user's token, not a shared developer token.
- GitHub Actions dependencies in the maintained Android/security workflows are pinned to full commit SHAs. The selected upstream commits were checked through GitHub's commit-verification API.
- CI build/test jobs run on fresh GitHub-hosted runners with bounded execution times, read-only job permissions, no project secrets, and checkout credential persistence disabled before repository build scripts run. Dependency Review, CodeQL, unit tests and weekly Dependabot updates are configured.

## Important limitations — do not treat as solved

- There is no third-party executable plugin runtime yet. Therefore there is no OS-enforced per-plugin process/container sandbox. A permission ledger cannot isolate arbitrary code by itself.
- The app does not execute generated project code locally. It can edit files and can dispatch a workflow in the user's own GitHub repository after user action. GitHub-hosted runners are ephemeral CI machines, not a bespoke hardened sandbox controlled by Zolt.
- Android storage/network access is not currently brokered through a per-plugin OS boundary because built-in plugins have no such access.
- Document framing reduces prompt-injection risk but cannot guarantee that every model will ignore malicious content. PDF parser resource-exhaustion testing and comprehensive malformed-file fuzzing remain necessary.
- GitHub token disconnect removes the locally stored encrypted token; users should also revoke the fine-grained token in GitHub settings to invalidate it remotely.
- A passing CodeQL run does not prove absence of vulnerabilities. Device-level storage, network, migration, and permission-boundary testing is still required.

## Release gate

Do not advertise Zolt as production-secure until the remaining limitations are addressed, security workflows pass on the exact release commit, and Android device tests exercise permission revocation, hostile documents, project path traversal, and credential handling.
