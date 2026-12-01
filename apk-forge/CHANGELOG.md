# APK Forge changelist

## 1.6.0 — 2026-11-27
- Project radio: **QA** (existing template) or **Delegation** (AMAPI DelegatedScope tester)
- In-repo Android project at `delegation/` (copied + Forge `-Papp.*` / `RELEASE_*` signing)
- API: `GET /api/project-targets`; `project_target` on config load/save and `POST /api/build`
- Infers Delegation root as `<ANDROID_PROJECT_ROOT>/delegation` (optional `DELEGATION_PROJECT_ROOT` override)
- Auto-copy `local.properties` (sdk.dir) from QA root into Delegation when missing
- Download card: download icon + clearer button-style APK link
- Strip adaptive launcher XML when density mipmaps exist (managed Play / MDM catalog icon)
- Delegation: removed `mipmap-anydpi-v26` adaptive icons so store listing can show bitmaps
- Delegation UI: Delegated / Not delegated badges, scope summary strip, chevron rows, dark theme polish
- Security & Network Logs: sample entries when empty; last retrieved display persisted across Back
- Diagnostics (⋮ menu): observed DelegatedScope grant/revoke history, logging On/Off/Not delegated status
- DiagnosticsStore: debounce/coalesce duplicate history; Robolectric unit tests
- Confirm before Start build when a finished APK/AAB is on screen and not yet downloaded
- Clear undownloaded-build flag when download falls back to navigation
- Delegation: Gradle **8.11.1** / AGP **8.7.3**, compileSdk/targetSdk **35**, build-tools **35.0.0** (server SDK)
- Deploy docs: pre-warm `./gradlew` and `./delegation/gradlew` on cold VMs
- Faster builds: Linux Forge keeps Gradle daemon; QA + Delegation enable parallel + build cache
- Project picker: card-style **Google Hosted Private App** (teal) vs **Delegation** (amber) with active badge
- Build progress + result show project, app, version, and output; lock Project/app fields while building
- Custom confirm dialog before discarding an undownloaded build (replaces `window.confirm`)
- Delegation Gradle/AGP aligned with Private App (**9.3.1** / **9.1.1**, built-in Kotlin) for shared wrapper cache
- Stop tracking `delegation/app/*.jks` (use Forge signing profiles; gitignore local keystores)

## 1.5.1 — 2026-09-23
- Ten fixed built-in slots: **Signature 1** … **Signature 10** (was five)
- Added QA keystores `signature-6.jks` … `signature-10.jks` under `app/signing/`

## 1.5.0 — 2026-09-01
- Named signing profiles stored in `signing.profiles.json` (gitignored on server)
- Five fixed built-in slots: **Signature 1** … **Signature 5** (no add/delete)
- All five slots prefilled with distinct committed QA keystores under `app/signing/` (`template-release.jks`, `signature-2.jks` … `signature-5.jks`)
- Bootstrap: first run and empty built-in slots seed from QA defaults; Signature 1 still prefers merged `.env` + `signing.defaults.env`
- Release build dropdown to pick which profile signs the APK/AAB; unconfigured slots show “(not configured)” and are disabled until saved
- Sidebar profile editor: select slot, edit credentials, reload, save (optional editor auth)
- Build dropdown stays in sync with the sidebar profile selection
- Post-build download card shows signing profile + certificate SHA-256 with **Copy** / **Copy all** (via `keytool -printcert`)
- API: `GET/PUT/DELETE /api/signing-profiles`; build body `signing_profile_id`; build response includes `signing_profile`, `signing_certificate`, `signing_copy_text`
- Clear validation when a slot has no keystore configured (client + server)

## 1.4.0 — 2026-08-31
- In-app file explorer (folder browse, Photos/Downloads, open/share/copy URI)
- Profile label (Personal vs Work) on QA screen and file explorer
- Managed config `qa_disable_files` disables Explore files
- In-app browser (WebView) for Test URL; in-app camera (CameraX) for Capture photo
- Managed config `qa_disable_camera`; Test URL field on QA screen (default google.com)
- Forge UI: removed Open test URL (default) field from the website form

## 1.3.0 — 2026-08-31
- Optional app icon & logo upload in the UI (PNG/WebP ≤2 MB)
- `POST /api/build-icon` → `icon_token`; build swaps main launcher assets for that run then restores
- Custom builds remove adaptive-icon XML so density bitmaps show in MDMs (e.g. AnyMDM)
- QA screen shows in-app logo; launcher uses the same image

## 1.2.1 — 2026-08-31
- Favicon for browser tab / bookmarks
- APK/AAB download via fetch+blob to reduce Chrome “Insecure download blocked” on HTTP
- Artifact responses use attachment + octet-stream headers

## 1.2.0 — 2026-08-31
- Website shows tool version and changelist (header, expandable panel, footer)
- `GET /api/version` returns version + changelog JSON

## 1.1.0 — 2026-08-31
- Project template release keystore (`app/signing/template-release.jks`) for QA Release builds
- `signing.defaults.env` fills blank `.env` signing keys (Play-safe vs Android debug cert)
- Gradle falls back to the template keystore when `RELEASE_*` env is unset
- Device EID fetch + managed-config override on the QA app screen
- Docs: README / env.example note project signing defaults

## 1.0.0
- Local APK Forge UI + Gradle assemble/bundle (debug & release)
- Signing editor (RELEASE_* / ANDROID_* / CUSTOM_*) with optional save auth
- App identity editor (`gradle.properties` app.*)
- Serialized build queue and artifact download
