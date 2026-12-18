# Mininsta

MinInsta is a local Android APK patcher for reducing distractions while preserving social features. The Kotlin engine supports the project fixture. It offers four Home patches and six Reels modules for one reviewed Instagram 459.1.0.56.68 base. All Instagram patches are experimental. See [compatibility and device evidence](docs/compatibility.md).

## Following-only Home in v0.3.0-alpha

Use `following-only` to open Instagram's native Following timeline on Home, including when restoring the main feed selection. It leaves the feed parser intact. Three optional filters work independently, with or without Following. Each applies only to newly parsed Home responses on the reviewed Android build.

```powershell
# After building the CLI and setting $archive as below
& $cli patch $archive --enable following-only --dry-run
& $cli patch $archive --enable following-only --enable remove-suggested-posts --enable remove-suggested-accounts --enable remove-suggested-reels --output MinInsta-459-following
& $cli verify MinInsta-459-following
```

Add `--enable remove-reels` to hide the tab while keeping intentional playback. Leave `reels-home` off to keep followed accounts' Reels. Neither Reels preset enables the new patches. The [coverage table and device checks](docs/compatibility.md) describe cached content, alternate Home configurations and unverified behavior.

## Instagram APKM

Read [the evidence and limitations](docs/instagram-459.md) before use. Build the CLI as described below. Keep the original archive intact. Only the reviewed base with density splits is targeted. Use a single private signing key as described under signing. From the repository root in PowerShell run these commands while MININSTA_KEY and MININSTA_PASSWORD are set.

```powershell
$archive = (Get-Item .\com.instagram.android_459*.apkm).FullName
& $cli check $archive
& $cli patch $archive --enable remove-reels --dry-run
& $cli patch $archive --enable remove-reels --output MinInsta-459-personal
& $cli verify MinInsta-459-personal
```

**The personal preset `remove-reels` now hides only the dedicated tab.** It leaves startup, playback, viewer swipes, Home and Explore untouched. The earlier 0.1.1 device check used a broader selection. The new tab-only build awaits phone testing.

Use `list-patches` to see IDs, experimental status, dependencies, conflicts and build restrictions. Combine individual IDs with repeated `--enable` flags. For example, to hide the tab and separately opt into the Feed startup fallback, use the following dry run.

```powershell
& $cli patch $archive --enable reels-navigation --enable reels-startup --dry-run
```

`block-reels` selects all six interventions, including viewer interception. Coverage is limited to the reviewed paths. The old `--enable remove-reels --reels "navigation,viewer"` syntax still selects exactly the listed modules. See [the full selection table](docs/compatibility.md). Choose a fresh directory per build and always start from the original archive. Keep the same signing key. Never distribute the signed packages.

## Build and run

From the repository root in PowerShell, use the existing local tools below. For a fresh checkout follow [development setup](docs/development.md) to configure JDK 21, SDK 35 and Build Tools 35.0.0 instead of loading local.ps1.

```powershell
. .\scripts\local.ps1
.\gradlew.bat test installDist
$cli = ".\build\install\mininsta\bin\mininsta.bat"
$inputApk = "build/fixture/input.apk"
& $cli list-patches
& $cli inspect $inputApk --verbose
& $cli check $inputApk --json
& $cli patch $inputApk --enable fixture-label --dry-run
& $cli verify build/fixture/output.apk
```

Tests generate both sample APKs. The patch changes the label getter from fixture-original to a call into the injected fixture-patched implementation. Inspect and check require no key. JSON output contains exitCode, elapsedMs and diagnostics. Exit 0 means success, 2 means invalid arguments or failed preconditions and 1 means an execution or compatibility failure.

## Sign another local sample

Use an existing single-key keystore or run the first command once to create one. Use the same store and key password. Never put passwords in command arguments or version control.

```powershell
keytool -genkeypair -keystore .tools/local.p12 -alias local -keyalg RSA -validity 365 -dname "CN=MinInsta Local"
$env:MININSTA_KEY = (Resolve-Path .tools/local.p12).Path
$env:MININSTA_PASSWORD = [Net.NetworkCredential]::new("", (Read-Host "Keystore password" -AsSecureString)).Password
try {
    & $cli patch $inputApk --enable fixture-label --output build/fixture/local.apk
} finally {
    Remove-Item Env:MININSTA_PASSWORD
}
```

Use a new output path each time. The standalone default adds -mininsta.apk to the input stem. MININSTA_EXTENSION can point to the trusted RuntimeLabel classes.dex if running outside the project root. Only process trusted, legally obtained local packages. Re-signing changes signing identity. Android normally rejects updates signed by an unrelated key. Uninstalling an existing application can lose local data. Signature-bound services may fail. Never distribute patched APKs.

See [architecture](docs/architecture.md), [fingerprints](docs/fingerprints.md), [compatibility](docs/compatibility.md), [patch development](docs/patch-development.md), [progress](docs/progress.md) and [roadmap](ROADMAP.md). Licensed under GPL-3.0-only.

## Suggest a feature

Open a GitHub issue describing which Instagram feature distracts you, when you encounter it, and what you'd like to keep working after it's removed.

Mininsta is an independent project with no affiliation with Instagram or Meta.
