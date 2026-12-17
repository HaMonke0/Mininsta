package mininsta

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

/** APKMirror metadata and signatures describe the original archive. Publish a directory for adb instead. */
fun withPackage(input: File, operation: (File, List<File>) -> Unit) {
    if (!input.extension.equals("apkm", true)) return operation(input, emptyList())
    val temp = Files.createTempDirectory("mininsta-input").toFile()
    try {
        ZipFile(input).use { zip ->
            val names = zip.entries().asSequence().filter { it.name.endsWith(".apk") }.toList()
            require(names.size in 2..12 && names.count { it.name == "base.apk" } == 1)
            require(names.map { it.name.lowercase() }.distinct().size == names.size)
            val files = names.map { entry ->
                require(entry.name == "base.apk" || entry.name.matches(Regex("split_config[.](x{0,3}hdpi|mdpi|ldpi)[.]apk"))) {
                    "Only standalone or density-only packages supported"
                }
                require(entry.size in 1..536870912L)
                val file = File(temp, entry.name)
                zip.getInputStream(entry).use { stream -> file.outputStream().use { stream.copyTo(it) } }
                file
            }
            val base = files.single { it.name == "base.apk" }
            val cert = signer(base)
            val identity = packageIdentity(base)
            val splits = files - base
            for (file in splits) {
                check(signer(file) == cert && packageIdentity(file) == identity) { "Mismatched split" }
                val split = file.nameWithoutExtension.removePrefix("split_")
                check("split='$split'" in tool("aapt", "dump", "badging", file.path).lineSequence().first())
                ZipFile(file).use { part -> require(part.entries().asSequence().none { it.name.endsWith(".dex") }) }
            }
            println("Verified original base and ${splits.size} density splits")
            operation(base, splits)
        }
    } finally { temp.deleteRecursively() }
}

private fun packageIdentity(file: File) = tool("aapt", "dump", "badging", file.path)
    .lineSequence().first().substringBefore(" versionName=").substringBefore(" split=")

private fun signer(file: File) = tool("apksigner", "verify", "--print-certs", file.path)
    .lineSequence().filter { it.startsWith("Signer") && "certificate SHA-256 digest:" in it }.toList().also { check(it.isNotEmpty()) }

fun verifySet(dir: File) {
    val base = File(dir, "base.apk")
    println("Base SHA256 ${verify(base).hash}")
    val cert = signer(base)
    val splits = dir.listFiles()!!.filter { it.extension == "apk" && it != base }
    require(splits.isNotEmpty())
    for (split in splits) {
        check(signer(split) == cert && packageIdentity(split) == packageIdentity(base))
        tool("zipalign", "-c", "-P", "16", "4", split.path)
        println("${split.name} SHA256 ${split.sha()}")
    }
}

fun publishSet(apk: Apk, splits: List<File>, changes: Map<String, ByteArray>, destination: File, key: File) {
    if (splits.isEmpty()) return publish(apk, changes, destination, key)
    val output = destination.absoluteFile
    require(!output.exists() && output.extension !in listOf("apk", "apkm")) { "Choose a new directory for the split set" }
    val staging = Files.createTempDirectory(output.parentFile.toPath(), "mininsta-set").toFile()
    try {
        val base = File(staging, "base.apk")
        publish(apk, changes, base, key)
        val cert = signer(base)
        for (split in splits) {
            val result = File(staging, split.name)
            val aligned = File(staging, "aligned.apk")
            tool("zipalign", "-P", "16", "4", split.path, aligned.path)
            tool("apksigner", "sign", "--v4-signing-enabled", "false", "--ks", key.absolutePath,
                "--ks-pass", "env:MININSTA_PASSWORD", "--out", result.path, aligned.path)
            check(aligned.delete())
            check(signer(result) == cert && packageIdentity(result) == packageIdentity(base))
            tool("zipalign", "-c", "-P", "16", "4", result.path)
            checkPreserved(split, result, emptySet())
            println("${split.name} SHA256 ${result.sha()}")
        }
        Files.move(staging.toPath(), output.toPath())
        println("Verified split set saved to $output")
    } finally { staging.deleteRecursively() }
}

