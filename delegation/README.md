# Delegation (AMAPI DelegatedScope tester)

In-repo Android app used by **APK Forge** when Project = **Delegation**.

Exercises [DelegatedScope](https://developers.google.com/android/management/reference/rest/v1/enterprises.policies#DelegatedScope) via `DevicePolicyManager` after the EMM grants scopes to this app’s `applicationId`.

## Identity (Forge / Gradle)

Edit via APK Forge UI or `gradle.properties`:

| Property | Default |
|----------|---------|
| `app.applicationId` | `com.delegation` |
| `app.displayName` | `Delegation` |
| `app.versionCode` | `1` |
| `app.versionName` | `1.0` |

Release builds pick up `RELEASE_*` from APK Forge signing profiles (same as the Google Hosted Private App).

## Toolchain

Aligned with the repo-root (Private App) wrapper so Forge VMs share one Gradle distribution cache:

| Piece | Version |
|-------|---------|
| Gradle wrapper | **9.3.1** (same as repo root) |
| Android Gradle Plugin | **9.1.1** (built-in Kotlin) |
| compileSdk / targetSdk | **35** (AGP 9.1 uses Build-Tools 36+ by default) |

On a **new server**, pre-warm once (root or Delegation — same zip):

```bash
cd ~/APK_Forge
./gradlew --version
# or
./delegation/gradlew --version
```

## Local build

```bash
# Windows
.\gradlew.bat :app:assembleDebug

# Linux / macOS
./gradlew :app:assembleDebug
```

Use the same `applicationId` in your AMAPI policy `applications[].delegatedScopes`.

## Managed Play / MDM icon

Delegation ships **bitmap mipmaps only** (no adaptive-icon XML). Managed Play and many MDMs cannot extract adaptive icons and show a generic briefcase in the catalog even though the launcher icon looks fine after install.

For a custom store logo, upload a square PNG (≥512×512) in APK Forge before **Start build**.

## Signing keystores

Do **not** commit private keystores under `app/`. Use APK Forge signing profiles or `RELEASE_*` env. Local `.jks` files are gitignored.
