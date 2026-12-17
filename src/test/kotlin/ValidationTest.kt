package mininsta

import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

class ValidationTest {
    @Test fun storedAssetsAndStaleSignatures() {
        val input = Files.createTempFile("archive", ".apk").toFile()
        val output = Files.createTempFile("rebuilt", ".apk").toFile()
        try {
            val data = "sample asset".toByteArray()
            ZipOutputStream(input.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("assets/example").apply {
                    method = ZipEntry.STORED
                    size = data.size.toLong()
                    crc = java.util.zip.CRC32().apply { update(data) }.value
                    comment = "preserve"
                })
                zip.write(data)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("META-INF/OLD.RSA"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("stamp-cert-sha256"))
                zip.write(ByteArray(32))
                zip.closeEntry()
            }
            rebuild(input, output, emptyMap())
            checkPreserved(input, output, emptySet())
            java.util.zip.ZipFile(output).use {
                assertNull(it.getEntry("META-INF/OLD.RSA"))
                assertNull(it.getEntry("stamp-cert-sha256"))
                assertEquals("preserve", it.getEntry("assets/example").comment)
            }
            rebuild(input, output, mapOf("assets/example" to byteArrayOf(42)))
            assertFailsWith<IllegalStateException> { checkPreserved(input, output, emptySet()) }
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test fun dependencyCycle() {
        val cycle = object : Patch {
            override val id = "cycle"
            override val dependencies = listOf(id)
            override val description = "invalid"
            override fun prepare(apk: Apk) = error("should never execute")
        }
        assertFailsWith<IllegalArgumentException> { order(listOf(cycle), listOf(cycle.id)) }
    }

    @Test fun singleSignalRejected() {
        assertFailsWith<IllegalArgumentException> { Fingerprint("weak", { true }) }
    }

    @Test fun missingSecondaryDex() {
        val file = Files.createTempFile("gap", ".apk").toFile()
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                for (name in listOf("AndroidManifest.xml", "classes.dex", "classes3.dex")) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.closeEntry()
                }
            }
            val failure = assertFailsWith<IllegalArgumentException> { Apk.read(file) }
            assertTrue("non-contiguous" in failure.message.orEmpty())
        } finally {
            file.delete()
        }
    }
}
