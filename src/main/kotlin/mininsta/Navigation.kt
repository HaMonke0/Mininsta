package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.*
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

internal const val SESSION = "Lcom/instagram/common/session/UserSession;"
internal const val CONFIG = "Lcom/instagram/clips/intf/ClipsViewerConfig;"
internal const val LIST = "Ljava/util/List;"
internal fun Instruction.ref() = (this as? ReferenceInstruction)?.reference
internal fun Candidate.mutable() = MutableMethodImplementation(requireNotNull(method.implementation))
internal fun Candidate.params() = method.parameterTypes.map { it.toString() }

internal fun List<Candidate>.unique(description: String, test: Candidate.() -> Boolean): Candidate {
    val matches = filter(test)
    check(matches.size == 1) { "$description expected one complete match, got ${matches.size}" }
    return matches.single().also { println("$description unique in ${it.dex}: ${it.method}") }
}

/** Resolve the enum value by the descriptor group emitted for its constructor. */
internal fun Candidate.enumValue(token: String): FieldReference {
    val index = code.indices.single { (code[it].ref() as? StringReference)?.string == token }
    val group = code.drop(index).takeWhile { it.opcode != Opcode.SPUT_OBJECT }
    require(group.size in 2..12 && group.any { (it.ref() as? MethodReference)?.let { m ->
        m.name == "<init>" && m.definingClass == owner.type
    } == true })
    return (code[index + group.size].ref() as FieldReference).also {
        require(it.type == owner.type && it.definingClass == owner.type)
    }
}

private data class TabTargets(val enum: Candidate, val clips: FieldReference, val defaults: Candidate)

private fun tabTargets(candidates: List<Candidate>): TabTargets {
    val enum = candidates.unique("Clips tab enum") {
        method.name == "<clinit>" && owner.superclass == "Ljava/lang/Enum;" &&
            strings.containsAll(listOf("CLIPS", "clips_viewer_clips_tab", "fragment_clips", "PROFILE"))
    }
    val clips = enum.enumValue("CLIPS")
    val defaults = candidates.unique("Default tabs") {
        method.returnType == LIST && params().isEmpty() && code.any { it.ref() == clips } &&
            calls.any { it.definingClass == "Ljava/util/Arrays;" && it.name == "asList" } &&
            code.any { it.opcode == Opcode.FILLED_NEW_ARRAY_RANGE }
    }
    return TabTargets(enum, clips, defaults)
}

internal fun navigation(candidates: List<Candidate>, edits: Rewrite) {
    val (_, clips, defaults) = tabTargets(candidates)
    val array = defaults.code.single { it.opcode == Opcode.FILLED_NEW_ARRAY_RANGE } as RegisterRangeInstruction
    val loads = defaults.code.takeWhile { it.opcode == Opcode.SGET_OBJECT }
    require(array.startRegister == 0 && array.registerCount == loads.size && loads.size >= 4)
    require(loads.withIndex().all { (i, op) ->
        (op as OneRegisterInstruction).registerA == i && (op.ref() as FieldReference).type == clips.type
    })
    val fields = loads.map { it.ref() as FieldReference }.filterNot { it == clips }
    require(fields.size == loads.size - 1)
    val fixed = defaults.mutable()
    // Compact the array itself so the navigation layout never sees a placeholder.
    fields.forEachIndexed { i, field -> fixed.replaceInstruction(i, BuilderInstruction21c(Opcode.SGET_OBJECT, i, field)) }
    fixed.removeInstruction(fields.size)
    fixed.replaceInstruction(fields.size, BuilderInstruction3rc(Opcode.FILLED_NEW_ARRAY_RANGE, 0,
        fields.size, array.ref()!!))
    edits.replace(defaults, fixed)

    val dynamic = candidates.unique("Session tabs") {
        owner.type == defaults.owner.type && method.returnType == LIST && params() == listOf(SESSION, "Z") &&
            defaults.method in calls && calls.any { it.returnType == clips.type } &&
            calls.any { it.name == "contains" } && calls.any { it.name == "add" }
    }
    val edit = dynamic.mutable()
    val contains = dynamic.code.indices.single { (dynamic.code[it].ref() as? MethodReference)?.name == "contains" }
    val nullCheck = edit.instructions[contains - 1] as BuilderInstruction21t
    val item = nullCheck.registerA
    val scratch = (edit.instructions[contains + 1] as BuilderInstruction11x).registerA
    val invocation = dynamic.code[contains] as FiveRegisterInstruction
    require(nullCheck.opcode == Opcode.IF_EQZ && invocation.registerD == item &&
        scratch !in listOf(invocation.registerC, item) && nullCheck.target.location.instruction?.opcode == Opcode.ADD_INT_LIT8)
    // Share the loop's null-skip path. The contains result already clobbers scratch.
    edit.addInstruction(contains, BuilderInstruction21c(Opcode.SGET_OBJECT, scratch, clips))
    edit.addInstruction(contains + 1, BuilderInstruction22t(Opcode.IF_EQ, item, scratch, nullCheck.target))
    edits.replace(dynamic, edit)
}

/** Resolve the tab list owner for identity only. Leave both lists untouched. */
internal fun startup(candidates: List<Candidate>, edits: Rewrite) {
    val (enum, clips, defaults) = tabTargets(candidates)
    val home = enum.enumValue("FEED")
    val startup = candidates.unique("Startup tab fallback") {
        owner.type == defaults.owner.type && params() == listOf(SESSION) && method.returnType == clips.type &&
            code.count { it.opcode == Opcode.RETURN_OBJECT } == 2 && code.any { it.ref() == clips }
    }
    val fallback = startup.mutable()
    val index = startup.code.indices.single { startup.code[it].ref() == clips }
    require(startup.code[index].opcode == Opcode.SGET_OBJECT &&
        startup.code[index + 1].opcode == Opcode.RETURN_OBJECT &&
        (startup.code[index] as OneRegisterInstruction).registerA ==
        (startup.code[index + 1] as OneRegisterInstruction).registerA)
    fallback.replaceInstruction(index, BuilderInstruction21c(Opcode.SGET_OBJECT,
        (startup.code[index] as OneRegisterInstruction).registerA, home))
    edits.replace(startup, fallback)
}

internal fun viewer(candidates: List<Candidate>, edits: Rewrite) {
    val routes = listOf("launchClipsViewer" to "Landroidx/fragment/app/FragmentActivity;",
        "launchClipsViewerAsModal" to "Landroidx/fragment/app/FragmentActivity;",
        "launchClipsViewerModal" to "Landroidx/fragment/app/FragmentActivity;",
        "launchClipsViewerForResult" to "Landroidx/fragment/app/Fragment;",
        "launchClipsViewerForResult" to "Landroidx/fragment/app/FragmentActivity;")
    for ((token, host) in routes) {
        val route = candidates.unique("$token $host") {
            method.returnType == "V" && params().containsAll(listOf(CONFIG, SESSION, host)) &&
                token in strings && calls.any { it.parameterTypes.map(CharSequence::toString).contains(CONFIG) } &&
                (token == "launchClipsViewer" || calls.any { it.name == "putParcelable" })
        }
        edits.disable(route)
    }
}

/** Follow the viewer's pager assignment to the controller called during attachment.
 * Only change its enabled literal. The false and null branches already disable input. */
internal fun paging(candidates: List<Candidate>, edits: Rewrite) {
    val pagerType = "Landroidx/viewpager2/widget/ViewPager2;"
    val attach = candidates.unique("Clips pager attachment") {
        params().size == 9 && "clipsViewerViewPager" in strings &&
            calls.any { it.name == "requireViewById" } &&
            code.any { it.opcode == Opcode.IPUT_OBJECT && (it.ref() as? FieldReference)?.type == pagerType }
    }
    val field = attach.code.single {
        it.opcode == Opcode.IPUT_OBJECT && (it.ref() as? FieldReference)?.type == pagerType
    }.ref() as FieldReference
    val controller = attach.source.classes.single { it.type == field.definingClass }
    require(controller.methods.any { it.name == "<init>" && CONFIG in it.parameterTypes })
    val update = controller.methods.map { Candidate(attach.dex, controller, it, attach.source) }
        .unique("Clips pager input policy") {
            method in attach.calls && params() == listOf(controller.type) && method.returnType == "V" &&
                code.firstOrNull()?.ref() == field &&
                calls.any { it.definingClass == pagerType && it.name == "setUserInputEnabled" } &&
                calls.any { it.definingClass == "Ljava/util/Set;" && it.name == "isEmpty" }
        }
    val setter = update.code.indices.single { (update.code[it].ref() as? MethodReference)?.name == "setUserInputEnabled" }
    val register = (update.code[setter] as FiveRegisterInstruction).registerD
    val enable = update.code.indices.single { index ->
        val op = update.code[index]
        op.opcode == Opcode.CONST_4 && (op as NarrowLiteralInstruction).narrowLiteral == 1 &&
            (op as OneRegisterInstruction).registerA == register
    }
    require(update.code.subList(enable, setter).map { it.opcode } ==
        listOf(Opcode.CONST_4, Opcode.IF_EQZ, Opcode.CONST_4))
    val edit = update.mutable()
    edit.replaceInstruction(enable, BuilderInstruction11n(Opcode.CONST_4, register, 0))
    edits.replace(update, edit)
}
