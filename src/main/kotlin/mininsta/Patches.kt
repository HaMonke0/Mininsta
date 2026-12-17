package mininsta

import java.io.File
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile

interface Patch {
    val id: String
    val description: String
    val dependencies: List<String> get() = emptyList()
    fun prepare(apk: Apk): () -> Map<String,ByteArray>
}

fun order(all: List<Patch>, enabled: List<String>): List<Patch> {
    val registry = all.associateBy { it.id }
    require(registry.size == all.size)
    val result = mutableListOf<Patch>()
    val visiting = mutableSetOf<String>()
    fun visit(id: String) {
        val patch = registry[id] ?: error("Unknown patch $id")
        if (patch in result) return
        require(visiting.add(id)) { "Dependency cycle at $id" }
        patch.dependencies.forEach(::visit)
        visiting.remove(id)
        result.add(patch)
    }
    enabled.forEach(::visit)
    return result
}

object Fixture : Patch {
    override val id = "fixture-label"
    override val description = "Change the project test application's label"
    const val STRING = "Ljava/lang/String;"
    val fingerprint = Fingerprint("original label",
        { method.accessFlags == 9 && method.parameterTypes.isEmpty() && method.returnType == STRING },
        { strings == listOf("fixture-original") },
        { code.map { it.opcode } == listOf(Opcode.CONST_STRING,Opcode.RETURN_OBJECT) })

    override fun prepare(apk: Apk): () -> Map<String,ByteArray> {
        require(apk.pkg == "org.mininsta.fixture" && apk.dex.size == 2)
        val target = resolve(apk,listOf(fingerprint))
        val runtime = File(System.getenv("MININSTA_EXTENSION") ?: "build/fixture/runtime/RuntimeLabel/classes.dex")
        val bytes = runtime.readBytes()
        val cls = DexBackedDexFile(null,bytes).classes.single()
        require(cls.type == "Lorg/mininsta/runtime/RuntimeLabel;")
        apk.scan { _, dex -> require(dex.classes.none { it.type == cls.type }) }
        val call = cls.methods.single { it.name == "value" && it.accessFlags == 9 &&
            it.returnType == STRING && it.parameterTypes.isEmpty() }
        return { mapOf(target.dex to redirect(target,call), dexName(apk.dex.size+1) to bytes) }
    }
}

