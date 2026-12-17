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
            "clips_netego", "XDTMediaDict", "product_type", "account_recs_3up", "CLIPS")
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
                        method.name == "unsafeParseFromJson" || method.returnType == "V" && params.size in 2..3 ->
                        body.instructions.any { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string in anchors }
                    else -> false
                }
                if (match) candidates.add(Candidate(name, owner, method, dex))
            }
        }
    }

    fun plan(parts: List<ReelsPart>): Rewrite {
        require(parts.isNotEmpty())
        val edits = Rewrite()
        for (part in parts) part.stage(candidates, edits)
        return edits
    }
}
