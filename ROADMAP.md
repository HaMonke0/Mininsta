# MinInsta plan

1. 0.0.1 Configure Kotlin, inspect APK metadata and scan multidex.
2. 0.0.2 Resolve structural fingerprints with ambiguity checks.
3. 0.0.3 Edit bytecode and inject runtime code.
4. 0.0.4 Repackage, align, sign and verify.
5. 0.0.5 Exercise CLI against a project-owned Android fixture.
6. 0.1.0 Inspect owner-supplied Instagram builds before implementing navigation, viewer, filtering and scrolling changes. Test social regressions.

## Status on 2026-12-17

The 0.0.1–0.0.5 pipeline runs on the project fixture through signature and DEX verification. Seven JUnit tests cover the supported path and failure cases. Runtime installation and visual verification remain pending. The editor supports a narrow getter rewrite with an optional guard. Add other transformations only after proving the target's register and control-flow requirements.

0.1.0 is experimental on the reviewed 459.1.0.56.68 APKM. Navigation, launcher, parser and paging edits are in place. Device verification, uncovered routes, alternate feed formats and regression checks remain open. See docs/compatibility.md for the checklist. Suggested content, Following-only feed, settings, GUI work and iOS are deferred.
