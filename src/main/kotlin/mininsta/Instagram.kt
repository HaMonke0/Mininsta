package mininsta

import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

object RemoveReels : Patch {
    override val id = "remove-reels"
    override val description = "Experimental Instagram Clips navigation, viewer and feed guards"

    override fun prepare(apk: Apk): () -> Map<String, ByteArray> {
        require(apk.pkg == "com.instagram.android") { "Requires Instagram for Android" }
        require(apk.hash == "93d2332d371c223c2278c681afa9cb77a553859a9e62c8c323ad0dc6603b7f12") {
            "Unreviewed base APK. Revalidate parser and register layouts before enabling this build."
        }
        val candidates = mutableListOf<Candidate>()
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
        val edits = Rewrite()
        navigation(candidates, edits)
        viewer(candidates, edits)
        feed(candidates, edits)
        paging(candidates, edits)
        return { edits.emit() }
    }
}
