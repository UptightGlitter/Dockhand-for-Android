# Dockhand Mobile for Android

Native Android (Kotlin + Jetpack Compose) port of [Dockhand Mobile](https://github.com/garanda21/dockhand_ios), an independent open-source client for managing self-hosted [Dockhand](https://github.com/Finsys/dockhand) Docker servers.

Built with a custom OLED-black dark UI kit faithful to the iOS app (no Material Design components).

## Features

- **Multiple servers**: Per-server URL, optional API token (stored encrypted in Android Keystore via `EncryptedSharedPreferences`), custom reverse-proxy HTTP headers (with Pangolin & Cloudflare Access presets), and isolated active environment selection.
- **Dashboard**: Live 15-second auto-refreshing environment overview (host info, Docker version, CPU/Memory bars, container health banner, status counts, inventory tiles, Volumes, Networks, Activity events, Pending Updates with batch update streaming & release notes).
- **Containers**: Search, filter by state/unhealthy, sort by name/state, Start/Stop/Restart/Pause/Resume, update badge & one-tap update, clickable published ports, live SSE log streaming (tail 50/200/500, latest-first timestamps), and interactive WebSocket exec shell with shell/user picker.
- **Stacks**: Search, filter/sort by state or color-coded tags, Start/Stop/Restart/Down/Redeploy (with live Compose output & timer)/Delete (with optional volume deletion), Compose YAML & `.env` editor with SnakeYAML/`.env` validation, Create Stack, Git repository integration, and Server Tag manager.
- **Images**: Filter (All/In use/Some unused/Unused), search, Pull with layer-by-layer progress, Prune dangling / Prune unused, inspect digests/labels/tags, Tag, Scan, and Delete.
- **Backups**: View schedules, run/stop manual backups with live polling, inspect execution history & restic snapshots, and test backup destinations.
- **Security**: Optional biometric/device-passcode App Lock with lock delay (`Immediately`, `1 minute`, `5 minutes`), `FLAG_SECURE` app-switcher protection, and sensitive-action confirmation gates. Same-origin redirect guard prevents leaking credentials to reverse-proxy sign-in redirects.

## Build

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Automated GitHub Releases

Pushing any `v*` tag (for example `v1.9.1`) triggers [`.github/workflows/release.yml`](.github/workflows/release.yml), which runs unit tests, builds the APK, generates a `.sha256` checksum, and publishes a GitHub Release automatically.

To publish R8-minified, release-signed APKs from GitHub Actions, add these four secrets under **Settings → Secrets and variables → Actions**:

| Secret | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded `dockhand-release.jks` (`base64 -w0 dockhand-release.jks`) |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias (e.g. `dockhand`) |
| `KEY_PASSWORD` | Key password |

```bash
git tag v1.9.1
git push origin v1.9.1
```
