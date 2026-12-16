import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.nova.downloader"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nova.downloader"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("boolean", "FULL_EXTRACTION_ENABLED", "false")
        }
        create("full") {
            dimension = "distribution"
            applicationIdSuffix = ".full"
            versionNameSuffix = "-full"
            buildConfigField("boolean", "FULL_EXTRACTION_ENABLED", "true")
        }
    }

    signingConfigs {
        create("localRelease") {
            storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        val keystorePropsFile = rootProject.file("keystore.properties")
        val envStoreFile = System.getenv("NOVA_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
        val envStorePassword = System.getenv("NOVA_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
        val envKeyAlias = System.getenv("NOVA_KEYSTORE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
        val envKeyPassword = System.getenv("NOVA_KEYSTORE_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
        val releaseProps = Properties().apply {
            if (keystorePropsFile.isFile) {
                keystorePropsFile.inputStream().use(::load)
            }
        }
        val resolvedStoreFile = envStoreFile ?: releaseProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
        val resolvedStorePassword = envStorePassword ?: releaseProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
        val resolvedKeyAlias = envKeyAlias ?: releaseProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
        val resolvedKeyPassword = envKeyPassword ?: releaseProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
        if (resolvedStoreFile != null && resolvedStorePassword != null && resolvedKeyAlias != null && resolvedKeyPassword != null) {
            create("release") {
                storeFile = rootProject.file(resolvedStoreFile)
                storePassword = resolvedStorePassword
                keyAlias = resolvedKeyAlias
                keyPassword = resolvedKeyPassword
            }
        }
    }

    buildTypes {
        release {
            val externalReleaseSigning = signingConfigs.findByName("release")
            signingConfig = externalReleaseSigning ?: signingConfigs.getByName("localRelease")
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2048m"
        }
    }
}

androidComponents {
    onVariants(selector().withFlavor("distribution" to "full")) { variant ->
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
    }
}

// Robolectric-backed Compose tests run against debug variants. Minified
// release variants do not expose Robolectric's synthetic ComponentActivity in
// their merged manifest, so release-unit-test duplication is disabled.
tasks.matching { it.name.endsWith("ReleaseUnitTest") }.configureEach {
    enabled = false
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Java 11/NIO runtime backports required by NewPipeExtractor on API 26–32
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

    // Core / platform
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.activity.compose)

    // Compose (versions managed by the BOM)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)

    // Lifecycle + Navigation
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)

    // DI — Hilt (KSP, no kapt)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Persistence (configured now, used from Phase 2+)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.tink.android)

    // Playback (used from Phase 6)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.ffmpeg.kit.full)

    // Networking (download engine, Phase 4)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)


    // Site extraction (YouTube/SoundCloud/Bandcamp/PeerTube/MediaCCC), pure JVM
    implementation(libs.newpipe.extractor)

    // Sideload `full` flavor only: embedded Python + yt-dlp + QuickJS site coverage
    "fullImplementation"(libs.youtubedl.android.library)

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    debugImplementation(libs.compose.ui.tooling)
}
