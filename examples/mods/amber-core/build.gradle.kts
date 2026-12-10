plugins {
    kotlin("jvm")
}

/**
 * The Amber Workshop example core mod.
 *
 * `./gradlew :example-amber:jar` writes `examples/mods/amber.jar`, which is a
 * complete mod: classes, the `META-INF/services` entry [ModLoader] looks for, and
 * the sprites it unpacks at start-up.
 */
kotlin {
    jvmToolchain(17)
    compilerOptions {
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

dependencies {
    // The game provides these at runtime; the jar must not bundle them.
    compileOnly(project(":core"))
    compileOnly(kotlin("stdlib"))
}

tasks.jar {
    archiveFileName.set("amber.jar")
    destinationDirectory.set(rootDir.resolve("examples/mods"))
    // Ship the art that lives beside the source mod so there is one copy of it.
    from(rootDir.resolve("examples/mods/amber/textures")) {
        into("textures")
    }
    manifest {
        attributes(
            "Implementation-Title" to "Amber Workshop",
            "Implementation-Version" to "1.0.0",
        )
    }
}
