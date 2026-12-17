# Android patcher architecture

A single Kotlin/JVM module keeps the CLI installable with Gradle's application plugin. Android code is compiled separately so no Android framework dependency enters the host JVM.

* Apk.kt checks ZIP structure and reads package/version with aapt. It hashes the file, records resources and libraries, and opens standard contiguous classes*.dex entries one at a time. A matched method retains its backing DEX. Each DEX is limited to 256 MiB.
* Dex.kt exposes method, class, instruction, literal and reference data. resolve considers the union of complete matches. redirect supports only a verified public static constant-string getter with no handlers. It reuses the register already written by the getter. An optional boolean guard branches to the original code. DexPool rewrites that DEX alone.
* Patches.kt orders dependencies, validates the fixture and checks the extension descriptor against every input DEX. A new secondary DEX supplies the runtime class. This relies on native multidex on the sample's API 26 minimum.
* Main.kt prepares all patches before executing any. Conflicting replacements fail. Rebuilding streams unchanged ZIP entries and preserves compression methods, times and available metadata while removing old signature entries. Deflated bytes can differ. The tool aligns, signs, verifies, reopens and compares replacements before moving the file within the destination filesystem. No overwrite is requested. Temporary files are cleaned in a finally block.

* Bundle.kt accepts a base with density-only configuration splits. It checks original signatures, package and version code, rejects executable split content and publishes a new directory only after signing and verifying each member. The original source stamp belongs to the old signer and is excluded from unchanged-entry checks.
* Instagram.kt checks the reviewed base digest and builds a candidate index. Navigation.kt resolves tab construction, startup, viewer launch and pager policy. Feed.kt correlates serializer and parser fields. Rewrite.kt groups replacements by DEX and rebuilds each affected file once. A void launcher replacement retains its register count and signature while discarding obsolete handler ranges and debug addresses. Insertions retain dexlib2 labels.

Arbitrary register allocation, exception-region surgery, non-density splits and full ART verification remain outside the tested path. Treat APKs as trusted local inputs. No APK upload, account access or network client is part of the CLI.
