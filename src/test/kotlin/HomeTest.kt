package mininsta

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.io.File
import kotlin.test.*
import org.junit.Assume.assumeTrue

class HomeTest {
    private val selections = (1..15).map { mask ->
        HomePart.entries.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
    }

    @Test fun independentHomeSelections() {
        for (parts in selections) {
            val ids = parts.map { it.id }
            assertEquals(parts, PatchCatalog.resolve(ids))
            assertEquals(parts + ReelsPart.NAVIGATION + RemoveReels, PatchCatalog.resolve(ids + "remove-reels"))
            assertEquals(parts + ReelsPart.entries + BlockReels, PatchCatalog.resolve(ids + "block-reels"))
            assertFailsWith<IllegalArgumentException> { PatchCatalog.resolve(ids + "fixture-label") }
        }
        assertFailsWith<IllegalStateException> { following(emptyList(), Rewrite()) }
    }

    // Build-specific oracles. Production never looks up an obfuscated name.
    private val selector = "LX/03bh;->A01"
    private val source = "LX/03cb;->A00"
    private val home = "LX/02pW;->onCreate"
    private val preference = "LX/02rL;->A02"
    private val parser = "LX/03bx;->unsafeParseFromJson"
    private val followingField = "LX/03bi;->A0E:LX/03bi;"

    @Test fun reviewedHomeSelections() {
        val path = System.getenv("MININSTA_ORIGINAL")
        assumeTrue(!path.isNullOrEmpty())
        val apk = Apk.read(File(requireNotNull(path)))
        val index = InstagramIndex(apk)
        for (parts in selections) {
            val plan = index.plan(parts)
            val targets = plan.targets().values.flatten().map { it.substringBefore('(') }
            val expected = buildList {
                if (HomePart.FOLLOWING in parts) addAll(listOf(selector, source, home, preference))
                if (parts.any { it != HomePart.FOLLOWING }) add(parser)
            }
            assertEquals(expected.sorted(), targets.sorted(), parts.toString())
            if (parts.size == 1 || parts == HomePart.entries) {
                val dex = plan.emit().mapValues { DexBackedDexFile(null, it.value) }
                if (parser in targets) checkGuard(dex.getValue("classes.dex"), parts)
                if (home in targets) checkSelection(dex)
            }
        }
        val mixed = index.plan(HomePart.entries + ReelsPart.HOME)
        val targets = mixed.targets().values.flatten()
        assertEquals(5, targets.size)
        checkGuard(DexBackedDexFile(null, mixed.emit().getValue("classes.dex")), HomePart.entries, true)
        assertEquals(apk.hash, apk.file.sha())
    }

    private fun DexBackedDexFile.instructions(id: String) =
        classes.single { it.type == id.substringBefore("->") }.methods.single { it.name == id.substringAfter("->") }
            .implementation!!.instructions.toList()

    private fun checkSelection(dex: Map<String, DexBackedDexFile>) {
        val primary = dex.getValue("classes.dex")
        val second = dex.getValue("classes2.dex")
        val choice = primary.instructions(selector)
        assertEquals(listOf(Opcode.SGET_OBJECT, Opcode.RETURN_OBJECT), choice.map { it.opcode })
        assertEquals(followingField, choice.first().ref().toString())
        assertEquals(1, (choice.last() as OneRegisterInstruction).registerA)
        val pref = second.instructions(preference)
        assertEquals(listOf(Opcode.CONST_STRING_JUMBO, Opcode.RETURN_OBJECT), pref.map { it.opcode })
        assertEquals("FOLLOWING", (pref.first().ref() as StringReference).string)
        val fragment = second.instructions(home)
        val read = fragment.indexOfFirst { it.ref().toString().startsWith("LX/03bh;->A00(") }
        assertTrue(read >= 0)
        assertEquals(Opcode.IF_NEZ, fragment[read + 2].opcode)
        assertEquals(read + 4, target(fragment, read + 2))
        assertEquals(followingField, fragment[read + 3].ref().toString())
        assertEquals("LX/03bi;->A03:Ljava/lang/String;", fragment[read + 4].ref().toString())
        val request = primary.instructions(source)
        assertEquals(8, target(request, 0))
        assertEquals(followingField, request[1].ref().toString())
        assertEquals("LX/03bi;->A05:Ljava/lang/String;", request[2].ref().toString())
        assertEquals(7, target(request, 3))
        assertEquals(8, target(request, 6))
        assertEquals(Opcode.RETURN_OBJECT, request[7].opcode)
        val owner = primary.classes.single { it.type == "LX/03bi;" }
        val enum = Candidate("classes.dex", owner, owner.methods.single { it.name == "<clinit>" }, primary)
        val error = assertFailsWith<IllegalStateException> { following(listOf(enum, enum), Rewrite()) }
        assertContains(error.message.orEmpty(), "got 2")
    }

    private fun target(code: List<Instruction>, index: Int): Int {
        val offsets = code.runningFold(0) { pc, op -> pc + op.codeUnits }
        val destination = offsets[index] + (code[index] as OffsetInstruction).codeOffset
        return offsets.indexOf(destination).also { assertTrue(it in code.indices) }
    }

    private fun checkGuard(dex: DexBackedDexFile, parts: List<HomePart>, allClips: Boolean = false) {
        val code = dex.instructions(parser)
        val start = code.indices.single { code[it].opcode == Opcode.CHECK_CAST && code[it].ref().toString() == "LX/08rj;" }
        val accounts = HomePart.ACCOUNTS in parts
        val reels = HomePart.REELS in parts
        val posts = HomePart.POSTS in parts
        val store = code.indices.single { code[it].ref().toString() == "LX/00mJ;->A0B:LX/06DT;" }
        assertEquals(if (accounts) Opcode.GOTO_16 else Opcode.IF_EQZ, code[store - 1].opcode)
        assertEquals(target(code, store + 1), target(code, store - 1))
        fun skip(item: Map<String, Any>) = skipItem(code, start, target(code, start - 1), item)
        for (field in listOf("A0X", "A0W", "A0Q", "A0T", "A0U")) assertEquals(accounts, skip(mapOf(field to true)))
        for (field in listOf("A0M", "A0S", "A0R")) assertFalse(skip(mapOf(field to true)))
        for (origin in listOf("recommended_in_feed_recs_reels_unit", "recommended_end_of_feed_recs_reels_unit",
            "connected_following", "unknown", null)) {
            val unit = mapOf("A04" to mapOf("A0T" to origin))
            assertEquals(allClips || reels && origin?.startsWith("recommended_") == true, skip(unit))
        }
        val connected = mapOf("A09" to mapOf("A7I" to "connected_following", "A7f" to "clips"))
        assertFalse(skip(mapOf("A05" to mapOf("A0D" to "mixed_unconnected", "A02" to connected))))
        assertFalse(skip(emptyMap()))
        assertFalse(skip(mapOf("A0z" to emptyMap<String, Any>())))
        for (origin in listOf("recommended_in_feed_recs", "recommended_end_of_feed_recs", "mixed_unconnected",
            "connected_following", "user_connected_favorites", "unknown", null)) {
            val recommended = origin in listOf("recommended_in_feed_recs", "recommended_end_of_feed_recs", "mixed_unconnected")
            for (product in listOf("feed", "carousel_container", "multipost", "clips", "story", "unknown", null)) {
                val media = mapOf("A09" to mapOf("A7I" to origin, "A7f" to product))
                val remove = recommended && when (product) {
                    "clips" -> reels
                    "feed", "carousel_container", "multipost" -> posts
                    else -> false
                }
                assertEquals(remove || allClips && product == "clips", skip(mapOf("A0z" to media)))
                for (field in listOf("A02", "A03")) {
                    assertEquals(remove, skip(mapOf("A05" to mapOf("A0D" to origin, field to media))))
                }
            }
        }
    }

    // Follow actual branch targets and register operands in the re-decoded DEX.
    private fun skipItem(code: List<Instruction>, start: Int, loop: Int, item: Map<String, Any>): Boolean {
        var pc = start
        val registers = arrayOfNulls<Any>(7)
        registers[0] = item
        var result = false
        repeat(250) {
            if (pc == loop) return true
            val op = code[pc]
            val a = (op as? OneRegisterInstruction)?.registerA ?: 0
            var next = pc + 1
            when (op.opcode) {
                Opcode.CHECK_CAST -> Unit
                Opcode.IGET_OBJECT -> {
                    val receiver = registers[(op as TwoRegisterInstruction).registerB] as Map<*, *>
                    registers[a] = receiver[(op.ref() as FieldReference).name]
                }
                Opcode.CONST_STRING_JUMBO -> registers[a] = (op.ref() as StringReference).string
                Opcode.INVOKE_VIRTUAL -> {
                    op as FiveRegisterInstruction
                    when ((op.ref() as MethodReference).name) {
                        "equals" -> result = (registers[op.registerC] as String) == registers[op.registerD]
                        "add" -> {
                            assertSame(item, registers[op.registerD])
                            return false
                        }
                        else -> fail("Unexpected call")
                    }
                }
                Opcode.MOVE_RESULT -> registers[a] = result
                Opcode.GOTO_16 -> next = target(code, pc)
                Opcode.IF_NEZ, Opcode.IF_EQZ -> {
                    val zero = registers[a] == null || registers[a] == false
                    if (zero == (op.opcode == Opcode.IF_EQZ)) next = target(code, pc)
                }
                else -> fail("Unexpected guard instruction ${op.opcode}")
            }
            pc = next
        }
        fail("Guard did not terminate")
    }
}
