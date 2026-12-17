import java.util.UUID

plugins {
    kotlin("jvm") version "2.2.21"
    application
}
repositories {
    mavenCentral()
    google()
}
dependencies {
    implementation("com.android.tools.smali:smali-dexlib2:3.0.9")
    testImplementation(kotlin("test-junit"))
}
application { mainClass.set("mininsta.MainKt") }
kotlin { jvmToolchain(21) }
tasks.test {
    if (System.getenv("MININSTA_ORIGINAL") != null) maxHeapSize = "1536m"
    environment("MININSTA_KEY", file("build/fixture/test.p12"))
    environment("MININSTA_PASSWORD", UUID.randomUUID().toString())
    environment("MININSTA_EXTENSION", file("build/fixture/runtime/RuntimeLabel/classes.dex"))
    inputs.dir("test-app")
    inputs.dir("extensions")
    outputs.upToDateWhen { false }
    environment("MININSTA_BT", System.getenv("MININSTA_BT") ?: "")
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
