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

## 0.3.0-alpha Following-only Home, 2026-12-18

* Added `following-only` for the reviewed 459 base. Four methods select the native Following enum, default the last-choice reader, handle a missing Home page and retain the Following request source. This selection alone does not touch the Home item loop. See the [matching and bytecode evidence](instagram-459.md).
* Added independent `remove-suggested-posts`, `remove-suggested-accounts` and `remove-suggested-reels` options. All three share one parser rewrite with the broader legacy `reels-home`. The dedicated Clips unit has its own inventory source. The narrower option keeps connected and unclassified units. No new patch changes viewer or navigation methods.
* The workspace clean task could not remove an existing Gradle HTML report. A fresh ignored local source copy passed offline `clean test installDist` with 19 tests and zero skips. The workspace and clean CLI JARs matched. All 15 Home selections resolved to their expected methods. Tests re-decoded single and combined edits and exercised source, product, account, null, connected, Story and Reel cases. Duplicate enum matches failed. The 63 existing Reels combinations and previous signed DEX comparisons passed. A CLI dry run with all ten modules prepared 15 methods across four DEX files.
* Verified the original archive and three density splits. The four Home patches together passed signing, alignment, DEX decoding, split validation and a separate CLI verify with a disposable test signer. Test base SHA-256 was `28ec5670ab126a2ec28586cb68b771891861c841b1eb8d608204a9d8a267a918`. This is a local validation artifact only. In-place device testing requires rebuilding with the existing development signer.
* Thirty DEX entries matched the original byte for byte. Of 87,239 methods compared in the other two, instruction changes were confined to `03bh.A01`, `03cb.A00`, `03bx.unsafeParseFromJson`, `02pW.onCreate` and `02rL.A02`. The allowlist and both Reels presets are unchanged.

No device was listed by adb during the initial build. Cold launch and restore, native feed availability, Stories, DMs, followed media, shared Reel playback, pagination, all-suggestion pages and prolonged stability remain unverified. A For You-only pager can bypass the selector. See the [device checklist and coverage limits](compatibility.md).

### 0.3.0-alpha in-place phone check

The installed base and xxhdpi split matched the previous navigation, startup and paging build. Kept all three options and added Following plus all three suggestion filters. The development-signed build passed CLI verification. ADB updated only Instagram in place. Both installed APK hashes matched the verified files. The new base SHA-256 is `26a390cfe13cf5a80656ac20cc08fa816c705637fbe1a67f22f3aad83cb88430`.

Android reported successful warm and cold starts of InstagramMainActivity, taking 327 ms and 639 ms respectively. The main process stayed alive for six seconds after each launch. Testing stopped there. No screen or account content was inspected. Feed selection, filtering, social features and longer-term stability remain unverified.

## Repository privacy

Raw crash reports and logcat captures are excluded from new changes. Keep diagnostic summaries focused on the failing code, regression coverage and outstanding verification. Keep signing material and generated packages outside version control.
