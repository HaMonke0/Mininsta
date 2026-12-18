package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

internal fun Candidate.key(name: String) = code.indices.single { (code[it].ref() as? StringReference)?.string == name }

// The serializer reads a field, tests it for null and then emits the wire key.
internal fun Candidate.serialized(name: String): FieldReference {
    val index = key(name)
    val load = code[index - 2]
    require(load.opcode == Opcode.IGET_OBJECT && code[index - 1].opcode == Opcode.IF_EQZ)
    require((load as OneRegisterInstruction).registerA == (code[index - 1] as OneRegisterInstruction).registerA)
    return load.ref() as FieldReference
}

private fun Candidate.parsed(name: String): FieldReference {
    val block = code.drop(key(name) + 1).takeWhile { it.ref() !is StringReference }
    return block.single { it.opcode == Opcode.IPUT_OBJECT }.ref() as FieldReference
}

internal data class MediaFields(val media: FieldReference, val unit: FieldReference,
                               val data: FieldReference, val product: FieldReference,
                               val itemWriter: Candidate, val dictWriter: Candidate)

private fun mediaFields(candidates: List<Candidate>): MediaFields {
    val serializer = candidates.unique("Home item serializer") {
        method.returnType == "V" && params().size == 2 && "media_or_ad" in strings && "clips_netego" in strings
    }
    val media = serializer.serialized("media_or_ad")
    val unit = serializer.serialized("clips_netego")
    require(unit.type == "Lcom/instagram/api/schemas/ClipsNetego;" && unit.definingClass == media.definingClass)
    val model = candidates.unique("Media model") {
        owner.type == media.type && method.name == "<init>" && "XDTMediaDict" in strings
    }
    val dictWriter = candidates.unique("Product serializer") {
        method.returnType == "V" && params().size == 3 && params()[1] in model.params() &&
            "product_type" in strings && "visual_discovery_eligibility" in strings
    }
    val dict = dictWriter.serialized("product_type")
    require(dict.type == "Ljava/lang/String;")
    val data = model.owner.fields.single { it.type == dict.definingClass && it.accessFlags and 1 != 0 }
    val product = candidates.unique("Clips product enum") {
        method.name == "<clinit>" && owner.type.endsWith("/ProductType;") &&
            strings.containsAll(listOf("CLIPS", "clips", "FEED", "feed", "STORY", "carousel_container"))
    }
    require(product.key("clips") + 1 == product.key("CLIPS"))
    return MediaFields(media, unit, data, dict, serializer, dictWriter)
}

internal fun homeFeed(candidates: List<Candidate>, edits: Rewrite, allClips: Boolean, filters: Set<HomePart>) {
    val fields = mediaFields(candidates)
    val media = fields.media
    val home = candidates.unique("Home feed parser") {
        method.name == "unsafeParseFromJson" && strings.containsAll(listOf("feed_items", "more_available",
            "next_max_id", "pull_to_refresh_window_ms")) && calls.any { it.returnType == media.definingClass }
    }
    val rules = suggestionRules(candidates, fields, filters)
    guardHome(home, fields, allClips, rules, edits)
}

internal fun exploreFeed(candidates: List<Candidate>, edits: Rewrite) {
    val (_, _, data, dict) = mediaFields(candidates)
    val grid = candidates.unique("Discovery grid parser") {
        method.name == "unsafeParseFromJson" && strings.containsAll(listOf("medias", "one_by_two_item", "fill_items", "nested_sections"))
    }
    val tile = candidates.unique("Discovery tile parser") {
        method.name == "unsafeParseFromJson" && strings.containsAll(listOf("media_or_ad", "account_recs_3up", "clips", "media")) &&
            grid.references.filterIsInstance<FieldReference>().any { it.type == owner.type }
    }
    val medias = grid.parsed("medias")
    require(medias.type == LIST)
    guardExplore(grid, medias, tile.parsed("clips"), listOf(tile.parsed("media"), tile.parsed("media_or_ad")),
        data, dict, edits)
}
