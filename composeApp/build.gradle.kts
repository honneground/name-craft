import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val androidEnabled = rootProject.findProject(":androidApp") != null
if (androidEnabled) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
}

val appVersion = providers.gradleProperty("appVersion").get()

/** Puts the version from gradle.properties where the app can show it. */
abstract class WriteAppInfo : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:OutputDirectory
    abstract val directory: DirectoryProperty

    @TaskAction
    fun write() = directory.file("com/namecraft/AppInfo.kt").get().asFile.run {
        parentFile.mkdirs()
        writeText("package com.namecraft\n\nconst val APP_VERSION = \"${version.get()}\"\n")
    }
}

val writeAppInfo = tasks.register<WriteAppInfo>("writeAppInfo") {
    version = appVersion
    directory = layout.buildDirectory.dir("generated/appInfo")
}

/** Tells the pages that are still open in a browser which version is on the server now. */
abstract class WriteWebVersion : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:OutputDirectory
    abstract val directory: DirectoryProperty

    @TaskAction
    fun write() = directory.file("version.json").get().asFile.writeText("{\"version\":\"${version.get()}\"}\n")
}

val writeWebVersion = tasks.register<WriteWebVersion>("writeWebVersion") {
    version = appVersion
    directory = layout.buildDirectory.dir("generated/webVersion")
}

kotlin {
    if (androidEnabled) {
        @Suppress("UnstableApiUsage")
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("androidLibrary") {
            namespace = "com.namecraft.shared"
            compileSdk {
                version = release(37) {
                    minorApiLevel = 1
                }
            }
            minSdk = 24
            androidResources {
                enable = true
            }
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_21)
            }
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig {
                outputFileName = "composeApp.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain { kotlin.srcDir(writeAppInfo) }
        wasmJsMain { resources.srcDir(writeWebVersion) }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }

        getByName("desktopMain") {
            kotlin.srcDir("src/jvmShared/kotlin")
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }

        getByName("desktopTest") {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }

        if (androidEnabled) {
            getByName("androidMain") {
                kotlin.srcDir("src/jvmShared/kotlin")
                dependencies {
                    implementation(libs.androidx.activity.compose)
                }
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    // Test classes share nothing, and drawing the screens takes most of the time.
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
}

compose.resources {
    publicResClass = true
    packageOfResClass = "namecraft.composeapp.generated.resources"
    generateResClass = always
}

compose.desktop {
    application {
        mainClass = "com.namecraft.MainKt"
        // WindowsTitleBar calls the system library for window decorations.
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        // The check for updates has to get through where only a proxy leads to the internet.
        jvmArgs("-Djava.net.useSystemProxies=true")

        nativeDistributions {
            targetFormats(
                TargetFormat.Dmg,
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Deb,
            )
            packageName = "Name Craft"
            packageVersion = appVersion
            description = "Cross-platform offline batch file renamer"
            vendor = "Name Craft"
            modules("java.desktop", "java.instrument", "java.logging", "java.naming", "jdk.unsupported")

            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menuGroup = "Name Craft"
                upgradeUuid = "b84c7c9e-3a41-4f5b-9f0c-7c2f0c5b8c21"
                shortcut = true
            }
            macOS {
                iconFile.set(project.file("icons/icon.icns"))
                bundleID = "com.namecraft.app"
                infoPlist {
                    // Finder can pass folders to the app without making it their default handler.
                    extraKeysRawXml = """
                        <key>CFBundleDocumentTypes</key>
                        <array><dict>
                            <key>CFBundleTypeName</key><string>Folder</string>
                            <key>CFBundleTypeRole</key><string>Editor</string>
                            <key>LSHandlerRank</key><string>Alternate</string>
                            <key>LSItemContentTypes</key><array><string>public.folder</string></array>
                        </dict></array>
                    """.trimIndent()
                }
                // The packaging tool refuses versions below 1 on a Mac. The task below puts the real one in.
                if (appVersion.startsWith("0.")) packageVersion = "1.0.0"
            }
            linux {
                iconFile.set(project.file("icons/icon.png"))
                packageName = "name-craft"
                debMaintainer = "maintainers@namecraft.local"
            }
        }
    }
}

if (appVersion.startsWith("0.") && System.getProperty("os.name").startsWith("Mac")) {
    tasks.withType<AbstractJPackageTask>().matching { it.name == "createDistributableImpl" }.configureEach {
        val version = appVersion
        val folder = destinationDir
        doLast {
            fun run(vararg command: String) {
                val exit = ProcessBuilder(*command).inheritIO().start().waitFor()
                check(exit == 0) { "${command.first()} failed with $exit" }
            }
            val bundle = folder.get().asFile.resolve("Name Craft.app")
            for (key in listOf("CFBundleShortVersionString", "CFBundleVersion")) {
                run("/usr/libexec/PlistBuddy", "-c", "Set :$key $version", "$bundle/Contents/Info.plist")
            }
            // The change breaks the signature, and Apple Silicon starts nothing without one.
            run("/usr/bin/codesign", "--force", "--deep", "--sign", "-", bundle.path)
        }
    }
}
