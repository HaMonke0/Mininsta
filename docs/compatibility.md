# Compatibility as of 2026-12-17

| Target | Inspection | Patch | Android runtime |
| --- | --- | --- | --- |
| org.mininsta.fixture 1.0 (1), min API 26, target 35 | Two DEX files | fixture-label passes, signed three-DEX output verified | No device attached |
| Instagram 459.1.0.56.68 (386514750), min API 28 | Supplied APKM, 32 DEX entries, three density splits | Experimental remove-reels, reviewed base SHA-256 only | No device attached |
| Other Instagram builds | No samples | Rejected until reviewed | Untested |

The tests verify a call from the rewritten getter to the injected string provider and inspect the provider literal. They also check an optional guard's branch destination. They do not prove installation, ART verification or the rendered text. The standalone CLI smoke test used a distinct local key. Re-signing produces a different identity. No compatibility with Instagram signing-dependent features is claimed.

Standalone APKs and APKM archives containing a base and density-only configuration splits are in scope. Other archive formats, code splits, missing primary DEX files, numbering gaps and oversized DEX entries are unsupported. Supply the complete APKM for this Instagram build. No resource editing or automatic installation is implemented.

## Required Instagram evidence

See [the investigation and runtime checklist](instagram-459.md). Static evidence covers two navigation lists, a startup fallback, five launch paths, two parser loops and the dedicated pager input policy. The guards cover the Home feed_items loop and Explore medias loop only. No account or device behavior has been validated. Verify shared messages, result callbacks, tab alignment, remaining viewer entry points, ordinary videos and all social flows before treating this build as supported.

## Local validation

The signed 459 set passed separate CLI verification of signatures, base DEX decoding, split identity and alignment. The post-build test reopened all four changed DEX files, checked class and method inventories, five disabled launchers, list changes, branch destinations, simulated guard outcomes and the pager policy. These checks do not execute Android or Instagram. The initial local signing attempt rejected a changed signature stamp before publication. The corrected pipeline passed unchanged-entry checks.
