package mininsta

val instagram459 = Compatibility("com.instagram.android", "459.1.0.56.68", 386514750, 32,
    "93d2332d371c223c2278c681afa9cb77a553859a9e62c8c323ad0dc6603b7f12")

sealed interface InstagramPatch : Patch {
    override val compatibility get() = instagram459
}

enum class ReelsPart(
    val key: String,
    override val description: String,
    internal val stage: ((List<Candidate>, Rewrite) -> Unit)?
) : InstagramPatch {
    NAVIGATION("navigation", "Hide the dedicated Reels tab in default and session lists", ::navigation),
    STARTUP("startup", "Use Feed for the Clips startup fallback", ::startup),
    VIEWER("viewer", "Intercept five Reels launch routes, including result callbacks", ::viewer),
    PAGING("paging", "Disable manual swipes in the Reels viewer", ::paging),
    HOME("home", "Filter Clips items from the Home feed parser", null),
    EXPLORE("explore", "Skip empty and all-Clips Explore sections, keeping mixed grids intact", ::exploreFeed);

    override val id = "reels-$key"
}

enum class HomePart(override val id: String, override val description: String) : InstagramPatch {
    FOLLOWING("following-only", "Default Home and restored feed selection to native Following"),
    POSTS("remove-suggested-posts", "Skip recommended Home posts and carousels"),
    ACCOUNTS("remove-suggested-accounts", "Skip Home account suggestions"),
    REELS("remove-suggested-reels", "Skip Home Reel suggestions, keeping ordinary Reel playback")
}

val RemoveReels = Preset("remove-reels", "Personal preset, hide only the Reels tab", instagram459,
    listOf(ReelsPart.NAVIGATION.id),
    ReelsPart.entries.filter { it != ReelsPart.NAVIGATION }.map { it.id }.toSet())

val BlockReels = Preset("block-reels", "Enable all reviewed Reels interceptions. Some routes can remain",
    instagram459, ReelsPart.entries.map { it.id })

/** Entry point shared by the CLI and future selection UIs. */
object PatchCatalog {
    val patches: List<Patch> = listOf(Fixture, RemoveReels, BlockReels) + ReelsPart.entries + HomePart.entries

    fun resolve(enabled: List<String>): List<Patch> = order(patches, enabled)

    fun prepare(apk: Apk, enabled: List<String>): () -> Map<String, ByteArray> {
        val plan = resolve(enabled)
        for (patch in plan) {
            require(patch.compatibility.supports(apk)) {
                "Unsupported build for ${patch.id}. Expected ${patch.compatibility}"
            }
        }
        println("Resolved patches: " + plan.joinToString { it.id })
        if (plan.any { it.experimental }) println("Experimental selection. Android verification required.")
        if (Fixture in plan) return Fixture.prepare(apk)
        val edits = InstagramIndex(apk).plan(plan.filterIsInstance<InstagramPatch>())
        return edits::emit
    }
}
