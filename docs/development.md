# Development

Use a JDK 21 installation and Android SDK Platform 35 (revision 2 here) with Build Tools 35.0.0. For a fresh SDK run `sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"` under your SDK license. Set JAVA_HOME to the JDK, MININSTA_PLATFORM to the absolute android.jar path and MININSTA_BT to the absolute Build Tools version directory. Use a standard filesystem with write access to build/ and Gradle's cache. The existing Windows workspace can use `. .\scripts\local.ps1` from the repository root. This helper references ignored local installations.

Run `./gradlew clean test installDist` (Windows uses gradlew.bat). First resolution uses Gradle's distribution service, Maven Central and Google Maven. Repeat with --offline after caching. Gradle 8.14.3 is checksum pinned. Kotlin 2.2.21 and Google smali-dexlib2 3.0.9 are pinned in build.gradle.kts. Use `./gradlew dependencies --configuration runtimeClasspath` to review transitive dependencies.

JUnit builds Java fixture classes using the JDK compiler API, D8 splits the app across two DEX files and compiles the extension separately. aapt packages the manifest. Tests generate a temporary local PKCS12 with a random password. See build/reports/tests/test/index.html and build/fixture. Never reuse that key. The input APK is unsigned. The signed output is suitable for a disposable API 26+ device.

For a device check use `adb devices`, then `adb install build/fixture/output.apk` on an isolated test device with no existing fixture. Launch with `adb shell am start -n org.mininsta.fixture/.Main`. Expect fixture-patched. Record device and API. For a baseline, sign a separate aligned copy of input.apk with your development key and compare fixture-original on a separate clean device. Do not remove unrelated installed apps.

## Instagram checks

If PowerShell script execution is disabled, use the following session-local assignments from the project directory. Keep the system execution policy unchanged.

```powershell
$env:JAVA_HOME = (Resolve-Path .tools/jdk-21.0.13.1+2).Path
$env:GRADLE_USER_HOME = (Resolve-Path .tools/cache).Path
$env:MININSTA_BT = (Resolve-Path .tools/android-15).Path
$env:MININSTA_PLATFORM = (Resolve-Path .tools/android-35/android.jar).Path
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:MININSTA_OPTS = "-Xmx1400m"
```

For optional local integration testing put a private copy of the original base.apk under .tools/ig/ and set MININSTA_REGRESSION to the signed output directory. Run gradlew.bat test installDist. InstagramTest checks launcher bodies, counts changed lists, inspects branch targets and simulates decisions in the actual rewritten parser instructions. Without this variable the real regression is skipped. Use the CLI verify command separately for signatures and alignment.

On an isolated test device with no existing Instagram installation, select the appropriate density package for the device and install it together with base.apk using adb install-multiple. For example, on an xxhdpi device use `adb install-multiple MinInsta-459-reels/base.apk MinInsta-459-reels/split_config.xxhdpi.apk`. Do not uninstall a user's app to make room. See [the device checklist](instagram-459.md).

## Dependency notices

MinInsta source uses GPL-3.0-only (LICENSE). The Gradle wrapper is Apache-2.0, see licenses/gradle-LICENSE.txt and gradle-NOTICE.txt. Google dexlib2 declares BSD-3-Clause in its POM ([upstream license](https://github.com/google/smali/blob/main/LICENSE)). Kotlin, Guava and most annotation dependencies use Apache-2.0. Checker Qual uses MIT. JUnit 4.13.2 (EPL-1.0) and Hamcrest (BSD) are test dependencies. Android SDK programs are external tools. Keep their licenses and third-party notices when preparing any distribution. No SDK, generated application, signing key or runtime dependency jars belong in source control.

References include [Kotlin Gradle compatibility](https://kotlinlang.org/docs/gradle-configure-project.html), [Gradle checksums](https://gradle.org/release-checksums/), [zipalign](https://developer.android.com/tools/zipalign) and [apksigner](https://developer.android.com/tools/apksigner).
