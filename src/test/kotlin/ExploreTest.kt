package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.*
import org.junit.Assume.assumeTrue

class ExploreTest {
    // Independent 459 oracle. Use symbolic tiles, never a device response.
    private data class Tile(val dedicated: Boolean = false, val media: String? = null, val alternate: String? = null)

    @Test fun signedExploreSections() {
        val dir = System.getenv("MININSTA_EXPLORE_REGRESSION")
        assumeTrue(!dir.isNullOrEmpty())
        val dex = ZipFile(File(dir, "base.apk")).use {
            DexBackedDexFile(null, it.getInputStream(it.getEntry("classes6.dex")).use { stream -> stream.readBytes() })
        }
        fun code(type: String, name: String) = dex.classes.single { it.type == "LX/$type;" }
            .methods.single { it.name == name }.implementation!!.instructions.toList()
        val parser = code("09D2", "unsafeParseFromJson")
        assertFalse(parser.any { (it.ref() as? StringReference)?.string == "clips" })
        val renderer = code("094x", "A0G")
        val start = renderer.indexOfFirst { it.ref().toString() == "LX/09D3;->A0D:Ljava/util/List;" }
        assertTrue(start > 0)
        val guard = renderer.drop(start + 1)
        val clips = Tile(media = "clips")
        val photo = Tile(media = "feed")
        assertTrue(skip(guard, emptyList()))
        assertTrue(skip(guard, listOf(clips, Tile(true), Tile(alternate = "clips"))))
        for (ordinary in listOf(photo, Tile(), Tile(media = "video"), Tile(alternate = "carousel_container"))) {
            assertFalse(skip(guard, listOf(ordinary)))
            assertFalse(skip(guard, listOf(ordinary, clips)))
            assertFalse(skip(guard, listOf(clips, ordinary)))
        }
    }

    private fun skip(ops: List<Instruction>, tiles: List<Tile>): Boolean {
        val addresses = ops.runningFold(0) { pc, op -> pc + op.codeUnits }
        val missing = (ops.first() as OffsetInstruction).codeOffset
        assertTrue(missing < 0)
        val regs = mutableMapOf<Int, Any?>(7 to tiles)
        var index = 1
        var result: Any? = null
        repeat(150) {
            val op = ops[index]
            when (op.opcode) {
                Opcode.INVOKE_INTERFACE, Opcode.INVOKE_VIRTUAL -> {
                    val call = op as FiveRegisterInstruction
                    val receiver = regs[call.registerC]
                    result = when ((op.ref() as MethodReference).name) {
                        "iterator" -> (receiver as List<*>).iterator()
                        "hasNext" -> (receiver as Iterator<*>).hasNext()
                        "next" -> (receiver as Iterator<*>).next()
                        "equals" -> receiver == regs[call.registerD]
                        else -> fail("Unexpected guard call")
                    }
                }
                Opcode.MOVE_RESULT, Opcode.MOVE_RESULT_OBJECT -> regs[(op as OneRegisterInstruction).registerA] = result
                Opcode.CHECK_CAST -> assertIs<Tile>(regs[(op as OneRegisterInstruction).registerA])
                Opcode.IGET_OBJECT -> {
                    val load = op as TwoRegisterInstruction
                    val receiver = regs[load.registerB]
                    regs[load.registerA] = when (op.ref().toString()) {
                        "LX/07Y0;->A00:LX/09D1;" -> return false // original layout setup
                        "LX/09D6;->A04:LX/07X8;" -> (receiver as Tile).dedicated
                        "LX/09D6;->A09:LX/06ym;" -> (receiver as Tile).media
                        "LX/09D6;->A0A:LX/06ym;" -> (receiver as Tile).alternate
                        "LX/06ym;->A09:LX/09am;", "LX/09am;->A7f:Ljava/lang/String;" -> receiver as String
                        else -> fail("Unexpected field")
                    }
                }
                Opcode.CONST_STRING_JUMBO -> regs[(op as OneRegisterInstruction).registerA] = (op.ref() as StringReference).string
                Opcode.IF_EQZ, Opcode.IF_NEZ -> {
                    val value = regs.getValue((op as OneRegisterInstruction).registerA)
                    if ((value == null || value == false) == (op.opcode == Opcode.IF_EQZ)) {
                        val address = addresses[index] + (op as OffsetInstruction).codeOffset
                        if (address == missing) return true
                        index = addresses.indexOf(address)
                        assertTrue(index > 0)
                        return@repeat
                    }
                }
                else -> fail("Unexpected instruction ${op.opcode}")
            }
            index++
        }
        fail("Explore loop did not terminate")
    }
}
