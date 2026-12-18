package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.*
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import com.android.tools.smali.dexlib2.immutable.reference.*

/** v0 holds the parsed item, v1 is overwritten on the next iteration and v5
 * is the unused receiver on the allowlisted base. v2-v4 and the reader stay live. */
internal fun guardHome(parser: Candidate, fields: MediaFields, allClips: Boolean,
                       rules: SuggestionRules, edits: Rewrite) {
    val body = parser.mutable()
    require(body.registerCount == 7 && parser.params().size == 1 && parser.method.accessFlags and 8 == 0)
    val start = parser.key("feed_items")
    val index = (start + 1 until parser.key("startup_prefetch_configs")).single {
        (parser.code[it].ref() as? MethodReference)?.name == "add"
    }
    val add = parser.code[index] as FiveRegisterInstruction
    val skip = body.instructions[index - 1] as BuilderInstruction21t
    val result = parser.code[index - 2] as OneRegisterInstruction
    require(add.opcode == Opcode.INVOKE_VIRTUAL && add.registerD == 0 && add.registerC == 2 &&
        result.opcode == Opcode.MOVE_RESULT_OBJECT && result.registerA == 0 &&
        (parser.code[index - 3].ref() as MethodReference).returnType == fields.media.definingClass &&
        skip.opcode == Opcode.IF_EQZ && skip.registerA == 0 && skip.codeOffset < 0 &&
        skip.target.location == (body.instructions[index + 1] as BuilderInstruction10t).target.location)
    if (rules.accounts.isNotEmpty()) suppressResponseSuggestions(parser, body, rules.accounts.first().type)
    val keep = body.newLabelForIndex(index)
    val equals = parser.calls.filter { it.definingClass == "Ljava/lang/String;" && it.name == "equals" }.distinct().single()
    val guard = HomeGuard(body, index, equals, skip.target)
    if (allClips) guard.allClips(fields, keep)
    for (path in rules.paths.asReversed()) guard.recommended(path, fields.product, rules.products)
    if (!allClips && rules.clipsSource != null) guard.reelUnit(fields.unit, rules.clipsSource)
    val units = rules.accounts + if (allClips) listOf(fields.unit) else emptyList()
    guard.units(fields.media.definingClass, units)
    edits.replace(parser, body)
}

// Consume the optional top-level payload normally. Reuse its null branch so
// the response stays in its original absent-field state without moving the reader.
private fun suppressResponseSuggestions(parser: Candidate, body: MutableMethodImplementation, type: String) {
    val start = parser.key("suggested_users")
    val index = (start + 1 until parser.key("hide_like_and_view_counts")).single {
        parser.code[it].opcode == Opcode.IPUT_OBJECT
    }
    val store = parser.code[index] as TwoRegisterInstruction
    val absent = body.instructions[index - 1] as BuilderInstruction21t
    require((store.ref() as FieldReference).type == type && store.registerA == absent.registerA &&
        absent.opcode == Opcode.IF_EQZ && absent.target.location == (body.instructions[index + 1] as BuilderInstruction20t).target.location)
    body.replaceInstruction(index - 1, BuilderInstruction20t(Opcode.GOTO_16, absent.target))
}

/** Build backwards so a failed path can jump to the next test or the original add.
 * Labels are attached to real instructions, never to offsets in rewritten code. */
private class HomeGuard(private val body: MutableMethodImplementation, private val index: Int,
                        private val equals: MethodReference, private val skip: Label) {
    private fun prepend(block: List<BuilderInstruction>) {
        block.forEachIndexed { offset, op -> body.addInstruction(index + offset, op) }
    }

    fun units(item: String, units: List<FieldReference>) = prepend(buildList {
        add(BuilderInstruction21c(Opcode.CHECK_CAST, 0, ImmutableTypeReference(item)))
        for (field in units) {
            add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 0, field))
            add(BuilderInstruction21t(Opcode.IF_NEZ, 1, skip))
        }
    })

    private fun MutableList<BuilderInstruction>.read(path: List<FieldReference>, missing: Label) {
        path.forEachIndexed { i, field ->
            add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, if (i == 0) 0 else 1, field))
            add(BuilderInstruction21t(Opcode.IF_EQZ, 1, missing))
        }
    }

    private fun MutableList<BuilderInstruction>.match(value: String, hit: Label, result: Int = 5) {
        add(BuilderInstruction31c(Opcode.CONST_STRING_JUMBO, 5, ImmutableStringReference(value)))
        add(BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 5, 1, 0, 0, 0, equals))
        add(BuilderInstruction11x(Opcode.MOVE_RESULT, result))
        add(BuilderInstruction21t(Opcode.IF_NEZ, result, hit))
    }

    fun allClips(fields: MediaFields, keep: Label) = prepend(buildList {
        read(listOf(fields.media, fields.data), keep)
        add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 1, fields.product))
        match("clips", skip, 1)
    })

    fun reelUnit(unit: FieldReference, source: FieldReference) {
        val next = body.newLabelForIndex(index)
        prepend(buildList {
            read(listOf(unit, source), next)
            for (value in recommendationSources) match(value, skip)
        })
    }

    fun recommended(path: RecommendationPath, product: FieldReference, values: List<String>) {
        val next = body.newLabelForIndex(index)
        prepend(buildList {
            read(path.media, next)
            add(BuilderInstruction22c(Opcode.IGET_OBJECT, 1, 1, product))
            for (value in values) match(value, skip)
        })
        // A connected child wins over a recommendation label on its container.
        if (path.nestedInventory != null) {
            val productCheck = body.newLabelForIndex(index)
            prepend(buildList {
                read(path.media + path.nestedInventory, productCheck)
                for (value in connectedSources) match(value, next)
            })
        }
        val checkProduct = body.newLabelForIndex(index)
        prepend(buildList {
            read(path.source, next)
            for (source in recommendationSources) match(source, checkProduct)
            add(BuilderInstruction20t(Opcode.GOTO_16, next))
        })
    }
}
