rootProject.name = "opensound"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":core:protocol", ":core:transport", ":core:device", ":core:domain", ":core:testing", ":app:android", ":app:desktop")
