package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.*
import org.junit.Assume.assumeTrue

class InstagramTest {
    // Interpret just the generated guard, starting at its item cast. A backward jump
    // skips the item. Falling through to the collection add preserves it.
    private fun skip(code: List<Instruction>, start: Int, product: String?, dedicated: Boolean): Boolean {
        val addresses = code.runningFold(0) { n, op -> n + op.codeUnits }
        var index = start
        var present = false
        var fields = 0
        repeat(40) {
            val op = code[index]
            when (op.opcode) {
                Opcode.CHECK_CAST -> Unit
                Opcode.IGET_OBJECT -> {
                    fields++
                    present = when (fields) {
                        1 -> dedicated
                        2, 3 -> true
                        else -> product != null
                    }
                }
                Opcode.CONST_STRING_JUMBO -> assertEquals("clips", (op.ref() as StringReference).string)
                Opcode.INVOKE_VIRTUAL -> when ((op.ref() as MethodReference).name) {
                    "equals" -> present = product == "clips"
                    "add" -> return false
                    else -> fail("Unexpected call in guard")
                }
                Opcode.MOVE_RESULT -> Unit
                Opcode.IF_EQZ, Opcode.IF_NEZ -> {
                    if (present == (op.opcode == Opcode.IF_NEZ)) {
                        val offset = (op as OffsetInstruction).codeOffset
                        val target = addresses.indexOf(addresses[index] + offset)
                        assertTrue(target >= 0)
                        if (offset < 0) {
                            assertEquals(Opcode.INVOKE_VIRTUAL, code[target].opcode)
                            return true
                        }
                        index = target
                        return@repeat
                    }
                }
                else -> fail("Unexpected guard instruction ${op.opcode}")
            }
            index++
        }
        fail("No decision in guard")
    }

    @Test fun unsupportedSplitsRejected() {
        for (invalid in listOf("../escape.apk", "feature.apk", "split_config.arm64_v8a.apk")) {
            val archive = kotlin.io.path.createTempFile(suffix = ".apkm").toFile()
            try {
                ZipOutputStream(archive.outputStream()).use {
                    it.putNextEntry(ZipEntry("base.apk"))
                    it.write(1)
                    it.putNextEntry(ZipEntry(invalid))
                    it.write(1)
                }
                assertFailsWith<IllegalArgumentException> { withPackage(archive) { _, _ -> fail() } }
            } finally { archive.delete() }
        }
    }

    /** Historical 0.1.1 selection, including startup, viewer, paging and Home. */
    @Test fun signedInstagram() {
        val root = System.getenv("MININSTA_REGRESSION") ?: ""
        assumeTrue(root.isNotEmpty())
        val original = File(System.getenv("MININSTA_ORIGINAL") ?: ".tools/ig/base.apk")
        val output = File(root, "base.apk")
        assertTrue(original.isFile && output.isFile)
        assertEquals("com.instagram.android", Apk.read(original).pkg)
        var disabled = 0
        var lists = 0
        var guards = 0
        var pager = 0
        ZipFile(original).use { before ->
            ZipFile(output).use { after ->
                val changed = before.entries().asSequence().filter {
                    it.name.endsWith(".dex") && it.crc != after.getEntry(it.name).crc
                }.toList()
                assertEquals(setOf("classes.dex", "classes2.dex", "classes5.dex"), changed.map { it.name }.toSet())
                // This combination must keep the original Explore parser AND grid constructor.
                val grid = "classes6.dex"
                assertContentEquals(before.getInputStream(before.getEntry(grid)).use { it.readBytes() },
                    after.getInputStream(after.getEntry(grid)).use { it.readBytes() })
                for (entry in changed) {
                    fun read(zip: ZipFile) = DexBackedDexFile(null, zip.getInputStream(zip.getEntry(entry.name)).use { it.readBytes() })
                    val a = read(before)
                    val b = read(after)
                    val classes = b.classes.associateBy { it.type }
                    assertEquals(a.classes.size, classes.size)
                    for (owner in a.classes) {
                        val cls = classes.getValue(owner.type)
                        val methods = cls.methods.associateBy { it.toString() }
                        assertEquals(owner.methods.count(), methods.size)
                        for (method in owner.methods) {
                            val rewritten = methods.getValue(method.toString())
                            val code = method.implementation ?: continue
                            val instructions = rewritten.implementation!!.instructions.toList()
                            if (CONFIG in method.parameterTypes && method.returnType == "V" &&
                                code.instructions.any { (it.ref() as? StringReference)?.string?.startsWith("launchClipsViewer") == true }) {
                                assertEquals(listOf(Opcode.RETURN_VOID), instructions.map { it.opcode })
                                disabled++
                            }
                            if (method.returnType == LIST && code.instructions.count() != instructions.size) lists++
                            if (instructions.size == 13 && instructions.any { (it.ref() as? MethodReference)?.name == "setUserInputEnabled" } &&
                                code.instructions.zip(instructions).any { (old, new) ->
                                    (old as? NarrowLiteralInstruction)?.narrowLiteral != (new as? NarrowLiteralInstruction)?.narrowLiteral
                                }) {
                                assertTrue(instructions.filter { it.opcode == Opcode.CONST_4 }.all {
                                    (it as NarrowLiteralInstruction).narrowLiteral == 0
                                })
                                pager++
                            }
                            if (method.name == "unsafeParseFromJson" && code.instructions.count() != instructions.size) {
                                guards++
                                val addresses = instructions.runningFold(0) { n, op -> n + op.codeUnits }
                                for ((i, op) in instructions.withIndex()) {
                                    if (op is OffsetInstruction) assertTrue(addresses[i] + op.codeOffset in addresses)
                                }
                                val clips = instructions.indices.filter {
                                    (instructions[it].ref() as? StringReference)?.string == "clips"
                                }
                                assertTrue(clips.isNotEmpty())
                                val start = (0 until clips.first()).last { instructions[it].opcode == Opcode.CHECK_CAST }
                                assertTrue(skip(instructions, start, "clips", false))
                                assertTrue(skip(instructions, start, null, true))
                                for (other in listOf("feed", "story", "carousel_container", "video", null)) {
                                    assertFalse(skip(instructions, start, other, false))
                                }
                                for (i in clips) {
                                    assertEquals("equals", (instructions[i + 1].ref() as MethodReference).name)
                                    assertEquals(Opcode.MOVE_RESULT, instructions[i + 2].opcode)
                                    assertEquals(Opcode.IF_NEZ, instructions[i + 3].opcode)
                                    assertTrue((instructions[i + 3] as OffsetInstruction).codeOffset < 0)
                                }
                            }
                        }
                    }
                }
            }
        }
        assertEquals(5, disabled)
        assertEquals(2, lists)
        assertEquals(1, guards)
        assertEquals(1, pager)
    }
}
