// Mochy Podcasts: a podcast catalog for Mochy Music, built into a .mochypck with the mochypck SDK
@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral { content { excludeModule("com.android.tools", "r8lib") } }
        // d8, the tool that turns jvm classes into the dex code android runs, straight from google's own release bucket
        ivy {
            name = "r8-releases"
            url = uri("https://storage.googleapis.com/r8-releases/raw")
            patternLayout { artifact("[revision]/[artifact].[ext]") }
            metadataSources { artifact() }
            content { includeModule("com.android.tools", "r8lib") }
        }
    }
}

rootProject.name = "mochy-podcasts"

// the mochypck SDK (module api, bridge and pack compiler) is built from source next to this project:
// scripts/fetch-sdk.sh puts the pinned commit in sdk/mochypck, or point mochypckDir at your own checkout
val sdkDir = file(providers.gradleProperty("mochypckDir").orElse("sdk/mochypck").get())
check(File(sdkDir, "settings.gradle.kts").isFile) {
    "The mochypck SDK isn't at $sdkDir. Run scripts/fetch-sdk.sh first, or pass -PmochypckDir=/path/to/mochypck"
}
includeBuild(sdkDir)

include(":provider")
