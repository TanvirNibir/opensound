// Test doubles shared by module tests: FakeHeadset (captured replies) and FakeTransport.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "io.github.tanvirnibir.opensound.core.testing"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        withHostTest {}
    }
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(project(":core:protocol"))
            api(project(":core:transport"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
