package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.*
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

private const val STRING = "Ljava/lang/String;"
private const val BUNDLE = "Landroid/os/Bundle;"

private fun Candidate.siblings() = owner.methods.map { Candidate(dex, owner, it, source) }

/** The switcher uses the enum name for saved state, a separate value for requests
 * and a third for tracking. Only reuse the existing FOLLOWING constructor group. */
internal fun following(candidates: List<Candidate>, edits: Rewrite) {
    val types = candidates.unique("Home feed types") {
        method.name == "<clinit>" && owner.superclass == "Ljava/lang/Enum;" &&
            strings.containsAll(listOf("BLENDED_FOR_YOU", "FOLLOWING", "following", "Following_Feed",
                "feed_timeline_following", "RECENTS", "Favorites_Feed"))
    }
    val following = types.enumValue("FOLLOWING")
    val blended = types.enumValue("BLENDED_FOR_YOU")
    val type = following.type
    for (token in listOf("following", "Following_Feed", "feed_timeline_following")) {
        require(types.enumValue(token) == following)
    }
    val lookup = candidates.unique("Home page argument") {
        method.returnType == type && params() == listOf(BUNDLE) &&
            "main_feed_feed_switcher_feed_type" in strings && calls.count { it.name == "contains" } == 2
    }
    val selector = lookup.siblings().unique("Initial and restored Home selection") {
        method.returnType == type && params() == List(4) { STRING } + "Z" && strings == listOf("FOLLOWING") &&
            calls.count { it.definingClass == type && it.returnType == type } == 3 &&
            calls.count { it.name == "contains" } == 3 && code.any { it.ref() == blended }
    }
    candidates.unique("Home switcher restore") {
        method.name == "onCreate" && params() == listOf(BUNDLE) &&
            strings.containsAll(listOf("main_feed_feed_switcher_selected_feed",
                "main_feed_feed_switcher_selected_following_feed")) && selector.method in calls &&
            code.any { it.ref() == following }
    }
    val home = candidates.unique("Standalone Home creation") {
        method.name == "onCreate" && params() == listOf(BUNDLE) && method.returnType == "V" &&
            strings.containsAll(listOf("MainFeedFragment.onCreate", "arg_feed_tracking_name",
                "MainFeedFragment.onCreate:startFeedLoadFlow")) && lookup.method in calls
    }
    val prefs = candidates.unique("Home selection preferences") {
        method.name == "<init>" && params() == listOf(SESSION) &&
            strings.containsAll(listOf("home_npf_last_known_state", "last_selected_feed_type"))
    }
    val getter = prefs.siblings().unique("Last selected feed reader") {
        method in home.calls && params().isEmpty() && method.returnType == STRING &&
            code.count { it.opcode == Opcode.RETURN_OBJECT } == 2 &&
            code.last { it.opcode == Opcode.CHECK_CAST }.ref().toString() == STRING
    }
    val request = candidates.unique("Main feed pagination source") {
        params() == listOf(SESSION, STRING, "Z", "Z") && method.returnType == STRING &&
            "pagination_source" in strings && getter.method in calls &&
            calls.any { it.definingClass == type && it.returnType == type }
    }

    // Reuse the selector's own terminal load and return. This resolver is shared
    // by priming and page restoration. The page decoder and live picker stay intact.
    val tail = selector.code.takeLast(2)
    require(tail.first().opcode == Opcode.SGET_OBJECT && tail.first().ref() == following &&
        tail.last().opcode == Opcode.RETURN_OBJECT && tail.all { (it as OneRegisterInstruction).registerA == 1 })
    val name = selector.references.filterIsInstance<StringReference>().single()
    val selection = selector.constantResult(1, BuilderInstruction21c(Opcode.SGET_OBJECT, 1, following))
    val preference = getter.constantResult(0, BuilderInstruction31c(Opcode.CONST_STRING_JUMBO, 0, name))

    // A standalone fragment has no switcher page argument. Supply the enum only
    // for that null result. Existing pages (including Favorites) keep their identity.
    val branch = home.code.indices.single { home.code[it].ref() == lookup.method } + 2
    val fragment = home.mutable()
    val result = home.code[branch - 1] as OneRegisterInstruction
    val reg = result.registerA
    val test = fragment.instructions[branch] as BuilderInstruction21t
    val read = home.code[branch + 1] as TwoRegisterInstruction
    require(result.opcode == Opcode.MOVE_RESULT_OBJECT && test.opcode == Opcode.IF_EQZ &&
        test.registerA == reg && test.codeOffset > 0 && read.opcode == Opcode.IGET_OBJECT &&
        read.registerB == reg && (read.ref() as FieldReference).definingClass == type)
    val selected = fragment.newLabelForIndex(branch + 1)
    fragment.replaceInstruction(branch, BuilderInstruction21t(Opcode.IF_NEZ, reg, selected))
    fragment.addInstruction(branch + 1, BuilderInstruction21c(Opcode.SGET_OBJECT, reg, following))

    val equals = selector.calls.single { it.definingClass == STRING && it.name == "equals" }
    val pagination = request.defaultSource(following, equals)
    edits.replace(selector, selection)
    edits.replace(getter, preference)
    edits.replace(home, fragment)
    edits.replace(request, pagination)
}

private fun Candidate.constantResult(register: Int, load: BuilderInstruction): MutableMethodImplementation {
    val body = requireNotNull(method.implementation)
    require(body.tryBlocks.isEmpty() && register < body.registerCount)
    return MutableMethodImplementation(body.registerCount).apply {
        addInstruction(load)
        addInstruction(BuilderInstruction11x(Opcode.RETURN_OBJECT, register))
    }
}

/** The first flag distinguishes explicit switcher pages. A source-less standalone
 * request must use the same enum field as the native saved-choice path, including
 * before fragment creation. Leave other sources and switcher pages alone. */
private fun Candidate.defaultSource(following: FieldReference, equals: MethodReference): MutableMethodImplementation {
    val body = mutable()
    require(method.accessFlags and 8 != 0 && body.registerCount == 7 &&
        method.implementation!!.tryBlocks.isEmpty())
    val first = body.instructions.first() as BuilderInstruction21t
    require(first.opcode == Opcode.IF_NEZ && first.registerA == 5)
    val field = code.single { it.opcode == Opcode.IGET_OBJECT && (it.ref() as FieldReference).definingClass == following.type }
    require(field is TwoRegisterInstruction && field.registerA == 4 && field.registerB == 0 &&
        (field.ref() as FieldReference).type == STRING)
    // The original non-switcher path can replace even an explicit Following
    // value with a null map lookup. Keep that value across refreshes as well.
    // v0 and v1 are locals, both dead on entry to the original instructions.
    val original = body.newLabelForIndex(0)
    body.addInstruction(0, BuilderInstruction11x(Opcode.RETURN_OBJECT, 0))
    val useFollowing = body.newLabelForIndex(0)
    body.addInstruction(0, BuilderInstruction21t(Opcode.IF_NEZ, 5, original))
    body.addInstruction(1, BuilderInstruction21c(Opcode.SGET_OBJECT, 0, following))
    body.addInstruction(2, BuilderInstruction22c(Opcode.IGET_OBJECT, 0, 0, field.ref()!!))
    body.addInstruction(3, BuilderInstruction21t(Opcode.IF_EQZ, 4, useFollowing))
    body.addInstruction(4, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 4, 0, 0, 0, equals))
    body.addInstruction(5, BuilderInstruction11x(Opcode.MOVE_RESULT, 1))
    body.addInstruction(6, BuilderInstruction21t(Opcode.IF_EQZ, 1, original))
    return body
}
