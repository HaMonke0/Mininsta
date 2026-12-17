package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderInstruction
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference

/** Never thin a layout's indexed tiles. The reviewed renderer already returns null
 * for a missing list and the caller skips null sections. Reuse that edge only for
 * an empty list or a section consisting entirely of positively identified Clips. */
internal fun guardExplore(grid: Candidate, medias: FieldReference, clips: FieldReference,
                          media: List<FieldReference>, data: FieldReference, product: FieldReference,
                          edits: Rewrite) {
    val tile = clips.definingClass
    require(media.size == 2 && media.distinct().size == 2 &&
        media.all { it.definingClass == tile && it.type == data.definingClass })
    val renderer = grid.source.classes.flatMap { owner ->
        owner.methods.filter {
            it.returnType == "Ljava/lang/Object;" && it.parameterTypes.size == 10 &&
                it.parameterTypes[0] == SESSION && it.parameterTypes[1] == tile
        }.map { Candidate(grid.dex, owner, it, grid.source) }
    }.unique("Explore section renderer") {
        references.contains(medias) && code.any { it.opcode == Opcode.PACKED_SWITCH } &&
            calls.any { it.definingClass == LIST && it.name == "iterator" }
    }
    val body = renderer.mutable()
    require(body.registerCount == 45 && body.tryBlocks.isEmpty())
    val index = renderer.code.indices.single { renderer.code[it].ref() == medias }
    val load = body.instructions[index] as BuilderInstruction22c
    val missing = body.instructions[index + 1] as BuilderInstruction21t
    val exit = missing.target.location.instruction as BuilderInstruction11x
    val zero = body.instructions.first() as BuilderInstruction21s
    require(load.opcode == Opcode.IGET_OBJECT && load.registerA == 7 && load.registerB == 3 &&
        missing.opcode == Opcode.IF_EQZ && missing.registerA == 7 &&
        exit.opcode == Opcode.RETURN_OBJECT && exit.registerA == 16 &&
        zero.opcode == Opcode.CONST_16 && zero.registerA == 16 && zero.narrowLiteral == 0)

    // At this exact SHA-pinned site v7 is the non-null list. Layout setup
    // overwrites v10 and v8 immediately and v5/v6 before their next read.
    // Keep v0..v4, v7, v9, v16 (null) and all parameter registers intact.
    var position = index + 2
    val keep = body.newLabelForIndex(position)
    fun insert(op: BuilderInstruction) = body.addInstruction(position++, op)
    fun invoke(owner: String, name: String, receiver: Int) {
        val call = renderer.calls.first { it.definingClass == owner && it.name == name && it.parameterTypes.isEmpty() }
        insert(BuilderInstruction35c(Opcode.INVOKE_INTERFACE, 1, receiver, 0, 0, 0, 0, call))
    }
    invoke(LIST, "iterator", 7)
    insert(BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 5))
    invoke("Ljava/util/Iterator;", "hasNext", 5)
    val loop = body.newLabelForIndex(position - 1)
    insert(BuilderInstruction11x(Opcode.MOVE_RESULT, 8))
    insert(BuilderInstruction21t(Opcode.IF_EQZ, 8, missing.target))
    invoke("Ljava/util/Iterator;", "next", 5)
    insert(BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 6))
    insert(BuilderInstruction21t(Opcode.IF_EQZ, 6, keep))
    insert(BuilderInstruction21c(Opcode.CHECK_CAST, 6, ImmutableTypeReference(tile)))
    insert(BuilderInstruction22c(Opcode.IGET_OBJECT, 8, 6, clips))
    insert(BuilderInstruction21t(Opcode.IF_NEZ, 8, loop))
    insert(BuilderInstruction22c(Opcode.IGET_OBJECT, 8, 6, media.first()))
    val primary = position
    insert(BuilderInstruction22c(Opcode.IGET_OBJECT, 8, 6, media.last()))
    insert(BuilderInstruction21t(Opcode.IF_EQZ, 8, keep))
    insert(BuilderInstruction22c(Opcode.IGET_OBJECT, 8, 8, data))
    val inspect = body.newLabelForIndex(position - 1)
    body.addInstruction(primary, BuilderInstruction21t(Opcode.IF_NEZ, 8, inspect))
    position++
    insert(BuilderInstruction21t(Opcode.IF_EQZ, 8, keep))
    insert(BuilderInstruction22c(Opcode.IGET_OBJECT, 8, 8, product))
    insert(BuilderInstruction31c(Opcode.CONST_STRING_JUMBO, 10, ImmutableStringReference("clips")))
    val equals = grid.calls.first { it.definingClass == "Ljava/lang/String;" && it.name == "equals" }
    insert(BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 10, 8, 0, 0, 0, equals))
    insert(BuilderInstruction11x(Opcode.MOVE_RESULT, 8))
    insert(BuilderInstruction21t(Opcode.IF_NEZ, 8, loop))
    edits.replace(renderer, body)
}
