package mininsta

import java.io.File
import java.util.zip.*
import kotlin.test.*
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction

class EngineTest {
    private val dir = File("build/fixture").absoluteFile
    private val input = File(dir,"input.apk")
    private val bt = System.getenv("MININSTA_BT")
    private val platform = System.getenv("MININSTA_PLATFORM")

    private fun jdk(name: String, vararg args: String) {
        val binary = File(System.getProperty("java.home"),"bin/$name")
        check(ProcessBuilder(binary.path,*args).inheritIO().start().waitFor() == 0) { "$name failed" }
    }

    private fun fixture() {
        dir.mkdirs()
        val key = File(dir, "test.p12")
        check(key == File(System.getenv("MININSTA_KEY"))) { "Run tests via Gradle with isolated fixture credentials" }
        key.delete()
        jdk("keytool","-genkeypair","-keystore",key.path,"-storepass:env","MININSTA_PASSWORD",
            "-alias","fixture","-keyalg","RSA","-dname","CN=Fixture","-validity","7")
        val compiler = javax.tools.ToolProvider.getSystemJavaCompiler()
        val manager = compiler.getStandardFileManager(null, null, Charsets.UTF_8)
        try {
            val sources = manager.getJavaFileObjects("test-app/Main.java", "test-app/Label.java",
                "extensions/RuntimeLabel.java")
            val options = listOf("-classpath", platform, "-d", dir.path, "-proc:none")
            check(compiler.getTask(null, manager, null, options, null, sources).call()) { "Fixture compilation failed" }
        } finally {
            try {
                manager.close()
            } catch (e: java.nio.file.AccessDeniedException) {
                // Restricted Windows profiles can deny ZipFS's final real-path lookup after compilation.
                if (e.file != platform || !System.getProperty("os.name").startsWith("Windows")) throw e
                println("SDK archive close lookup denied by Windows. Test JVM will exit after this suite.")
            }
        }
        for (name in listOf("fixture/Main","fixture/Label","runtime/RuntimeLabel")) {
            val out = File(dir,name)
            out.mkdirs()
            jdk("java","-cp","$bt/lib/d8.jar","com.android.tools.r8.D8","--min-api","26",
                "--lib",platform,"--output",out.path,"$dir/org/mininsta/$name.class")
        }
        val base = File(dir,"base.apk")
        tool("aapt","package","-f","-M","test-app/AndroidManifest.xml","-I",platform,"-F",base.path)
        assertFailsWith<IllegalArgumentException> { Apk.read(base) }
        rebuild(base,input,mapOf("classes.dex" to File(dir,"fixture/Main/classes.dex").readBytes(),
            "classes2.dex" to File(dir,"fixture/Label/classes.dex").readBytes()))
    }

    @Test fun invalidInputs() {
        dir.mkdirs()
        assertFailsWith<IllegalArgumentException> { Apk.read(dir) }
        val broken = File(dir,"bad.apk")
        broken.writeText("bad")
        assertFailsWith<ZipException> { Apk.read(broken) }
    }

    @Test fun dependencies() {
        val dependent = object : Patch {
            override val id = "dependent"
            override val description = "test"
            override val dependencies = listOf(Fixture.id)
            override fun prepare(apk: Apk) = Fixture.prepare(apk)
        }
        assertEquals(listOf(Fixture,dependent),order(listOf(dependent,Fixture),listOf(dependent.id)))
        assertFails { order(listOf(dependent),listOf(dependent.id)) }
        assertFails { order(listOf(Fixture,Fixture),listOf(Fixture.id)) }
    }

    @Test fun pipeline() {
        fixture()
        val apk = Apk.read(input)
        assertFailsWith<IllegalArgumentException> { rebuild(input, input, emptyMap()) }
        assertEquals(apk.hash, input.sha())
        assertEquals(2,apk.dex.size)
        val missing = Fingerprint("missing",{ false },{ true })
        assertFailsWith<IllegalStateException> { resolve(apk,listOf(missing)) }
        assertFailsWith<IllegalStateException> { resolve(apk,listOf(Fingerprint("many",{ true },{ true }))) }
        val target = resolve(apk,listOf(missing,Fixture.fingerprint))
        assertEquals("classes2.dex",target.dex)
        assertFailsWith<IllegalArgumentException> { redirect(target,target.owner.methods.first { it.name == "<init>" }) }
        val output = File(dir,"output.apk")
        output.delete()
        val args = listOf("patch",input.path,"--enable",Fixture.id,"--output",output.path)
        assertFails { runCli(args + listOf("--enable",RemoveReels.id)) }
        runCli(args + "--dry-run")
        assertFalse(output.exists())
        assertFails { publish(apk,mapOf("classes2.dex" to byteArrayOf(1)),output,File(System.getenv("MININSTA_KEY"))) }
        assertFalse(output.exists())
        runCli(args)
        assertEquals(apk.hash,input.sha())
        assertFails { runCli(args) }
        val result = verify(output)
        assertEquals(3,result.dex.size)
        fun primary(file: File) = ZipFile(file).use { it.getInputStream(it.getEntry("classes.dex")).readBytes() }
        assertContentEquals(primary(input),primary(output))
        val patched = resolve(result,listOf(Fingerprint("redirect",
            { method.definingClass == target.owner.type },
            { calls.singleOrNull()?.definingClass == "Lorg/mininsta/runtime/RuntimeLabel;" })))
        val runtime = resolve(result,listOf(Fingerprint("extension",
            { method == patched.calls.single() },{ "fixture-patched" in strings })))
        assertEquals("classes3.dex",runtime.dex)
        val guard = target.owner.methods.single { it.name == "enabled" }
        val conditional = DexBackedDexFile(null, redirect(target, runtime.method, guard))
        val code = conditional.classes.single().methods.single { it == target.method }
            .implementation!!.instructions.toList()
        assertEquals(Opcode.IF_EQZ, code[2].opcode)
        assertEquals(Opcode.CONST_STRING, code[6].opcode)
        assertEquals(code.subList(2, 6).sumOf { it.codeUnits }, (code[2] as OffsetInstruction).codeOffset)
        assertFailsWith<IllegalArgumentException> { redirect(target, runtime.method, runtime.method) }
        val tampered = File(dir,"tampered.apk")
        rebuild(output,tampered,mapOf("assets/test" to byteArrayOf(1)))
        assertFails { verify(tampered) }
    }
}

