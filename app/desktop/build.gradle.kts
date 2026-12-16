plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

dependencies {
    implementation(libs.compose.material3)
}

compose.desktop {
    application {
        mainClass = "io.github.tanvirnibir.opensound.desktop.MainKt"
    }
}
