<div align="center">

<h1 align="center">
  <img src="./Docs/assets/vaultix-banner.webp" alt="Vaultix — Open-source Android password manager for Bitwarden and KeePass KDBX" width="640" />
</h1>

**Open-source Android password manager — first-class support for both Bitwarden cloud vaults and KeePass KDBX files**

[![CI](https://github.com/Chaniug/Vaultix/actions/workflows/ci-debug.yml/badge.svg)](https://github.com/Chaniug/Vaultix/actions/workflows/ci-debug.yml)
[![Release](https://img.shields.io/github/v/release/Chaniug/Vaultix?include_prereleases&label=release)](https://github.com/Chaniug/Vaultix/releases)
[![License](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](./LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)

[**Website**](https://vaultix.valkjin.top) · [**Download APK**](https://github.com/Chaniug/Vaultix/releases/latest) · [**Preview builds**](https://github.com/Chaniug/Vaultix/releases/tag/preview) · [**Wiki**](https://github.com/Chaniug/Vaultix/wiki) · [简体中文](./README.md)

</div>

---

## What is Vaultix?

Most password managers lock you into one ecosystem. Vaultix treats **two** of them as first-class citizens in a single app:

| | Description |
|---|---|
| ☁️ **Bitwarden / Vaultwarden** | Online sync via the official API (prelogin → token → sync), including self-hosted Vaultwarden |
| 🔒 **KeePass KDBX** | Local files, KDBX 4.x (written as 4.1). No account, no network, no 2FA required |

Both backends share the same UI, the same autofill engine, and one item model — so you can keep a synced cloud vault and a local `.kdbx` file side by side.

**KDBX can also live on your cloud drive**: OneDrive and WebDAV are native file sources with conflict detection and conditional writes. Accounts are managed under **Settings → Cloud accounts**, decoupled from adding a vault.

> The name combines **Vault** and **-ix** (a technical suffix).

## Screenshots

<p align="center">
  <img src="./Docs/assets/screenshots/vaults.webp" width="180" alt="Vault items: card list, site icons and glass dock" />
  &nbsp;
  <img src="./Docs/assets/screenshots/totp.webp" width="180" alt="One-time codes: countdown bar and next code" />
  &nbsp;
  <img src="./Docs/assets/screenshots/wallet.webp" width="180" alt="Wallet: payment cards and identities" />
  &nbsp;
  <img src="./Docs/assets/screenshots/add-sheet.webp" width="180" alt="Add sheet: colorful glass cards" />
</p>

<p align="center"><sub>Items · One-time codes · Wallet · Add sheet — more on the <a href="https://vaultix.valkjin.top/#screens">website</a> (demo vault contains fictional data)</sub></p>

## Features

<details open>
<summary><b>Credentials</b></summary>

- Item types: Login / Secure note / Payment card / Identity (all 18 `CipherIdentityData` fields) / SSH key
- Folders, favorites, trash, multi-select batch delete
- Custom fields (text / hidden / boolean), reprompt on selected items
- **Tags**: native KDBX `<Entry><Tags>`, interoperable with KeePassXC (`,` / `;` normalized); structured search with `tag:`, `is:`, `has:`, `type:`
- **Attachments** on both Bitwarden and KDBX items (up to 100 MB, size checked before reading bytes)
- **Four-tier site icon resolution**: KDBX custom icon → **offline brand vector pack** (229 icons, zero network) → server icon (https origins only) → color-hashed initials fallback
- Password generator and SSH key pair generator

</details>

<details open>
<summary><b>Autofill & passkeys</b></summary>

- **AutofillService**: inline suggestions and dropdown datasets for username, password, and OTP
- **Credential Provider** (Android 14+): passkey creation and assertion
- **Unlock-and-fill**: tap autofill while locked → unlock with biometrics → matching items appear without going back
- **Single biometric prompt**: vault unlock and user verification combined for passkey sign-in
- **Save prompt**: three-stage save flow (SaveInfo → onSaveRequest → confirmation)
- Optional automatic TOTP copy after fill, gated by a setting

</details>

<details open>
<summary><b>One-time codes</b></summary>

- Five formats: **TOTP** (including **Steam Guard** and **Yandex** variants) / **HOTP** / **mOTP**
- Countdown ring; **auto-copies the next code when ≤ 5 seconds remain**
- Inline preview of the next code in the list
- Attach a code to a login item or manage it standalone

</details>

<details open>
<summary><b>Multiple vaults & cloud drives</b></summary>

- Multiple vaults at once: Bitwarden cloud + any number of local/cloud-drive KDBX files
- **Cloud file sources**: OneDrive (MSAL sign-in) and WebDAV (including self-hosted/LAN; plain HTTP shows a risk warning)
- **Test connection**, re-enter credentials, and sign out without deleting your vault
- KDBX writes use conditional writes + conflict detection to avoid clobbering other devices

</details>

<details open>
<summary><b>Security</b></summary>

- Both KDFs: **PBKDF2** (SHA-256/512) and **Argon2id**
- Quick unlock: account keys wrapped by **Android Keystore + AES-256-GCM**, gated per use by biometrics
- Two lock levels: **hard lock** (keys wiped, master password + network) and **view lock** (keys stay in memory, one biometric prompt, offline)
- Screenshot blocking, sensitive field zeroing, TOTP never persisted to disk
- **Safe clipboard**: unified copy path, marked sensitive on API 33+, auto-cleared after a configurable delay (verifying contents were not replaced); silent — no toast/snackbar
- **Vault health center**: local weak/reused/empty password checks + manual HIBP k-anonymity breach check, with per-vault ignore

</details>

<details open>
<summary><b>Interface</b></summary>

- Material Design 3 + Material You dynamic color + OLED pure black
- **Haze Glass** material (top bar progressive blur, floating dock, add sheet)
- Tablet / large-screen adaptive layout (`NavigationRail` at ≥ 840dp)
- Dedicated **Permissions** screen explaining why each permission is needed
- Restrained feedback: no decorative animations on routine actions, no toast on copy

</details>

## Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.5.0 (see `gradle/libs.versions.toml`) |
| UI | Jetpack Compose + Material 3 |
| Async | Coroutines / Flow |
| Local storage | Room (item cache) + DataStore (preferences) + Android Keystore (keys) |
| Network | Retrofit / OkHttp + MSAL (OneDrive) |
| DI | Hilt |
| KDBX | [`app.keemobile:kotpass`](https://github.com/keemobile/kotpass) (MIT) |
| Build | Gradle 9.8.2 + AGP 9.5.3 · compileSdk 37 · minSdk 26 · `arm64-v8a` only |
| Glass | [Haze 2.1.0](https://github.com/chrisbanes/haze) (Apache-2.0) |

## Building

Prerequisites: **JDK 17**, **Android SDK (platforms;android-37)**, and `local.properties` pointing to the SDK.

```bash
git clone https://github.com/Chaniug/Vaultix.git
cd Vaultix

# Run the quality gates separately (chaining them in one Gradle invocation is not recommended)
./gradlew detekt
./gradlew :app:compileFullDebugKotlin
./gradlew :app:testFullDebugUnitTest
./gradlew :app:assembleFullDebug

# Output: app/build/outputs/apk/full/debug/app-full-debug.apk
```

On Windows, use `./gradlew.bat`. No Android Studio is required — see [environment.md](./Docs/progress/environment.md) for SDK setup details.

## Architecture

```
app/                 # UI: Compose screens, navigation, ViewModels, autofill/passkey hosts
 ├ core/             # Shared infrastructure (datastore, UI design system, ...)
 ├ data/             # Repositories (Bitwarden sync, KDBX sessions, cloud drive sources)
 └ domain/           # Pure Kotlin interfaces and models, no Android dependency
```

Three hard constraints:

1. **`domain` has no Android dependency** — differences between backends converge into one model in `data`;
2. **A single source of truth for lock state** (whether the active vault is unlocked), consumed by passkey candidates, passkey assertions, password fill, and autofill;
3. **The KDBX session is plaintext in memory only** — never written to the database, disk, or logs.

Current module/dependency layout: [`.ai/conventions/8.10-架构与目录地图.md`](./.ai/conventions/8.10-架构与目录地图.md).

## Documentation & roadmap

> ⚠️ `Docs/00`–`18` are **design-phase blueprints** from 2026-09 and describe the original plan, not necessarily the current implementation. Current status lives in [`.ai/README.md`](./.ai/README.md) and [Docs/progress/next-steps.md](./Docs/progress/next-steps.md).

Most engineering documents are currently in Chinese; [Docs/11-工程规范与构建体系.md](./Docs/11-工程规范与构建体系.md) covers engineering conventions and dependency licenses, and [Docs/13-路线图与里程碑.md](./Docs/13-路线图与里程碑.md) covers the roadmap.

The stable release and version number come from [`VERSION`](./VERSION) and [GitHub Releases](https://github.com/Chaniug/Vaultix/releases/latest). The app is usable for daily management, but before 1.0 the API and data formats may still change.

## Contributing

Issues and PRs are welcome. Before opening a PR, please run:

```bash
./gradlew detekt
./gradlew :app:compileFullDebugKotlin
./gradlew :app:testFullDebugUnitTest
```

Static analysis thresholds live in [`config/detekt/detekt.yml`](./config/detekt/detekt.yml). Security issues should be reported privately via [SECURITY.md](./SECURITY.md), not as public issues.

## License & attribution

**GPL-3.0-or-later**, matching the Bitwarden clients. See [`LICENSE`](./LICENSE).

- Behavior and some invariants reference **[Bastion](https://github.com/JoyinJoester/Bastion)** (GPL-3.0), with attribution and license preserved as required; mapping in [Docs/18](./Docs/18-Bastion参考地图.md).
- **[Keyguard](https://github.com/aczid/keyguard)** is **All Rights Reserved**; this project does not reference or reuse its code, only independent observation of interactions.
- KDBX reading/writing uses [`app.keemobile:kotpass`](https://github.com/keemobile/kotpass) (MIT).
