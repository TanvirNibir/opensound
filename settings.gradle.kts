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

include(":core:protocol", ":core:transport", ":app:android", ":app:desktop")
