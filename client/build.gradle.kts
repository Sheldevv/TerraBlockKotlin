plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":core"))
    implementation("uk.co.electronstudio.jaylib:jaylib:6.2.0-0")
}

kotlin {
    jvmToolchain(17)
    // JVM default methods so a Java client mod only overrides what it uses.
    compilerOptions {
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

application {
    mainClass.set("terrablock.client.MainKt")
}

/**
 * Writes `assets/index.txt` next to the sprites.
 *
 * Listing the classpath cannot be done in a GraalVM native image, so the native
 * binary needs a manifest to know which sprites are embedded and where they go
 * once unpacked into the data directory.
 */
val generateAssetIndex = tasks.register("generateAssetIndex") {
    val assetsDir = layout.projectDirectory.dir("src/main/resources/assets")
    val outputDir = layout.buildDirectory.dir("generated/asset-index")
    inputs.dir(assetsDir).withPropertyName("assets")
    outputs.dir(outputDir).withPropertyName("index")
    doLast {
        val root = assetsDir.asFile
        val target = outputDir.get().dir("assets").asFile
        target.mkdirs()
        val entries = root.walkTopDown()
            .filter { it.isFile && it.name != "index.txt" }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
        outputDir.get().file("assets/index.txt").asFile.writeText(entries.joinToString("\n") + "\n")
        logger.info("[assets] indexed ${entries.size} files")
    }
}

sourceSets.named("main") {
    resources.srcDir(generateAssetIndex)
}

// Run from the project root so `assets/` and `mods/` in the workspace win over
// the copies bundled on the classpath.
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
    standardInput = System.`in`
}

/** Single-file runnable client jar: `java -jar TerraBlock-client.jar`. */
val fatJar = tasks.register<Jar>("fatJar") {
    archiveBaseName.set("TerraBlock-client")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "terrablock.client.MainKt"
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
    }
}

tasks.named("build") {
    dependsOn(fatJar)
}
