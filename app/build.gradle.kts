import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

// Builds with -Pscratch go to their own folder, so a running copy of the app keeps its classes.
if (providers.gradleProperty("scratch").isPresent) layout.buildDirectory.set(layout.projectDirectory.dir("build-scratch"))

// The system that builds. jpackage only makes the app of the system it runs on.
val buildOs = System.getProperty("os.name").lowercase().let { os ->
    when {
        "win" in os -> "windows"
        "mac" in os -> "macos"
        else -> "linux"
    }
}
val onWindows = buildOs == "windows"

// JavaFX ships one jar per system, so the page view picks the one for the computer that builds.
val fxPlatform = System.getProperty("os.arch").contains("aarch64").let { arm ->
    when (buildOs) {
        "windows" -> "win"
        "macos" -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}
val appVersion = providers.gradleProperty("app.version").getOrElse("1.0.0")

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvmToolchain(21)
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "TsukuriShared"
            isStatic = true
            binaryOption("bundleId", "com.notakari.tsukuri.shared")
        }
    }

    // Nearly all of Tsukuri is written once in commonMain. What the desktop and Android do alike with Java is in jvmSharedMain.
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvmShared") {
                withJvm()
                withCompilations { it.target.platformType == KotlinPlatformType.androidJvm }
            }
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
        optIn.addAll("kotlin.uuid.ExperimentalUuidApi", "kotlin.io.encoding.ExperimentalEncodingApi")
    }

    android {
        namespace = "com.notakari.tsukuri.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation("com.notakari:hashiri")
            implementation("com.notakari:hashiri-jar")
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.materialIcons)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ksoup)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        getByName("jvmSharedMain").dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.kotlinx.coroutinesAndroid)
        }
        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.jna)
            val fx = libs.versions.javafx.get()
            listOf("base", "graphics", "controls", "media", "web", "swing").forEach { implementation("org.openjfx:javafx-$it:$fx:$fxPlatform") }
            implementation("org.openjfx:jdk-jsobject:$fx")
            runtimeOnly("org.slf4j:slf4j-nop:2.0.17")
        }
    }
}

// The two files the engine needs beside the iPhone app, since a library can not carry files there.
val phoneFiles = tasks.register<Sync>("phoneFiles") {
    val engine = gradle.includedBuild("hashiri")
    dependsOn(engine.task(":hashiri-jar:slimJavaParts"), engine.task(":hashiri-jar:makeStarter"))
    from(engine.projectDir.resolve("jar/build/generated/javaParts/hashiri"), engine.projectDir.resolve("jar/build/generated/javaStarter/hashiri"))
    into(layout.buildDirectory.dir("phone-files"))
}

compose.desktop {
    application {
        mainClass = "com.notakari.tsukuri.MainKt"
        // A full Java 25 with jpackage, as JavaFX 25 needs Java 23 or newer and the Java of Android Studio has no jpackage.
        javaHome = javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(25))
            vendor.set(JvmVendorSpec.ADOPTIUM)
        }.get().metadata.installationPath.asFile.absolutePath
        jvmArgs += listOf("-Xss8m", "--enable-native-access=ALL-UNNAMED")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Tsukuri"
            packageVersion = appVersion
            description = "Source maker and tester"
            vendor = "Tsukuri"
            // The browser helper rides in the resources folder of the app.
            appResourcesRootDir.set(layout.buildDirectory.dir("app-resources"))
            windows {
                iconFile.set(project.file("icons/app-icon.ico"))
                menuGroup = "Tsukuri"
            }
            macOS {
                iconFile.set(project.file("icons/app-icon.icns"))
                bundleID = "com.notakari.tsukuri"
                dockName = "Tsukuri"
                appCategory = "public.app-category.developer-tools"
                // macOS wants a first number above zero, so a 0.x version is written as 1.0.0 in the bundle only. The app shows its real version.
                packageVersion = if (appVersion.startsWith("0.")) "1.0.0" else appVersion
            }
            linux {
                iconFile.set(project.file("icons/app-icon.png"))
                packageName = "tsukuri"
                debMaintainer = "not-akari@users.noreply.github.com"
                appCategory = "Development"
                menuGroup = "Development"
                shortcut = true
            }
            modules("java.net.http", "jdk.unsupported", "jdk.httpserver", "java.desktop", "java.scripting", "jdk.xml.dom")
        }
    }
}

apply(from = gradle.includedBuild("hashiri").projectDir.resolve("webhelper/helper.gradle.kts"))
apply(from = "launcher/pack.gradle.kts")

// jlink leaves the java command out, but the setup file starts the setup window with it.
tasks.withType<AbstractJLinkTask>().configureEach {
    val image = destinationDir
    val jdk = javaHome
    doLast {
        val name = if (onWindows) "java.exe" else "java"
        val added = File(jdk.get(), "bin/$name").copyTo(image.get().asFile.resolve("bin/$name"), overwrite = true)
        added.setExecutable(true)
        // The archive of the classes of Java itself, which jlink leaves out, so the setup and the first start are quicker.
        val run = ProcessBuilder(added.absolutePath, "-Xshare:dump").redirectErrorStream(true).start()
        val said = run.inputStream.bufferedReader().readText()
        if (run.waitFor() != 0) throw GradleException("The class archive of the runtime could not be made: $said")
        image.get().asFile.walk().filter { it.name.endsWith(".jsa") }.forEach { it.setWritable(true) }
    }
}

// Added after Compose sets the options, which would replace them otherwise. The app shows this version, since the Mac bundle may carry another.
// On Windows the installed app also reads the archive of its own classes once it has made it in the background. The app folder on Mac and Linux belongs to the system, so there is no archive there.
afterEvaluate {
    tasks.withType<AbstractJPackageTask>().configureEach {
        launcherJvmArgs.add("-Dtsukuri.version=$appVersion")
        if (onWindows) {
            launcherJvmArgs.add("-XX:SharedArchiveFile=\$APPDIR/tsukuri.jsa")
            // Java says on standard output when there is no archive yet, which would break the JSON of MCP. Its other warnings go to standard error.
            launcherJvmArgs.add("-Xlog:disable")
            launcherJvmArgs.add("-Xlog:all=warning,cds=off:stderr")
        }
    }
}

// Puts the browser helper where the app of this system takes its resources from.
val stageWebHelper = tasks.register<Copy>("stageWebHelper") {
    dependsOn("copyWebHelper")
    from(layout.buildDirectory.dir("webhelper"))
    into(layout.buildDirectory.dir("app-resources/$buildOs"))
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(stageWebHelper) }

// Where the dev build finds the browser helper. A packaged app finds it in its resources folder.
val webHelperExe = layout.buildDirectory.file(if (onWindows) "webhelper/hashiri-web.exe" else "webhelper/hashiri-web").get().asFile.absolutePath.replace('\\', '/')

// Writes a java argument file so the dev build runs as a command: java @app/build/tsukuri.args help
tasks.register("writeLauncher") {
    val jar = tasks.named<Jar>("jvmJar")
    val runtime = configurations.named("jvmRuntimeClasspath")
    val out = layout.buildDirectory.file("tsukuri.args")
    dependsOn(jar)
    inputs.files(runtime)
    outputs.file(out)
    doLast {
        val files = listOf(jar.get().archiveFile.get().asFile) + runtime.get().files
        val cp = files.joinToString(File.pathSeparator) { it.absolutePath.replace('\\', '/') }
        out.get().asFile.writeText("-Xss8m --enable-native-access=ALL-UNNAMED -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dtsukuri.webhelper=\"$webHelperExe\" -cp \"$cp\" com.notakari.tsukuri.MainKt\n")
    }
}

// The window run of the dev build also finds the browser helper.
tasks.withType<JavaExec>().configureEach {
    if (name == "run") {
        systemProperty("tsukuri.webhelper", webHelperExe)
        dependsOn("copyWebHelper")
    }
}
