package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.builder.*
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.immutable.*
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool

/** Group all edits for one DEX so no later feature can discard an earlier change. */
class Rewrite {
    private val sources = mutableMapOf<String, DexFile>()
    private val edits = mutableMapOf<String, MutableMap<Method, MethodImplementation>>()

    internal fun targets() = edits.mapValues { (_, methods) -> methods.keys.map { it.toString() }.toSet() }

    fun replace(target: Candidate, body: MethodImplementation) {
        sources[target.dex] = target.source
        val changes = edits.getOrPut(target.dex) { mutableMapOf() }
        check(changes.putIfAbsent(target.method, body) == null) { "Conflicting edits to ${target.method}" }
    }

    /** Only for a verified void launcher. Drop old handlers and debug addresses with the old body. */
    fun disable(target: Candidate) {
        val method = target.method
        require(method.returnType == "V" && !method.name.startsWith("<"))
        val body = MutableMethodImplementation(requireNotNull(method.implementation).registerCount)
        body.addInstruction(BuilderInstruction10x(Opcode.RETURN_VOID))
        replace(target, body)
    }

    fun emit(): Map<String, ByteArray> = edits.mapValues { (name, changes) ->
        val source = sources.getValue(name)
        val pool = DexPool(source.opcodes)
        val owners = changes.keys.map { it.definingClass }.toSet()
        var applied = 0
        for (cls in source.classes) {
            if (cls.type !in owners) {
                pool.internClass(cls)
                continue
            }
            val methods = cls.methods.map { method ->
                val body = changes[method] ?: return@map method
                applied++
                ImmutableMethod(method.definingClass, method.name, method.parameters, method.returnType,
                    method.accessFlags, method.annotations, method.hiddenApiRestrictions, body)
            }
            pool.internClass(ImmutableClassDef(cls.type, cls.accessFlags, cls.superclass, cls.interfaces,
                cls.sourceFile, cls.annotations, cls.fields, methods))
        }
        check(applied == changes.size)
        val store = MemoryDataStore()
        pool.writeTo(store)
        println("$name rewrote $applied methods")
        store.data
    }
}
