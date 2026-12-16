// Packet framing, commands, parsers. Pure Kotlin, no I/O.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "io.github.tanvirnibir.opensound.core.protocol"
        compileSdk =
            libs.versions.android.compileSdk
                .get()
                .toInt()
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        // Runs commonTest on the Android host JVM too.
        withHostTest {}
    }
    jvm()

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

// Capture fixtures (docs/captures) are read by jvmTest; declared as an input so edits re-run the tests.
tasks.withType<Test>().configureEach {
    val captures = rootProject.file("docs/captures")
    inputs.dir(captures)
    systemProperty("opensound.captures", captures.absolutePath)
}
