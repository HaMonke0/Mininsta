# Android patcher architecture

A single Kotlin/JVM module keeps the CLI installable with Gradle's application plugin. Android code is compiled separately so no Android framework dependency enters the host JVM.

## Selection and compatibility

`PatchCatalog.patches` is the shared source of IDs, descriptions, dependencies, conflicts, experimental flags and compatibility. Each entry declares package, version name, version code and DEX count. Instagram also requires the reviewed base SHA-256. A future UI can display this catalog, preview `PatchCatalog.resolve(ids)`, and submit the same IDs to `PatchCatalog.prepare(apk, ids)`. The CLI owns argument parsing. No UI state, device access or signing secrets enter the catalog.

Presets contain dependencies and contribute no bytecode. The personal `remove-reels` preset selects only `reels-navigation` and conflicts with the other five Reels modules. For custom combinations select individual modules. The experimental `block-reels` preset selects all six [modules](compatibility.md). Each can operate independently. Shared lookup evidence does not enable another patch. In particular, startup reads the default list to identify its owner, while Explore reads media schema information without editing Home.

The resolver rejects duplicate IDs, empty or unknown selections, missing references, dependency cycles, cross-package combinations and conflicts in either direction after expanding dependencies. Shared dependencies run once. Every resolved entry must match the input before target discovery. The Instagram index scans the original once. Selected modules stage method bodies in a shared `Rewrite`. Following.kt resolves the native selection separately. Suggestions.kt derives the enabled fields and product types. HomeGuard.kt combines all Home filters and the existing `reels-home` behavior into one parser replacement, independent of selection order. A second edit to the same method fails. Distinct edits in the same DEX are emitted together after every selected target has passed validation. A check stops before emission and a dry run stops before rebuilding or signing.

## Transformation and output

* Apk.kt checks ZIP structure and reads package/version with aapt. It hashes the file, records resources and libraries, and opens standard contiguous classes*.dex entries one at a time. A matched method retains its backing DEX. Each DEX is limited to 256 MiB.
* Dex.kt exposes method, class, instruction, literal and reference data. resolve considers the union of complete matches. redirect supports only a verified public static constant-string getter with no handlers. It reuses the register already written by the getter. An optional boolean guard branches to the original code. DexPool rewrites that DEX alone.
* Patches.kt defines compatibility, dependency ordering and the fixture. The fixture checks the extension descriptor against every input DEX. A new secondary DEX supplies the fixture runtime class on API 26+. Reels modules inject no runtime extension.
* Signing.kt and Apk.kt rebuild, align, sign, verify and compare outputs. Unchanged ZIP entries retain their contents and compression methods. Deflated bytes can differ. Old signature entries are removed. A new destination is required and temporary files are cleaned in a finally block.

* Bundle.kt accepts a base with density-only configuration splits. It checks original signatures, package and version code, rejects executable split content and publishes a new directory only after signing and verifying each member. The original source stamp belongs to the old signer and is excluded from unchanged-entry checks.
* Instagram.kt builds the candidate index. Navigation.kt resolves tab construction, startup, viewer launch and pager policy separately. Feed.kt correlates serializer and parser fields. Explore.kt protects section layout. See [the register and branch analysis](instagram-459.md). Only the viewer module replaces void launchers. It retains their register counts and signatures while discarding obsolete handler ranges and debug addresses. Insertions retain dexlib2 labels.

Arbitrary register allocation, exception-region surgery, non-density splits and full ART verification remain outside the tested path. Treat APKs as trusted local inputs. No APK upload, account access or network client is part of the CLI.
