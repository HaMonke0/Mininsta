# Adding a patch

1. Implement Patch with a stable id, description and dependency IDs. Register it in Main.kt. Duplicate IDs, unknown dependencies and cycles must fail.
2. In prepare check package, version constraints and runtime prerequisites. Resolve every required target using independent signals. Reject unsupported code before writing.
3. Return a closure producing entry names and bytes. Use dexlib2 locations and labels for branches. Preserve signatures, annotations, exception ranges and incoming registers or reject the shape. Use a fresh extension descriptor and check for collisions.
4. Test missing and ambiguous matches, conflicting edits, dry runs, failure cleanup, signing and tampering. Inspect the new DEX and verify expected calls. Exercise the app on Android before claiming runtime support.

For Reels, collect evidence for navigation first, then viewer routes, type-specific filtering, alternate entry points and paging. Include negative controls for ordinary videos and Stories. Preserve shared messages and unrelated navigation. Never infer content type from video alone.
