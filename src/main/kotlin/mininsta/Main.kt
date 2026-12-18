package mininsta

import java.io.File
import kotlin.system.exitProcess

fun runCli(args: List<String>) {
    if (args.isEmpty() || args.first() == "--help") {
        println("""mininsta inspect|verify input.apk
mininsta list-patches
mininsta check|patch input.apk --enable fixture-label [--dry-run] [--output new.apk]
check validates compatibility. Dry runs also construct changes in memory.
Use --verbose with inspect to enumerate resources and native libraries.
Use --json for line-delimited JSON diagnostics.
Example: mininsta patch input.apk --enable fixture-label --output patched.apk
For Instagram 459.1 use the original .apkm and specify a new output directory.
--enable remove-reels hides only the dedicated tab. --enable block-reels selects all six Reels modules.
--enable following-only defaults Home to Following. Optional Home filters:
--enable remove-suggested-posts --enable remove-suggested-accounts --enable remove-suggested-reels
Combine individual IDs with repeated --enable, e.g. --enable reels-navigation --enable reels-startup.
Legacy exact selection: --enable remove-reels --reels navigation,startup,viewer,home,explore,paging""")
        return
    }
    if (args.first() == "list-patches") {
        require(args.size == 1) { "Unexpected list-patches arguments" }
        for (patch in PatchCatalog.patches) {
            val status = if (patch.experimental) "experimental" else "verified"
            println("${patch.id}  [$status] ${patch.description}")
            println("  dependencies=${patch.dependencies} conflicts=${patch.conflicts} ${patch.compatibility}")
        }
        return
    }
    val command = args.first()
    require(command in listOf("inspect","check","patch","verify") && args.size >= 2) { "See --help" }
    val file = File(args[1]).absoluteFile
    if (command == "verify" && file.isDirectory) {
        verifySet(file)
        return
    }
    withPackage(file) { base, splits -> process(args, file, base, splits) }
}

private fun process(args: List<String>, file: File, base: File, splits: List<File>) {
    val command = args.first()
    val apk = if (command == "verify") verify(base) else Apk.read(base)
    println("${apk.metadata}\nSHA256 ${apk.hash} resources=${apk.resources.size} libraries=${apk.libraries.size}")
    if (command in listOf("inspect","verify")) {
        require(args.size == 2 || args.drop(2) == listOf("--verbose")) { "Unexpected inspection options" }
        if (args.size == 3) {
            apk.resources.forEach { println("Resource $it") }
            apk.libraries.forEach { println("Library $it") }
        }
        apk.scan { name,dex ->
            var methods = 0
            var fields = 0
            for (cls in dex.classes) {
                methods += cls.methods.count()
                fields += cls.fields.count()
            }
            println("$name classes=${dex.classes.size} methods=$methods fields=$fields")
        }
        return
    }
    var dry = false
    var output = File(file.parentFile,file.nameWithoutExtension + if (splits.isEmpty()) "-mininsta.apk" else "-mininsta")
    val enabled = mutableListOf<String>()
    var reels: List<String>? = null
    val options = args.drop(2).iterator()
    fun value(flag: String): String {
        require(options.hasNext()) { "Missing value for $flag" }
        return options.next().also { require(it.isNotBlank() && !it.startsWith("--")) { "Invalid value for $flag" } }
    }
    while (options.hasNext()) when (val flag = options.next()) {
        "--enable" -> enabled.add(value(flag))
        "--reels" -> {
            require(reels == null) { "Specify --reels once" }
            reels = value(flag).split(',').map { "reels-$it" }
        }
        "--dry-run" -> { require(command == "patch" && !dry) { "Unexpected $flag" }; dry = true }
        "--output" -> { require(command == "patch") { "Unexpected $flag" }; output = File(value(flag)) }
        else -> throw IllegalArgumentException("Unknown option $flag")
    }
    if (enabled.isEmpty() && command == "check") enabled.add(if (apk.pkg == "org.mininsta.fixture") Fixture.id else RemoveReels.id)
    require(reels == null || enabled == listOf(RemoveReels.id)) { "--reels requires remove-reels alone" }
    val execute = PatchCatalog.prepare(apk, reels ?: enabled)
    if (command == "check") return
    val changes = execute()
    println("Prepared ${changes.keys} in memory")
    if (!dry) publishSet(apk,splits,changes,output,File(System.getenv("MININSTA_KEY") ?: ""))
}

fun main(args: Array<String>) {
    val start = System.nanoTime()
    val json = "--json" in args
    val stdout = System.out
    val buffer = java.io.ByteArrayOutputStream()
    if (json) System.setOut(java.io.PrintStream(buffer, true, Charsets.UTF_8))
    var status = 0
    try {
        runCli(args.filterNot { it == "--json" })
    } catch (e: Exception) {
        val error = "Failed: ${e.message ?: e.javaClass.simpleName}"
        if (json) println(error) else System.err.println(error)
        status = if (e is IllegalArgumentException) 2 else 1
    }
    val elapsed = (System.nanoTime() - start) / 1_000_000
    if (json) {
        System.setOut(stdout)
        val message = buildString {
            for (c in buffer.toString(Charsets.UTF_8)) when (c) {
                '"', '\\' -> append('\\').append(c)
                in '\u0000'..'\u001f' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
        }
        println("""{"exitCode":$status,"elapsedMs":$elapsed,"diagnostics":"$message"}""")
    } else println("Elapsed $elapsed ms")
    if (status != 0) exitProcess(status)
}
