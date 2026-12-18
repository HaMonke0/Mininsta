# Matching evidence

Fixture.fingerprint checks the static public no-argument String signature, the exact literal fixture-original, and the complete const-string / return-object opcode sequence. Label.java and its D8 output establish those signals. The DEX index and method name are irrelevant to matching. The editor separately checks matching register operands and absence of exception handlers.

Each condition is a Kotlin predicate on Candidate. Inspect owner.interfaces, method.parameterTypes, calls, strings, literals (including integer resource IDs) or contains(listOf(...)) for a contiguous opcode sequence. To find callers, compare each candidate's calls with the resolved callee. Scores count satisfied predicates. They are diagnostic only. Every alternative must be sufficient on its own. Two distinct full matches anywhere fail even when one comes from a fallback.

The [459 investigation](instagram-459.md) documents the first real Instagram targets. Instagram.kt indexes candidates by DEX string tables and signatures. Navigation.kt, Following.kt, Suggestions.kt and Feed.kt require exactly one complete match per role and verify relationships between matched methods. Record APK version and SHA-256, structural evidence, caller and resource context, negative controls and match counts per build before enabling another version.
