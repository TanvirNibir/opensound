plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.tanvirnibir.opensound"
    compileSdk {
        version =
            release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
    }

    defaultConfig {
        applicationId = "io.github.tanvirnibir.opensound"
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.compileSdk
                .get()
                .toInt()
        versionCode = 1
        versionName = "0.0.1"
    }
}

dependencies {
    implementation(project(":core:protocol"))
    implementation(project(":core:device"))
    implementation(project(":core:transport"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.material3)
}
