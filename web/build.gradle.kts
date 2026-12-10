plugins {
    kotlin("jvm")
    id("org.teavm") version "0.9.2"
}

configurations.all {
    // The desktop raylib binding (JNI natives) must not leak into this module:
    // :web supplies its own com.raylib implementation and the duplicate class
    // would make the FQN ambiguous for the compiler.
    exclude(group = "uk.co.electronstudio.jaylib")
}

dependencies {
    implementation(project(":core"))
    implementation(kotlin("stdlib"))
    implementation(teavm.libs.jsoApis)
}

/**
 * Compile the real client sources against the browser raylib implementation
 * instead of depending on the client jar (which is bound to Jaylib's JNI API).
 */
sourceSets["main"].kotlin.srcDir("../client/src/main/kotlin")

java {
    sourceSets["main"].java.srcDir("src/main/java")
}

/**
 * TeaVM ships no `java.nio.file` / `java.util.zip` / `java.net` sockets. It
 * rewrites references to `java.*` into `org.teavm.classlib.java.*` with a `T`
 * prefix, so `src/main/java/org/teavm/classlib/...` holds the browser versions
 * of the classes the game needs.
 */
kotlin {
    jvmToolchain(17)
    compilerOptions {
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

teavm {
    all {
        mainClass.set("terrablock.web.WebMainKt")
        optimization.set(org.teavm.gradle.api.OptimizationLevel.BALANCED)
    }
    js {
        targetFileName.set("terrablock-web.js")
        addedToWebApp.set(false)
    }
    wasm {
        targetFileName.set("web.wasm")
        addedToWebApp.set(false)
    }
}
