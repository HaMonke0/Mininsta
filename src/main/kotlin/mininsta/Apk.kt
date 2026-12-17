package mininsta

import java.io.File
import java.security.MessageDigest
import java.util.zip.*
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile

fun File.sha(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { stream ->
        val buffer = ByteArray(65536)
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().toHexString()
}

fun tool(name: String, vararg args: String): String {
    val dir = System.getenv("MININSTA_BT")
    require(!dir.isNullOrBlank() && File(dir).isAbsolute && File(dir).isDirectory) {
        "Set MININSTA_BT to an absolute Android build-tools directory"
    }
    val command = if (name == "apksigner")
        listOf(File(System.getProperty("java.home"),"bin/java").path, "-jar", File(dir,"lib/apksigner.jar").path)
    else listOf(File(dir,name).path)
    val process = ProcessBuilder(command + args).redirectErrorStream(true).start()
    val result = process.inputStream.bufferedReader().use { it.readText() }
    check(process.waitFor() == 0) { "$name failed ${result.take(400)}" }
    return result
}

data class Apk(val file: File, val pkg: String, val metadata: String, val dex: List<String>,
               val resources: List<String>, val libraries: List<String>, val hash: String) {
    companion object {
        fun read(file: File): Apk {
            require(file.isFile && file.extension.equals("apk",true)) { "Supply a standalone .apk file" }
            val names = ZipFile(file).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
            require(names.distinct().size == names.size && "AndroidManifest.xml" in names) { "Invalid APK manifest or duplicate entries" }
            val dexPattern = Regex("classes([2-9]|[1-9][0-9]+)?[.]dex")
            val dex = names.filter { it.matches(dexPattern) }
            require(names.none { '/' !in it && it.endsWith(".dex") && it !in dex }) {
                "Unsupported root DEX name"
            }
            require(dex.isNotEmpty() && dex.toSet() == (1..dex.size).map(::dexName).toSet()) { "Missing or non-contiguous DEX" }
            val info = tool("aapt","dump","badging",file.path)
            val line = info.lineSequence().first { it.startsWith("package:") }
            require("split=" !in line && "uses-split:" !in info) { "Split APK unsupported" }
            return Apk(file,line.substringAfter("name='").substringBefore("'"),line,dex,
                names.filter { it.startsWith("res/") || it == "resources.arsc" },
                names.filter { it.startsWith("lib/") }, file.sha())
        }
    }

    fun scan(visitor: (String, DexBackedDexFile) -> Unit) {
        ZipFile(file).use { zip ->
            for (name in dex) {
                val entry = zip.getEntry(name)
                require(entry.size in 112..268435456) { "Invalid or oversized $name" }
                zip.getInputStream(entry).buffered().use {
                    visitor(name,DexBackedDexFile.fromInputStream(null,it))
                }
            }
        }
    }
}

fun dexName(index: Int) = if (index == 1) "classes.dex" else "classes$index.dex"

private val signatureEntry = Regex(
    // apksigner removes the source stamp when signing with a different certificate.
    "stamp-cert-sha256|META-INF/([^/]+[.](SF|RSA|DSA|EC)|MANIFEST[.]MF|SIG-[^/]+)", RegexOption.IGNORE_CASE
)

/** Compare uncompressed contents because alignment and deflation can change ZIP bytes. */
fun checkPreserved(input: File, output: File, changed: Set<String>) {
    val left = ByteArray(65536)
    val right = ByteArray(left.size)
    ZipFile(input).use { original ->
        ZipFile(output).use { result ->
            for (entry in original.entries()) {
                if (entry.name in changed || signatureEntry.matches(entry.name)) continue
                val copy = checkNotNull(result.getEntry(entry.name)) { "Missing entry ${entry.name}" }
                check(entry.method == copy.method && entry.size == copy.size && entry.crc == copy.crc) {
                    "Changed entry metadata for ${entry.name}"
                }
                original.getInputStream(entry).use { before ->
                    result.getInputStream(copy).use { after ->
                        while (true) {
                            val n = before.readNBytes(left, 0, left.size)
                            check(n == after.readNBytes(right, 0, right.size) &&
                                java.util.Arrays.equals(left, 0, n, right, 0, n)) {
                                "Changed contents of ${entry.name}"
                            }
                            if (n == 0) break
                        }
                    }
                }
            }
        }
    }
}

fun rebuild(input: File, output: File, replacements: Map<String,ByteArray>) {
    require(input.canonicalFile != output.canonicalFile &&
        (!output.exists() || !java.nio.file.Files.isSameFile(input.toPath(), output.toPath()))) {
        "Cannot rebuild over the source APK"
    }
    ZipFile(input).use { zip ->
        ZipOutputStream(output.outputStream().buffered()).use { out ->
            for (old in zip.entries()) {
                if (signatureEntry.matches(old.name)) continue
                val entry = ZipEntry(old.name).apply {
                    method = old.method
                    time = old.time
                    comment = old.comment
                    extra = old.extra
                }
                val bytes = replacements[old.name]
                if (entry.method == ZipEntry.STORED) {
                    entry.size = bytes?.size?.toLong() ?: old.size
                    entry.crc = bytes?.let { CRC32().apply { update(it) }.value } ?: old.crc
                }
                out.putNextEntry(entry)
                if (bytes != null) out.write(bytes)
                else zip.getInputStream(old).use { it.copyTo(out) }
                out.closeEntry()
            }
            for ((name,bytes) in replacements) if (zip.getEntry(name) == null) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
    }
}
