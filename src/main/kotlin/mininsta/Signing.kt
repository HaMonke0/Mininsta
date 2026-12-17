package mininsta

import java.io.File
import java.nio.file.Files

fun verify(file: File): Apk {
    tool("apksigner","verify","--verbose",file.absolutePath)
    tool("zipalign","-c","-P","16","4",file.absolutePath)
    val apk = Apk.read(file)
    apk.scan { _, dex ->
        for (cls in dex.classes) for (method in cls.methods)
            method.implementation?.instructions?.forEach { it.opcode }
    }
    println("Signature, alignment and DEX scan passed")
    return apk
}

fun publish(apk: Apk, changes: Map<String,ByteArray>, destination: File, key: File) {
    val output = destination.absoluteFile
    require(!output.exists() && output.extension == "apk") { "Choose a new .apk path" }
    require(key.isFile && !System.getenv("MININSTA_PASSWORD").isNullOrEmpty()) {
        "Set MININSTA_KEY and MININSTA_PASSWORD for signing"
    }
    val dir = Files.createTempDirectory(output.parentFile.toPath(),"mininsta-").toFile()
    try {
        val raw = File(dir,"raw.apk")
        val aligned = File(dir,"aligned.apk")
        val signed = File(dir,"signed.apk")
        check(apk.file.sha() == apk.hash)
        rebuild(apk.file,raw,changes)
        tool("zipalign","-P","16","4",raw.path,aligned.path)
        tool("apksigner","sign","--ks",key.absolutePath,"--ks-pass","env:MININSTA_PASSWORD",
            "--out",signed.path,aligned.path)
        val result = verify(signed)
        check(result.metadata == apk.metadata) { "Package metadata changed" }
        checkPreserved(apk.file, signed, changes.keys)
        check(apk.file.sha() == apk.hash) { "Input changed during patching" }
        java.util.zip.ZipFile(signed).use { zip ->
            for ((name,data) in changes) check(zip.getInputStream(zip.getEntry(name)).use {
                it.readBytes().contentEquals(data)
            })
        }
        Files.move(signed.toPath(),output.toPath())
        println("Saved $output SHA256 ${result.hash}")
    } finally { dir.deleteRecursively() }
}
