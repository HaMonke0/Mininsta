# Implementation log

## Android patching pipeline

* Pinned JDK 21, Kotlin 2.2.21, Android SDK 35, Gradle 8.14.3 and Google dexlib2 3.0.9. Verified the Gradle wrapper checksum and made CLI archives reproducible.
* Added multidex inspection, structural fingerprints, duplicate entry checks, conditional getter rewrites and fixture runtime injection. Added verbose and JSON diagnostics.
* Verified preservation of unchanged APK entries, alignment, signing and signature checks. Seven fixture and validation tests passed in clean builds. Independent CLI builds produced identical JARs.

## 0.1.0 on Instagram 459.1.0.56.68

The reviewed APKM contains a base with 32 DEX entries and three density splits. The patcher validates the original package set, groups edits by DEX and checks unchanged content. A regression test covers replacement of the original signature stamp during signing.

Navigation, viewer, Home, Explore and paging changes affected eleven methods across four DEX files. The other 28 DEX entries and the source archive remained unchanged. Nine distinct tests passed, including a signed-output regression.

Android installation, launch and Reels tab removal succeeded. Explore repeatedly crashed during use. Static checks covered individual filtering decisions but missed a requirement on the resulting list.

## 0.1.1 runtime stability

* Three crash traces showed the same main-thread IllegalStateException. The [DEX trace](instagram-459.md) identifies the nonempty list check in the grid constructor at offset 40. The old Explore parser could discard every tile and pass an empty list to the renderer.
* The crashing branch runs after parsing and mapping. The traces showed no verification error, invalid-register fault, null dereference or native signal. Instagram uses no injected fixture extension.
* Restored the original Explore DEX while retaining navigation, startup, viewer, Home and paging changes. A rebuild from source matched the control APK set byte for byte. Both the control and the opt-in Explore variant passed signature, alignment, split and DEX checks.
* The experimental Explore replacement preserves the parser and skips entire empty or all-Clips sections on the reviewed renderer path. Mixed sections keep their original indices. All eleven tests passed, including synthetic grid cases and the original Explore DEX comparison.

The in-place Android update preserved app data. Launch, resume and Explore grid rendering succeeded during a short check. Feed, Direct, Search and Profile appeared without Clips. The earlier crash did not recur during that check. Extended scrolling, repeated cold launches, social flows and the opt-in Explore guard still need device coverage.

## Modular patch architecture

* Split tab removal and startup prevention. The shared catalog exposes six independent modules with IDs, descriptions, compatibility, experimental status, dependencies and conflicts. The original base allowlist still applies.
* The `remove-reels` preset selects tab removal alone. The `block-reels` preset selects all six interventions. The legacy exact-list option supports a separate `startup` token. Conflict checks cover unknown IDs, duplicate selections, cycles, incompatible presets and mixed target packages.
* All 63 nonempty combinations staged the expected methods on the approved base. Duplicate edits to one method failed. All six modules emitted independently. Regenerated DEX files matched both earlier signed configurations byte for byte.
* The signed tab-only build changed instructions in `00RE.A01` and `00RE.A05` only. Startup and viewer instructions, the reference tables and the other 31 DEX files remained intact. The clean offline build passed all 17 tests with no skips. The clean and workspace CLI JARs matched.

A separate build with navigation, startup and paging enabled passed signature and split checks and installed as an in-place update. Runtime behavior for this combination and the tab-only preset remains unverified. See the [compatibility checklist](compatibility.md).

## Repository privacy

Raw crash reports and logcat captures are excluded from new changes. Keep diagnostic summaries focused on the failing code, regression coverage and outstanding verification. Keep signing material and generated packages outside version control.
