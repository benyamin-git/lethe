import java.io.File
import java.util.Base64
import org.gradle.api.tasks.Exec
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.chaquopy)
}

// Release signing is supplied by the environment. CI writes the keystore from
// LETHE_KEYSTORE_BASE64; local releases may point at a file instead.
val releaseStorePassword = providers.environmentVariable("LETHE_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("LETHE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("LETHE_KEY_PASSWORD").orNull
val releaseKeystoreBase64 = providers.environmentVariable("LETHE_KEYSTORE_BASE64").orNull
val releaseKeystoreFile = providers.environmentVariable("LETHE_KEYSTORE_FILE").orNull
val releaseKeystore: File? = when {
    !releaseKeystoreBase64.isNullOrBlank() -> {
        val decoded = layout.buildDirectory.file("keystore/lethe-release.keystore").get().asFile
        decoded.parentFile.mkdirs()
        decoded.writeBytes(Base64.getMimeDecoder().decode(releaseKeystoreBase64))
        decoded
    }
    !releaseKeystoreFile.isNullOrBlank() -> file(releaseKeystoreFile)
    else -> null
}
val releaseSigningConfigured = releaseKeystore != null &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()
val anySigningVariable = releaseKeystore != null ||
    !releaseStorePassword.isNullOrBlank() ||
    !releaseKeyAlias.isNullOrBlank() ||
    !releaseKeyPassword.isNullOrBlank()
check(!anySigningVariable || releaseSigningConfigured) {
    "Release signing needs LETHE_KEYSTORE_BASE64 (or LETHE_KEYSTORE_FILE), " +
        "LETHE_KEYSTORE_PASSWORD, LETHE_KEY_ALIAS and LETHE_KEY_PASSWORD."
}

android {
    namespace = "dev.benyamin.lethe"
    compileSdk = 37
    compileSdkMinor = 2
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "dev.benyamin.lethe"
        minSdk = 29
        targetSdk = 37
        versionCode = libs.versions.appVersionCode.get().toInt()
        versionName = libs.versions.appVersionName.get()

        testInstrumentationRunner = "dev.benyamin.lethe.HiltTestRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    sourceSets {
        getByName("main").jniLibs.srcDir(
            layout.buildDirectory.dir("generated/quickjs").get().asFile,
        )
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/libqjs.so"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }
}

tasks.matching { it.name == "packageRelease" || it.name == "bundleRelease" }.configureEach {
    doFirst {
        check(releaseSigningConfigured) {
            "Repeatable release builds need signing. Set LETHE_KEYSTORE_BASE64 " +
                "(or LETHE_KEYSTORE_FILE), LETHE_KEYSTORE_PASSWORD, LETHE_KEY_ALIAS " +
                "and LETHE_KEY_PASSWORD; see docs/release.md."
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

chaquopy {
    defaultConfig {
        version = "3.13"
        pip {
            install("yt-dlp==2026.12.12")
            install("yt-dlp-ejs==0.9.0")
            install("brotli==1.1.0")
            install("certifi==2026.11.20")
            install("pycryptodomex==3.21.0")
            install("requests==2.34.2")
            install("urllib3==2.8.1")
            install("websockets==17.4")
        }
    }
}

val buildQuickJs = tasks.register<Exec>("buildQuickJs") {
    val ndkDir = androidComponents.sdkComponents.ndkDirectory.get().asFile
    val script = rootProject.layout.projectDirectory.file("scripts/build-quickjs-android.sh")
    val outDir = layout.buildDirectory.dir("generated/quickjs")
    inputs.dir(rootProject.layout.projectDirectory.dir("third_party/quickjs-ng"))
    inputs.file(script)
    outputs.dir(outDir)
    commandLine(
        "bash",
        script.asFile.absolutePath,
        ndkDir.absolutePath,
        outDir.get().asFile.absolutePath,
    )
}

tasks.named("preBuild") {
    dependsOn(buildQuickJs)
}

dependencies {
    constraints {
        // Hilt pulls Fragment 1.5.1; the accessibility test artifact pulls a
        // chain that needs 1.5.4. Keep one version across app and test.
        implementation(libs.androidx.fragment)
    }

    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.room3.runtime)
    implementation(libs.androidx.room3.paging)
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.haze)
    implementation(libs.ffmpeg.kit.audio)
    implementation(libs.smart.exception.java)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
    ksp(libs.androidx.room3.compiler)
    kspAndroidTest(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.paging.testing)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room3.testing)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.junit4.accessibility)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
}
