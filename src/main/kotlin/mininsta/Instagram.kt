package mininsta

import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

/** Read the approved base once. Every selection stages changes against the same original methods. */
internal class InstagramIndex(apk: Apk) {
    private val candidates = mutableListOf<Candidate>()

    init {
        require(instagram459.supports(apk)) { "Unreviewed Instagram base" }
        val anchors = setOf("clips_viewer_clips_tab", "launchClipsViewer", "launchClipsViewerModal",
            "launchClipsViewerForResult", "launchClipsViewerAsModal", "one_by_two_item", "feed_items",
            "clips_netego", "XDTMediaDict", "product_type", "account_recs_3up", "CLIPS",
            "feed_recs_hide_reasons", "recommended_in_feed_recs", "feed_timeline_following",
            "main_feed_feed_switcher_feed_type", "MainFeedFragment.onCreate", "last_selected_feed_type",
            "main_feed_feed_switcher_selected_feed", "pagination_source", "clips_ifu_type")
        apk.scan { name, dex ->
            // Use DEX string tables as a cheap negative filter before decoding code items.
            val strings = dex.stringReferences.map { it.string }.toHashSet()
            val pager = "ClipsViewerFragment.onCreate:clipsViewerViewPager" in strings
            if (!pager && strings.none { it in anchors }) return@scan
            val tabs = "launchClipsViewer" in strings || "clips_viewer_clips_tab" in strings
            for (owner in dex.classes) for (method in owner.methods) {
                val body = method.implementation ?: continue
                val params = method.parameterTypes
                val match = when {
                    pager && method.returnType == "V" && params.size == 9 &&
                        "Landroid/view/View;" in params && params.contains(owner.type) -> true
                    CONFIG in params && method.returnType == "V" -> true
                    tabs && (method.returnType == LIST || params.size == 1 && params.first() == SESSION) -> true
                    method.name == "<clinit>" || method.name == "<init>" ||
                        method.name == "onCreate" || method.name == "unsafeParseFromJson" ||
                        params.size == 1 && params.first() == "Landroid/os/Bundle;" ||
                        params.size == 4 && method.returnType == "Ljava/lang/String;" ||
                        method.returnType == "V" && params.size in 2..3 ->
                        body.instructions.any { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string in anchors }
                    else -> false
                }
                if (match) candidates.add(Candidate(name, owner, method, dex))
            }
        }
    }

    fun plan(parts: List<InstagramPatch>): Rewrite {
        require(parts.isNotEmpty())
        val edits = Rewrite()
        check(parts.distinct().size == parts.size) { "Duplicate module" }
        val filters = parts.filterIsInstance<HomePart>().toSet() - HomePart.FOLLOWING
        val allClips = ReelsPart.HOME in parts
        if (HomePart.FOLLOWING in parts) following(candidates, edits)
        // One guard owns the parser even when multiple selections share it.
        if (allClips || filters.isNotEmpty()) homeFeed(candidates, edits, allClips, filters)
        for (part in parts.filterIsInstance<ReelsPart>()) part.stage?.invoke(candidates, edits)
        return edits
    }
}
