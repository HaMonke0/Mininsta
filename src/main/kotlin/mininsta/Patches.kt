package mininsta

import java.io.File
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile

data class Compatibility(val packageName: String, val versionName: String, val versionCode: Int,
                         val dexCount: Int, val baseSha256: String? = null) {
    fun supports(apk: Apk) = apk.pkg == packageName && apk.dex.size == dexCount &&
        " versionCode='$versionCode'" in apk.metadata && " versionName='$versionName'" in apk.metadata &&
        (baseSha256 == null || apk.hash == baseSha256)
}

sealed interface Patch {
    val id: String
    val description: String
    val compatibility: Compatibility
    val dependencies: List<String> get() = emptyList()
    val conflicts: Set<String> get() = emptySet()
    val experimental: Boolean get() = true
}

/** Presets contribute dependencies only. An explicit selection never inherits a default. */
data class Preset(
    override val id: String,
    override val description: String,
    override val compatibility: Compatibility,
    override val dependencies: List<String>,
    override val conflicts: Set<String> = emptySet()
) : Patch

fun order(all: List<Patch>, enabled: List<String>): List<Patch> {
    val registry = all.associateBy { it.id }
    require(registry.size == all.size) { "Duplicate patch ID" }
    require(enabled.isNotEmpty()) { "Specify --enable PATCH" }
    require(enabled.distinct().size == enabled.size) { "Duplicate patch selection" }
    for (patch in all) {
        require(patch.id.isNotBlank() && patch.description.isNotBlank())
        require(patch !is Preset || patch.dependencies.isNotEmpty()) { "Empty preset ${patch.id}" }
        for (ref in patch.dependencies + patch.conflicts) {
            require(ref in registry) { "Unknown patch $ref referenced by ${patch.id}" }
        }
    }
    val result = mutableListOf<Patch>()
    val visiting = mutableSetOf<String>()
    fun visit(id: String) {
        val patch = requireNotNull(registry[id]) { "Unknown patch $id" }
        if (patch in result) return
        require(visiting.add(id)) { "Dependency cycle at $id" }
        patch.dependencies.forEach(::visit)
        visiting.remove(id)
        result.add(patch)
    }
    enabled.forEach(::visit)
    val ids = result.map { it.id }.toSet()
    for (patch in result) {
        val conflict = patch.conflicts.firstOrNull { it in ids }
        require(conflict == null) { "Incompatible patches: ${patch.id} and $conflict" }
        require(patch.compatibility.packageName == result.first().compatibility.packageName) {
            "Cannot combine patches for different packages"
        }
    }
    return result
}

object Fixture : Patch {
    override val id = "fixture-label"
    override val description = "Change the project test application's label"
    override val compatibility = Compatibility("org.mininsta.fixture", "1.0", 1, 2)
    const val STRING = "Ljava/lang/String;"
    val fingerprint = Fingerprint("original label",
        { method.accessFlags == 9 && method.parameterTypes.isEmpty() && method.returnType == STRING },
        { strings == listOf("fixture-original") },
        { code.map { it.opcode } == listOf(Opcode.CONST_STRING,Opcode.RETURN_OBJECT) })

    fun prepare(apk: Apk): () -> Map<String,ByteArray> {
        require(compatibility.supports(apk))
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

