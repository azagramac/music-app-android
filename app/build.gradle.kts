import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.Properties
import groovy.json.JsonSlurper


val keystorePropertiesFile = layout.projectDirectory.file("../keystore.properties").asFile
val keystoreProperties = Properties()

if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val releaseStorePath = keystoreProperties.getProperty("storeFile")
val releaseStorePassword = keystoreProperties.getProperty("storePassword")
val releaseKeyAlias = keystoreProperties.getProperty("keyAlias")
val releaseKeyPassword = keystoreProperties.getProperty("keyPassword")

val releaseKeystoreFile = releaseStorePath?.takeIf { it.isNotBlank() }?.let {
    rootProject.file(it).takeIf { f -> f.exists() && f.length() > 0 }
        ?: file(it).takeIf { f -> f.exists() && f.length() > 0 }
}

val isSigningConfigured = releaseKeystoreFile != null &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "dev.azagra.music"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "dev.azagra.music"
        minSdk = 33
        targetSdk = 37
        versionCode = 24
        versionName = (findProperty("appVersionName") as String?)?.takeIf { it.isNotBlank() } ?: "2.2.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("boolean", "HAS_NOTHING_GLYPH", "true")
            buildConfigField("boolean", "HAS_IN_APP_UPDATER", "true")
        }
        create("foss") {
            dimension = "distribution"
            buildConfigField("boolean", "HAS_NOTHING_GLYPH", "false")
            buildConfigField("boolean", "HAS_IN_APP_UPDATER", "false")
        }
    }

    val debugStorePath = keystoreProperties.getProperty("debugStoreFile")
    val debugStorePassword = keystoreProperties.getProperty("debugStorePassword")
    val debugKeyAlias = keystoreProperties.getProperty("debugKeyAlias")
    val debugKeyPassword = keystoreProperties.getProperty("debugKeyPassword")

    val debugKeystoreFile = debugStorePath?.takeIf { it.isNotBlank() }?.let {
        rootProject.file(it).takeIf { f -> f.exists() && f.length() > 0 }
            ?: file(it).takeIf { f -> f.exists() && f.length() > 0 }
    }

    val isDebugSigningConfigured = debugKeystoreFile != null &&
        !debugStorePassword.isNullOrBlank() &&
        !debugKeyAlias.isNullOrBlank() &&
        !debugKeyPassword.isNullOrBlank()

    signingConfigs {
        if (isDebugSigningConfigured) {
            getByName("debug") {
                storeFile = debugKeystoreFile
                this.storePassword = debugStorePassword
                this.keyAlias = debugKeyAlias
                this.keyPassword = debugKeyPassword
            }
        }
        create("release") {
            if (isSigningConfigured) {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (isSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        disable += "MissingTranslation"
        abortOnError = false
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        jniLibs {
            keepDebugSymbols.add("**/libandroidx.graphics.path.so")
        }
    }
}

base {
    archivesName = "Music"
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.media)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.rtsp)
    implementation(libs.androidx.media3.exoplayer.smoothstreaming)
    implementation(libs.androidx.media3.exoplayer.midi)
    implementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.database)
    implementation(libs.androidx.media3.session)
    implementation(libs.nextlib.media3ext)
    add("fullImplementation", fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    implementation(libs.okhttp)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.animation.graphics)
    implementation(libs.coil.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.profileinstaller)

    implementation(libs.gson)
    implementation(libs.jaudiotagger)
    implementation(libs.androidx.room3.runtime)
    ksp(libs.androidx.room3.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

val copyChangelogs = tasks.register("copyChangelogs") {
    val changelogDir = rootProject.file("fastlane/metadata/android/en-US/changelogs")
    val assetsChangelogDir = layout.projectDirectory.dir("src/main/assets/changelogs").asFile

    inputs.dir(changelogDir)
    outputs.dir(assetsChangelogDir)

    doLast {
        val latestFile = changelogDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".txt") }
            ?.mapNotNull { file ->
                file.name.removeSuffix(".txt").toIntOrNull()?.let { code -> code to file }
            }
            ?.maxByOrNull { it.first }
            ?.second

        assetsChangelogDir.mkdirs()
        assetsChangelogDir.listFiles()?.forEach { file ->
            if (latestFile == null || file.name != latestFile.name) {
                file.delete()
            }
        }

        if (latestFile != null) {
            latestFile.copyTo(File(assetsChangelogDir, latestFile.name), overwrite = true)
        }
    }
}

tasks.named("preBuild") {
    dependsOn(copyChangelogs)
}

val requireReleaseSigning = (findProperty("requireReleaseSigning") as String?)
    ?.equals("true", ignoreCase = true) == true

gradle.taskGraph.whenReady {
    val wantsReleaseBuild = allTasks.any { task ->
        task.project == project &&
            task.name.endsWith("Release", ignoreCase = true) &&
            (task.name.startsWith("assemble") ||
                task.name.startsWith("bundle") ||
                task.name.startsWith("package"))
    }
    if (requireReleaseSigning && wantsReleaseBuild && !isSigningConfigured) {
        throw GradleException(
            "Release signing is required (-PrequireReleaseSigning=true) but not configured. Provide keystore.properties with valid storeFile, storePassword, keyAlias, and keyPassword."
        )
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}
