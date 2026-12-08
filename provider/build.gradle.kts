// the podcast provider: plain kotlin against Mochy's module api, turned into dex and packed into a .mochypck
import groovy.json.JsonSlurper

plugins {
    kotlin("jvm") version "2.3.10"
    kotlin("plugin.serialization") version "2.3.10"
}

kotlin {
    jvmToolchain(21)
}

// Mochy's own module api and bridge (scripts/fetch-sdk.sh puts them in sdk/mochy-music, or point mochyAppDir at a
// checkout of the app). They're built into the pack itself: the bridge is the half of the wire that runs inside the pack
val appDir = rootProject.file(providers.gradleProperty("mochyAppDir").orElse("sdk/mochy-music").get())
check(File(appDir, "modules/api/src/main/kotlin").isDirectory) {
    "Mochy's module api isn't at $appDir. Run scripts/fetch-sdk.sh first, or pass -PmochyAppDir=/path/to/mochy-music"
}
sourceSets.main {
    kotlin.srcDir(File(appDir, "modules/api/src/main/kotlin"))
    kotlin.srcDir(File(appDir, "modules/bridge/src/main/kotlin"))
}

val packDir = rootProject.layout.projectDirectory.dir("pack")
val packSpec = packDir.file("pack.json")

@Suppress("UNCHECKED_CAST")
val packVersion = (JsonSlurper().parse(packSpec.asFile) as Map<String, Any?>)["version"] as String
version = packVersion

val d8 by configurations.creating
val mochypck by configurations.creating

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    testImplementation("junit:junit:4.13.2")

    d8("com.android.tools:r8lib:8.13.19@jar")
    // the version is only a placeholder: settings.gradle.kts swaps it for the SDK checkout
    mochypck("com.github.realidkroo.mochypck:compiler:1.0.0")
}

tasks.test {
    useJUnit()
    // the tests check the code against pack.json, so the two can't drift apart
    systemProperty("pack.spec", packSpec.asFile.absolutePath)
    inputs.file(packSpec)
}

val packOut = layout.buildDirectory.dir("pack")

// mochy never installs this "apk", it only reads classes.dex out of it, so a zip with the dex inside is all it has to be
val dexProviders by tasks.registering(JavaExec::class) {
    group = "mochy"
    description = "Turns the provider and everything it runs on into dex code"
    val jar = tasks.jar
    val runtime = configurations.runtimeClasspath
    val out = packOut.map { it.file("providers.zip") }
    dependsOn(jar)
    inputs.files(jar, runtime)
    outputs.file(out)
    classpath = d8
    mainClass.set("com.android.tools.r8.D8")
    doFirst {
        out.get().asFile.parentFile.mkdirs()
        args = listOf(
            "--release",
            "--min-api", "26",
            "--lib", System.getProperty("java.home"),
            "--output", out.get().asFile.absolutePath,
        ) + (jar.get().outputs.files + runtime.get().files).map { it.absolutePath }
    }
}

val compilePack by tasks.registering(JavaExec::class) {
    group = "mochy"
    description = "Builds mochy-podcasts.mochypck, the file people add in Mochy"
    val apk = dexProviders.map { it.outputs.files.singleFile }
    val out = packOut.map { it.file("mochy-podcasts-$packVersion.mochypck") }
    dependsOn(dexProviders)
    inputs.file(packSpec)
    inputs.dir(packDir.dir("assets"))
    inputs.files(apk)
    outputs.file(out)
    classpath = mochypck
    mainClass.set("com.mochyy.mochypck.compiler.MainKt")
    doFirst {
        args = listOf(
            "compile",
            "--spec", packSpec.asFile.absolutePath,
            "--apk", apk.get().absolutePath,
            "--out", out.get().asFile.absolutePath,
        )
    }
}

val verifyPack by tasks.registering(JavaExec::class) {
    group = "mochy"
    description = "Checks every hash in the built pack, the way Mochy does before loading it"
    val pack = compilePack.map { it.outputs.files.singleFile }
    dependsOn(compilePack)
    classpath = mochypck
    mainClass.set("com.mochyy.mochypck.compiler.MainKt")
    doFirst { args = listOf("verify", pack.get().absolutePath) }
}

tasks.register("pack") {
    group = "mochy"
    description = "Tests the provider, then builds and verifies the .mochypck"
    dependsOn(tasks.test, verifyPack)
}
