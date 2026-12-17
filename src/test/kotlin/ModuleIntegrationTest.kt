package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.dexbacked.instruction.DexBackedInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.*
import org.junit.Assume.assumeTrue

/** Private 459 regression. These names are independent oracles, never production selectors. */
class ModuleIntegrationTest {
    private val navigation = setOf("LX/00RE;->A01", "LX/00RE;->A05")
    private val expected = mapOf(
        ReelsPart.NAVIGATION to navigation,
        ReelsPart.STARTUP to setOf("LX/00RE;->A00"),
        ReelsPart.VIEWER to setOf("LX/06sF;->A0F", "LX/06sF;->A0L", "LX/03A3;->A0q",
            "LX/03A3;->A0r", "LX/03A3;->A0t"),
        ReelsPart.PAGING to setOf("LX/0BFo;->A01"),
        ReelsPart.HOME to setOf("LX/03bx;->unsafeParseFromJson"),
        ReelsPart.EXPLORE to setOf("LX/094x;->A0G")
    )

    private fun original(): File {
        val path = System.getenv("MININSTA_ORIGINAL")
        assumeTrue(!path.isNullOrEmpty())
        return File(requireNotNull(path))
    }

    @Test fun exactTargetsForEverySelection() {
        val apk = Apk.read(original())
        val index = InstagramIndex(apk)
        for (parts in combinations()) {
            val selected = PatchCatalog.resolve(parts.map { it.id }).filterIsInstance<ReelsPart>()
            val plan = index.plan(selected)
            val targets = plan.targets().values.flatten().map { it.substringBefore('(') }
            val required = parts.flatMap { expected.getValue(it) }
            assertEquals(required.sorted(), targets.sorted(), parts.toString())
            if (parts.size == 1) {
                val emitted = plan.emit()
                assertEquals(plan.targets().keys, emitted.keys)
                for (bytes in emitted.values) assertTrue(DexBackedDexFile(null, bytes).classes.isNotEmpty())
            }
        }
        assertFailsWith<IllegalStateException> {
            index.plan(listOf(ReelsPart.NAVIGATION, ReelsPart.NAVIGATION))
        }
        assertEquals(apk.hash, apk.file.sha())
    }

    @Test fun reproduceSignedCombinations() {
        val previous = System.getenv("MININSTA_REGRESSION")
        val full = System.getenv("MININSTA_EXPLORE_REGRESSION")
        assumeTrue(!previous.isNullOrEmpty() && !full.isNullOrEmpty())
        val apk = Apk.read(original())
        fun compare(root: String?, ids: List<String>) {
            val emitted = PatchCatalog.prepare(apk, ids).invoke()
            ZipFile(File(root, "base.apk")).use { zip ->
                for ((name, bytes) in emitted) {
                    val signed = zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }
                    assertContentEquals(signed, bytes, name)
                }
            }
        }
        compare(previous, listOf("reels-navigation", "reels-startup", "reels-viewer", "reels-home", "reels-paging"))
        compare(full, listOf("block-reels"))
    }

    @Test fun signedPersonalOnlyChangesTwoTabMethods() {
        val root = System.getenv("MININSTA_TAB_REGRESSION")
        assumeTrue(!root.isNullOrEmpty())
        val input = original()
        val output = File(root, "base.apk")
        val dex = "classes2.dex"
        assertTrue(instagram459.supports(Apk.read(input)))
        checkPreserved(input, output, setOf(dex))
        assertEquals(Apk.read(input).dex.toSet(), Apk.read(output).dex.toSet())
        fun read(file: File) = ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry(dex)).use { it.readBytes() } }
        val before = read(input)
        val after = read(output)
        val originalDex = DexBackedDexFile(null, before)
        val patchedDex = DexBackedDexFile(null, after)
        // The same encoded operand must still resolve to the same field, call, type or string.
        assertEquals(originalDex.stringReferences, patchedDex.stringReferences)
        assertEquals(originalDex.typeSection, patchedDex.typeSection)
        assertEquals(originalDex.fieldSection, patchedDex.fieldSection)
        assertEquals(originalDex.methodSection, patchedDex.methodSection)
        val classes = patchedDex.classes.associateBy { it.type }
        val source = originalDex.classes
        assertEquals(source.size, classes.size)
        val changed = mutableListOf<String>()
        for (owner in source) {
            val methods = classes.getValue(owner.type).methods.associateBy { it.toString() }
            assertEquals(owner.methods.count(), methods.size)
            for (method in owner.methods) {
                val patched = methods.getValue(method.toString())
                assertEquals(method.implementation?.registerCount, patched.implementation?.registerCount)
                if (body(method, before).contentEquals(body(patched, after))) continue
                val id = method.toString().substringBefore('(')
                changed.add(id)
                if (id in navigation) checkNavigation(patched)
            }
        }
        assertEquals(navigation.sorted(), changed.sorted())
    }

    // Both files have the same reference inventory. Compare all instruction bytes,
    // including the startup fallback and the viewer launchers sharing classes2.dex.
    private fun body(method: Method, bytes: ByteArray): ByteArray {
        val code = method.implementation?.instructions ?: return byteArrayOf()
        val first = code.first() as DexBackedInstruction
        val last = code.last() as DexBackedInstruction
        return bytes.copyOfRange(first.instructionStart, last.instructionStart + 2 * last.codeUnits)
    }

    private fun checkNavigation(method: Method) {
        val code = method.implementation!!.instructions.toList()
        val clips = "LX/03cq;->A08:LX/03cq;"
        if (method.name == "A01") {
            assertFalse(code.any { it.ref().toString() == clips })
            assertEquals(6, code.takeWhile { it.opcode == Opcode.SGET_OBJECT }.size)
        } else {
            val load = code.indices.single { code[it].ref().toString() == clips }
            assertEquals(Opcode.IF_EQ, code[load + 1].opcode)
            val addresses = code.runningFold(0) { pc, op -> pc + op.codeUnits }
            val target = addresses[load + 1] + (code[load + 1] as OffsetInstruction).codeOffset
            assertEquals(Opcode.ADD_INT_LIT8, code[addresses.indexOf(target)].opcode)
        }
    }
}
