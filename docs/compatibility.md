# Android compatibility

| Target | Inspection | Patch | Android runtime |
| --- | --- | --- | --- |
| org.mininsta.fixture 1.0 (1), min API 26, target 35 | Two DEX files | fixture-label passes, signed three-DEX output verified | Runtime unverified |
| Instagram 459.1.0.56.68 (386514750), min API 28, 0.1.0 | Supplied APKM, 32 DEX entries, three density splits | Reviewed base SHA-256 only | Install, launch and tab removal passed. Explore repeatedly crashed |
| Same Instagram base, 0.1.1 default | Same package, version and signer | Original Explore DEX restored | Update, launch, resume and Explore grid passed a short check |
| Same base, 0.1.1 opt-in Explore | Same allowlist | Section guard instead of parser edits | Experimental, pending device test |
| Same base, tab-only preset | Same allowlist and signer | Two tab list edits in classes2.dex | Experimental. Runtime unverified |
| Same base, 0.3.0-alpha | Four opt-in Home modules | Combined signed set passes local checks | Android behavior unverified |
| Other Instagram builds | No samples | Rejected until reviewed | Untested |

The tests verify a call from the rewritten getter to the injected string provider and inspect the provider literal. They also check an optional guard's branch destination. They do not prove installation, ART verification or the rendered text. The standalone CLI smoke test used a distinct local key. Re-signing produces a different identity. No compatibility with Instagram signing-dependent features is claimed.

Standalone APKs and APKM archives containing a base and density-only configuration splits are in scope. Other archive formats, code splits, missing primary DEX files, numbering gaps and oversized DEX entries are unsupported. Supply the complete APKM for this Instagram build. No resource editing or automatic installation is implemented.

## 0.3.0-alpha Home selections

| ID | Effect on the reviewed paths |
| --- | --- |
| `following-only` | Select Following at Home initialization and main switcher restore. Supply its native source for standalone requests without a selection. No item removal |
| `remove-suggested-posts` | Skip known recommendation sources with a feed, multipost or carousel product |
| `remove-suggested-accounts` | Skip suggested users, top accounts, businesses and producer units and the optional response-level suggested users field |
| `remove-suggested-reels` | Skip Home Clips units marked as recommendations and recommended media with product `clips`. Leave viewer entry points and paging alone |

All four are independent. Using `reels-home` as well retains its broader filtering, including followed Clips. `block-reels` also intercepts intentional playback. Use the tab-only preset for a hidden tab with ordinary playback.

A selected native feed still depends on Instagram's available pages and server responses. The For You-only configuration, alternate Homecoming routes, explicit subpages such as Favorites, stale cached items and later client insertions can differ. The filters leave unknown media metadata alone. They do not determine follow status from an account list.

On a test device, switch to For You and restart, then check process restoration, Home reselection, pull-to-refresh, pagination and back navigation. Verify followed photos, carousels, videos and Reels, Stories and DM access, intentional profile and shared Reel playback, search and Explore. Exercise a page containing only suggestions. Compare each filter alone and the combination with tab removal. Record results without account content.

## 0.1.1 diagnostics

The 0.1.1 control restored the original `classes6.dex` and retained the previous navigation, startup, viewer, Home and paging changes. The installed base and matching density split passed integrity checks after an in-place update.

A short Android check covered launch, resume and Explore grid rendering. Feed, Direct, Search and Profile appeared without Clips. The previous crash did not recur during the check. Extended scrolling, repeated cold starts and the opt-in Explore guard still need device coverage.

## Modular selections

The earlier device results apply to the historical 0.1.1 build. The current `remove-reels` preset selects `reels-navigation` alone. It conflicts with startup, viewer, paging, Home and Explore changes, including those pulled in by the `block-reels` preset. Combine the individual IDs below for a custom selection. They have no dependencies on each other. All six are experimental on the exact reviewed base. Every combination requires a fresh build from the original archive.

| Selection | Isolated change |
| --- | --- |
| `reels-navigation` | Hide the Reels tab in default and session lists. Leave startup policy unchanged |
| `reels-startup` | Replace the Clips fallback with Feed. Other startup and deep link routes can still open Reels |
| `reels-viewer` | Intercept five void launchers. Callers waiting for a result need device checks |
| `reels-home` | Filter Clips in the Home feed parser. Cached items may remain |
| `reels-explore` | Skip empty and all-Clips sections on the reviewed renderer path. Mixed sections keep all tiles |
| `reels-paging` | Disable manual swipes on the viewer pager. Programmatic transitions may remain |

`--enable block-reels` requests all six modules. It cannot guarantee complete coverage. To reproduce the 0.1.1 device configuration, use the legacy exact selection `--enable remove-reels --reels "navigation,startup,viewer,home,paging"`. The explicit list replaces the preset. The old `navigation` token now covers two list methods and requires a separate `startup` token to request the previous fallback edit.

During device testing, confirm that a session previously configured to launch Clips still starts safely with the tab hidden. Try a shared Reel, a profile Reel, normal swipes and returning to messages. Check that regular media and social actions remain usable. Use the existing development signer and only the matching density split.

## Required Instagram evidence

See [the crash trace and runtime checklist](instagram-459.md). Repeat launch, Home scrolling, Explore loading and scrolling, tab switching and background/resume. Check that the Reels tab stays absent. Check crash-buffer timestamps and process exits after each run. Shared messages, result callbacks, tab alignment, remaining viewer entry points, ordinary videos and social flows remain unverified.

## Local validation

The original 0.1.0 signed set passed CLI verification of signatures, base DEX decoding, split identity and alignment. Its post-build test checked individual item decisions but missed the nonempty list requirement. See [progress](progress.md) for updated evidence. Static scans do not execute Android or Instagram.
