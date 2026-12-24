import java.util.Properties

rootProject.name = "name-craft"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

fun hasAndroidSdk(): Boolean {
    if (System.getProperty("enableAndroid") == "true") return true
    if (providers.gradleProperty("enableAndroid").orNull == "true") return true
    if (!System.getenv("ANDROID_HOME").isNullOrBlank()) return true
    if (!System.getenv("ANDROID_SDK_ROOT").isNullOrBlank()) return true
    val localProps = file("local.properties")
    if (localProps.isFile) {
        val props = Properties()
        localProps.inputStream().use { props.load(it) }
        val sdkDir = props.getProperty("sdk.dir")
        if (!sdkDir.isNullOrBlank() && file(sdkDir).exists()) return true
    }
    return false
}

include(":composeApp")

if (hasAndroidSdk()) {
    include(":androidApp")
} else {
    logger.lifecycle("Name Craft: Android SDK not detected; skipping :androidApp and androidLibrary target. Set ANDROID_HOME or local.properties sdk.dir to enable Android.")
}
