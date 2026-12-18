# MinInsta plan

1. 0.0.1 Configure Kotlin, inspect APK metadata and scan multidex.
2. 0.0.2 Resolve structural fingerprints with ambiguity checks.
3. 0.0.3 Edit bytecode and inject runtime code.
4. 0.0.4 Repackage, align, sign and verify.
5. 0.0.5 Exercise CLI against a project-owned Android fixture.
6. 0.1.0 Inspect owner-supplied Instagram builds before implementing navigation, viewer, filtering and scrolling changes. Test social regressions.
7. 0.1.1 Stabilize the Android build. Reproduce the Explore crash, isolate each Reels change, and verify in-place updates with the original development key.
8. Modular Reels patches. Expose a catalog and a shared selection validator. Keep a tab-only personal preset and a separate experimental blocking preset. Verify selected methods locally and validate Android behavior when the phone is available.
9. 0.3.0-alpha Default Home to native Following and offer separate removal of suggested posts, accounts and Reels. Validate launch, restored selection and social features on Android.

## Status on 2026-12-18

The 0.0.1–0.0.5 pipeline runs on the project fixture through signature and DEX verification. Seven JUnit tests cover the supported path and failure cases. Runtime installation and visual verification remain pending. The editor supports a narrow getter rewrite with an optional guard. Add other transformations only after proving the target's register and control-flow requirements.

Version 0.1.0 installed, launched and hid the Reels tab. Repeated crashes block that version. The failing Explore layout requires at least one tile.

0.1.1 fixed the observed crash in a short Android check. That build changed navigation, startup, viewer, Home and paging, and restored the original Explore DEX. Launch, resume and Explore grid rendering passed a short device check.

The current personal preset changes two navigation list methods only. Startup, viewer interception, swipe prevention, Home and Explore are independently selectable. All modules remain experimental. The next device pass should check launch and restore with a hidden tab, Reel playback from messages and profiles, normal viewer swiping, Home, Explore, sharing and back navigation. Then test optional interventions independently. See [compatibility](docs/compatibility.md) and [progress](docs/progress.md).

The eventual graphical patcher should render the [catalog](docs/architecture.md), show dependencies, conflicts and experimental status, and submit selected IDs to the same validation path. GUI implementation remains deferred.

The 0.3.0-alpha Home patches target the reviewed 459 base. Local DEX and package checks are separate from device acceptance. Next, exercise Following by itself after force-stop and process restoration, then each optional filter, then the combined selection with tab removal. Check Stories, messages, followed media, shared Reels, refresh, pagination and empty responses. Record UI variants and failures in the [progress log](docs/progress.md).

Package renaming, cloning and side-by-side installation are deferred to 1.0.0. Stay on Android through Reels removal.
