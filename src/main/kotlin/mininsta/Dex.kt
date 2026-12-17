package mininsta

import com.android.tools.smali.dexlib2.*
import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import com.android.tools.smali.dexlib2.builder.*
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.immutable.*
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool

data class Candidate(val dex: String, val owner: ClassDef, val method: Method, val source: DexFile) {
    val code by lazy { method.implementation?.instructions?.toList().orEmpty() }
    val references get() = code.filterIsInstance<ReferenceInstruction>().map { it.reference }
    val calls get() = references.filterIsInstance<MethodReference>()
    val strings get() = references.filterIsInstance<StringReference>().map { it.string }
    val literals get() = code.filterIsInstance<NarrowLiteralInstruction>().map { it.narrowLiteral }
    fun contains(pattern: List<Opcode>) = code.map { it.opcode }.windowed(pattern.size).contains(pattern)
}

class Fingerprint(val name: String, vararg val conditions: Candidate.() -> Boolean) {
    init { require(conditions.size >= 2) }
    fun score(target: Candidate) = conditions.count { it(target) }
}

// Each alternative must independently establish identity. Never rank partial hits as safe.
fun resolve(apk: Apk, alternatives: List<Fingerprint>): Candidate {
    var hit: Candidate? = null
    val best = IntArray(alternatives.size)
    apk.scan { name, dex ->
        for (owner in dex.classes) for (method in owner.methods) {
            val candidate = Candidate(name,owner,method,dex)
            var matched = false
            for ((i,fp) in alternatives.withIndex()) {
                val score = fp.score(candidate)
                best[i] = maxOf(best[i],score)
                if (score == fp.conditions.size) matched = true
            }
            if (matched) {
                check(hit == null) { "Ambiguous fingerprint across ${hit?.dex} and $name" }
                hit = candidate
            }
        }
    }
    alternatives.forEachIndexed { i, fp -> println("${fp.name} best ${best[i]}/${fp.conditions.size}") }
    return hit ?: error("No verified target")
}

// Restrict this edit to straight-line methods with an existing result register.
// Keep the original return and let dexlib2 track instruction locations.
fun redirect(target: Candidate, call: Method, guard: Method? = null): ByteArray {
    val method = target.method
    val body = requireNotNull(method.implementation)
    require(method.accessFlags == 9 && method.parameterTypes.isEmpty())
    require(call != method && call.accessFlags == 9 && call.implementation != null)
    require(body.registerCount > 0 && body.tryBlocks.isEmpty() && call.parameterTypes.isEmpty())
    require(call.returnType == method.returnType && method.returnType == "Ljava/lang/String;")
    require(target.code.map { it.opcode } == listOf(Opcode.CONST_STRING,Opcode.RETURN_OBJECT))
    val register = (target.code.first() as OneRegisterInstruction).registerA
    require(register < body.registerCount && register == (target.code.last() as OneRegisterInstruction).registerA)
    val edit = MutableMethodImplementation(body)
    fun invoke(callee: Method) = BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,callee)
    if (guard == null) {
        edit.replaceInstruction(0, invoke(call))
        edit.addInstruction(1, BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, register))
    } else {
        require(guard.accessFlags == 9 && guard.parameterTypes.isEmpty() &&
            guard.returnType == "Z" && guard.implementation != null)
        // The original const-string overwrites the scratch register on the false path.
        // Attach the label before inserting so it follows the original instruction.
        val original = edit.newLabelForIndex(0)
        edit.addInstruction(0, invoke(guard))
        edit.addInstruction(1, BuilderInstruction11x(Opcode.MOVE_RESULT, register))
        edit.addInstruction(2, BuilderInstruction21t(Opcode.IF_EQZ, register, original))
        edit.addInstruction(3, invoke(call))
        edit.addInstruction(4, BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, register))
        edit.addInstruction(5, BuilderInstruction11x(Opcode.RETURN_OBJECT, register))
    }
    return writeMethod(target, edit)
}

/** Re-emit only the affected DEX, preserving the original method's annotations and flags. */
private fun writeMethod(target: Candidate, edit: MutableMethodImplementation): ByteArray {
    val method = target.method
    val changed = ImmutableMethod(method.definingClass,method.name,method.parameters,method.returnType,
        method.accessFlags,method.annotations,method.hiddenApiRestrictions,edit)
    val dex = target.source
    val pool = DexPool(dex.opcodes)
    for (cls in dex.classes) {
        if (cls.type != target.owner.type) pool.internClass(cls)
        else pool.internClass(ImmutableClassDef(cls.type,cls.accessFlags,cls.superclass,cls.interfaces,
            cls.sourceFile,cls.annotations,cls.fields,cls.methods.map { if (it == method) changed else it }))
    }
    val store = MemoryDataStore()
    pool.writeTo(store)
    return store.data
}
