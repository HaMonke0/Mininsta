package mininsta

import java.io.File
import kotlin.test.*

internal fun combinations(): List<List<ReelsPart>> {
    val parts = ReelsPart.entries
    return (1 until (1 shl parts.size)).map { mask ->
        parts.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
    }
}

class CatalogTest {
    @Test fun completeMetadataAndExactPresets() {
        val patches = PatchCatalog.patches
        assertEquals(patches.size, patches.map { it.id }.distinct().size)
        assertTrue(patches.all { it.id.isNotBlank() && it.description.isNotBlank() })
        assertTrue(patches.filter { it != Fixture }.all { it.experimental && it.compatibility == instagram459 })
        assertEquals(listOf(ReelsPart.NAVIGATION, RemoveReels), PatchCatalog.resolve(listOf("remove-reels")))
        assertEquals(ReelsPart.entries + BlockReels, PatchCatalog.resolve(listOf("block-reels")))
        assertEquals(ReelsPart.entries + BlockReels, PatchCatalog.resolve(listOf("block-reels", "reels-home")))
    }

    @Test fun allIndependentSelections() {
        assertEquals(63, combinations().size)
        for (parts in combinations()) {
            assertEquals(parts, PatchCatalog.resolve(parts.map { it.id }))
            assertEquals(parts.reversed(), PatchCatalog.resolve(parts.reversed().map { it.id }))
        }
    }

    @Test fun conflictsIncludeTransitiveAndReverseDeclarations() {
        for (bad in listOf(emptyList(), listOf("unknown"), listOf("reels-home", "reels-home"),
            listOf("fixture-label", "reels-startup"), listOf("remove-reels", "block-reels"),
            listOf("reels-viewer", "remove-reels"), listOf("remove-reels", "reels-startup"))) {
            assertFailsWith<IllegalArgumentException> { PatchCatalog.resolve(bad) }
        }
        val dangling = RemoveReels.copy(conflicts = setOf("missing"))
        assertFailsWith<IllegalArgumentException> { order(listOf(dangling, ReelsPart.NAVIGATION), listOf(dangling.id)) }
    }

    @Test fun unsupportedBuildFailsBeforeDexAccess() {
        val apk = Apk(File("absent.apk"), instagram459.packageName,
            "package: name='com.instagram.android' versionCode='386514750' versionName='459.1.0.56.68'",
            (1..32).map(::dexName), emptyList(), emptyList(), requireNotNull(instagram459.baseSha256))
        assertTrue(instagram459.supports(apk))
        for (bad in listOf(apk.copy(hash = "unknown"), apk.copy(pkg = "other"),
            apk.copy(metadata = apk.metadata.replace("386514750", "386514751")), apk.copy(dex = apk.dex.drop(1)))) {
            for (part in ReelsPart.entries + HomePart.entries) {
                assertFailsWith<IllegalArgumentException> { PatchCatalog.prepare(bad, listOf(part.id)) }
            }
        }
    }
}
