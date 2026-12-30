import java.time.Duration
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Signing: keystore.properties (not committed) holds storeFile, storePassword, keyAlias, keyPassword.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// -PaceMom=true builds "Ace for Mom": its own app (dev.prism.android.mom) that opens in Hebrew, shows the big
// Spotify button and picture guide on Home, and never offers Ace's updates (they are signed with another key).
val mom = project.findProperty("aceMom") == "true"

// -Pabi=x86_64 builds an emulator APK; the default is arm64-v8a (practically every phone since 2017).
val targetAbis = (project.findProperty("abi") as String? ?: "arm64-v8a").split(",")

android {
    // Robolectric launches the real activity in unit tests (AppStartTest): it needs the app's resources.
    testOptions { unitTests { isIncludeAndroidResources = true } }
    namespace = "dev.prism.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.prism.android"
        minSdk = 29
        targetSdk = 35
        versionCode = 28
        versionName = "3.4.1"
        ndk { abiFilters += targetAbis }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "MOM", mom.toString())
        if (mom) {
            applicationIdSuffix = ".mom"
            versionNameSuffix = "-mom"
        }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The UI is English-only; dropping libraries' translations keeps the APK smaller.
    androidResources { localeFilters += "en" }

    packaging {
        // The yt-dlp/python/ffmpeg payloads are shipped as .so files and must stay extractable.
        jniLibs { useLegacyPackaging = true }
        resources { excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("dev.chrisbanes.haze:haze:1.6.10") // frosted glass (Apache 2.0)
    implementation("androidx.compose.animation:animation")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-process:2.9.1")
    // The Browse tab: document-start scripts in every frame, to notice when a video starts playing.
    implementation("androidx.webkit:webkit:1.18.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    // Video extraction and processing: yt-dlp + Python + QuickJS, and ffmpeg for merging/conversion.
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    // Thumbnails and playback.
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-ui:1.7.1")
    implementation("androidx.media3:media3-session:1.7.1")

    // The video library pulls in old versions of these with published CVEs; it only calls basic,
    // unchanged APIs (checked with javap), so newer releases are drop-in replacements.
    constraints {
        implementation("com.fasterxml.jackson.core:jackson-databind:2.17.2") { because("CVE fixes over 2.11.1") }
        implementation("commons-io:commons-io:2.16.1") { because("CVE-2021-29425, CVE-2024-47554") }
        implementation("org.apache.commons:commons-compress:1.26.2") { because("CVE-2024-25710, CVE-2024-26308 and older") }
    }

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// A test that never ends must fail the build and say which one it was, not hold the release for hours.
tasks.withType<Test>().configureEach {
    timeout.set(Duration.ofMinutes(12))
    testLogging { events("started", "failed") }
}
