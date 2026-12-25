plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
}

android {
    namespace = "app.swipeclean"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        manifestPlaceholders["appLabel"] = "SwipeClean"
        applicationId = "app.swipeclean"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        // A separate app, so test settings and data never carry into the real one.
        debug { applicationIdSuffix = ".debug"
            // Both can be installed; the name tells them apart.
            manifestPlaceholders["appLabel"] = "SwipeClean Test" }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal use: signed with the local debug key so it can be installed directly.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // One APK per CPU type: arm64 for phones, x86_64 for the emulator.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
        }
    }

    // Embedding runs on the CPU, so the GPU delegate is not shipped.
    packaging { jniLibs.excludes += "**/libLiteRtClGlAccelerator.so" }

    // The model is memory-mapped, so it must stay uncompressed.
    androidResources { noCompress += listOf("tflite", "onnx") }
}

// The upgrade test builds old databases from the exported schemas.
android.sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")

room3 { schemaDirectory("$projectDir/schemas") }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.unstyled)
    implementation(libs.lucide)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.coil.compose)
    implementation(libs.telephoto)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.compose)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.sqlite.bundled)
    implementation(libs.datastore)
    implementation(libs.work)
    implementation(libs.mediapipe.vision)
    implementation(libs.opencv)
    implementation(libs.onnxruntime)
    implementation(libs.mlkit.text)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.test.ext)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.test.manifest)
}

// Device tests create, trash and delete media, and uninstall the app afterwards.
// They may only run on an emulator, never on a real phone with real photos.
tasks.configureEach {
    if (name.startsWith("connected")) {
        doFirst {
            check(System.getenv("ANDROID_SERIAL")?.startsWith("emulator-") == true) {
                "Set ANDROID_SERIAL to an emulator (e.g. emulator-5554) before running device tests."
            }
        }
    }
}
