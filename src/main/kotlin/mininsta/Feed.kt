package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.*
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference

private fun Candidate.key(name: String) = code.indices.single { (code[it].ref() as? StringReference)?.string == name }

// The serializer reads a field, tests it for null and then emits the wire key.
private fun Candidate.serialized(name: String): FieldReference {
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

internal fun feed(candidates: List<Candidate>, edits: Rewrite) {
    val serializer = candidates.unique("Home item serializer") {
        method.returnType == "V" && params().size == 2 && "media_or_ad" in strings && "clips_netego" in strings
    }
    val media = serializer.serialized("media_or_ad")
    val unit = serializer.serialized("clips_netego")
    require(unit.type == "Lcom/instagram/api/schemas/ClipsNetego;" && unit.definingClass == media.definingClass)
    val model = candidates.unique("Media model") {
        owner.type == media.type && method.name == "<init>" && "XDTMediaDict" in strings
    }
    val dict = candidates.unique("Product serializer") {
        method.returnType == "V" && params().size == 3 && params()[1] in model.params() &&
            "product_type" in strings && "visual_discovery_eligibility" in strings
    }.serialized("product_type")
    require(dict.type == "Ljava/lang/String;")
    val data = model.owner.fields.single { it.type == dict.definingClass && it.accessFlags and 1 != 0 }
    val product = candidates.unique("Clips product enum") {
        method.name == "<clinit>" && owner.type.endsWith("/ProductType;") &&
            strings.containsAll(listOf("CLIPS", "clips", "FEED", "feed", "STORY", "carousel_container"))
    }
    require(product.key("clips") + 1 == product.key("CLIPS"))
    val home = candidates.unique("Home feed parser") {
        method.name == "unsafeParseFromJson" && strings.containsAll(listOf("feed_items", "more_available",
            "next_max_id", "pull_to_refresh_window_ms")) && calls.any { it.returnType == media.definingClass }
    }
    guardList(home, "feed_items", unit, listOf(media), data, dict, edits)
    val grid = candidates.unique("Discovery grid parser") {
        method.name == "unsafeParseFromJson" && strings.containsAll(listOf("medias", "one_by_two_item", "fill_items", "nested_sections"))
    }
    val tile = candidates.unique("Discovery tile parser") {
        method.name == "unsafeParseFromJson" && strings.containsAll(listOf("media_or_ad", "account_recs_3up", "clips", "media")) &&
            grid.references.filterIsInstance<FieldReference>().any { it.type == owner.type }
    }
    guardList(grid, "medias", tile.parsed("clips"), listOf(tile.parsed("media"), tile.parsed("media_or_ad")), data, dict, edits)
}

/** Reuse the parser's skip-null edge before add(). The item stays in v0 and the loop
 * overwrites v1 before reading it again. The reviewed instance parsers never read this. */
private fun guardList(parser: Candidate, key: String, unit: FieldReference, media: List<FieldReference>,
                      data: FieldReference, product: FieldReference, edits: Rewrite) {
    require(media.all { it.definingClass == unit.definingClass && it.type == data.definingClass })
    val body = parser.mutable()
    val scratch = body.registerCount - 2
    require(scratch in 4..5 && parser.params().size == 1 && parser.method.accessFlags and 8 == 0)
    val start = parser.key(key)
    val index = (start + 1 until parser.code.size).first { (parser.code[it].ref() as? MethodReference)?.name == "add" }
    val add = parser.code[index] as FiveRegisterInstruction
    val skip = body.instructions[index - 1] as BuilderInstruction21t
    require(index - start < 35 && add.registerD == 0 && add.registerC in 2..3 &&
        skip.opcode == Opcode.IF_EQZ && skip.registerA == 0 && skip.codeOffset < 0)
    val keep = body.newLabelForIndex(index)
    val equals = parser.calls.first { it.definingClass == "Ljava/lang/String;" && it.name == "equals" }
    val checks = mutableListOf<BuilderInstruction>()
    checks.add(BuilderInstruction21c(Opcode.CHECK_CAST, 0,
        com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference(unit.definingClass)))
    checks.add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 0, unit))
    checks.add(BuilderInstruction21t(Opcode.IF_NEZ, 1, skip.target))
    val prefix = checks.toList()
    for (field in media.asReversed()) {
        val prior = body.newLabelForIndex(index)
        checks.clear()
        checks.add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 0, field))
        val next = prior
        checks.add(BuilderInstruction21t(Opcode.IF_EQZ, 1, next))
        checks.add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 1, data))
        checks.add(BuilderInstruction21t(Opcode.IF_EQZ, 1, keep))
        checks.add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 1, product))
        checks.add(BuilderInstruction31c(Opcode.CONST_STRING_JUMBO, scratch, ImmutableStringReference("clips")))
        checks.add(BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, scratch, 1, 0, 0, 0, equals))
        checks.add(BuilderInstruction11x(Opcode.MOVE_RESULT, 1))
        checks.add(BuilderInstruction21t(Opcode.IF_NEZ, 1, skip.target))
        checks.forEachIndexed { offset, op -> body.addInstruction(index + offset, op) }
    }
    prefix.forEachIndexed { offset, op -> body.addInstruction(index + offset, op) }
    edits.replace(parser, body)
}
