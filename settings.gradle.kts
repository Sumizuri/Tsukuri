rootProject.name = "Tsukuri"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

// Lets Gradle fetch the full Java the app is packaged with.
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

// The engine that runs the sources. It is the submodule of the engine repo, or a folder of your own named with -Phashiri or beside this project.
val engine = listOfNotNull(providers.gradleProperty("hashiri").orNull, "engine", "../hashiri")
    .map(::file)
    .firstOrNull { it.resolve("settings.gradle.kts").isFile }
    ?: error("The engine is missing. Run git submodule update --init, or clone https://github.com/Sumizuri/Hashiri beside this folder as hashiri.")
includeBuild(engine) { name = "hashiri" }
include(":app")
include(":android")
