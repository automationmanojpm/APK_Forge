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

Release builds pick up `RELEASE_*` from APK Forge signing profiles (same as the QA app).

## Toolchain

| Piece | Version |
|-------|---------|
| Gradle wrapper | **8.11.1** (QA app uses **9.3.1** — separate download) |
| Android Gradle Plugin | **8.7.3** |
| compileSdk / targetSdk | **35** |
| build-tools | **35.0.0** (matches `apk-forge/deploy/oracle-setup.sh`) |

On a **new server**, pre-warm the wrapper once so the first Forge build does not hang on a cold Gradle download:

```bash
cd ~/APK_Forge/delegation
./gradlew --version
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
