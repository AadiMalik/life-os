plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

// Firebase (sign-in) is switched on once the owner adds app/google-services.json.
// Without it the app still builds and works fully offline; sign-in shows as "not set up".
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.lifeos.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lifeos.app"
        minSdk = 26
        targetSdk = 35
        // CI passes its run number so each build installs over the one before (Play needs this too).
        versionCode = (System.getenv("LIFEOS_VERSION_CODE") ?: "1").toInt()
        versionName = "0.9." + (System.getenv("LIFEOS_VERSION_CODE") ?: "0")
        // Phones in Pakistan are ARM. Leaving out x86 (emulator-only) halves the native
        // libraries (SQLCipher, ML Kit OCR). Newer x86 emulator images still run ARM apps.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        // The chat server (server/ in this repo), e.g. https://chat.example.com. Empty until the
        // owner deploys it; set with -Plifeos.chatServer=... or the LIFEOS_CHAT_SERVER variable.
        val chatServer = (findProperty("lifeos.chatServer") as String?) ?: System.getenv("LIFEOS_CHAT_SERVER") ?: ""
        buildConfigField("String", "CHAT_SERVER", "\"${chatServer.trimEnd('/')}\"")
    }

    signingConfigs {
        // A fixed, committed debug key so every build (local or CI) has the same
        // fingerprint, which Google sign-in needs. It is NOT used for releases.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The real release key. It is never committed: CI writes it from the RELEASE_KEYSTORE_BASE64
        // secret and passes the passwords as variables (docs/RELEASE.md). Without them release
        // builds are left unsigned.
        val releaseStore = System.getenv("LIFEOS_RELEASE_STORE")
        if (releaseStore != null && file(releaseStore).exists()) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = System.getenv("LIFEOS_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("LIFEOS_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("LIFEOS_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        // Compressed native libraries: the APK people download from Releases is about half the size.
        jniLibs.useLegacyPackaging = true
        // The on-device model only runs on 64-bit phones (LocalAi.capable), so its 32-bit library is dead weight.
        jniLibs.excludes += "lib/armeabi-v7a/libllm_inference_engine_jni.so"
    }
    testOptions {
        // Robolectric needs the app's resources (fonts, strings) to draw screens in unit tests.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric downloads Android jars while tests run. Google's copy of Maven Central
            // is steadier than Maven Central itself (which rate-limits CI and cloud machines).
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
        }
    }
}

// Screenshot tests: `./gradlew recordRoborazziDebug` draws every key screen into docs/screenshots/.
roborazzi {
    outputDir.set(rootProject.file("docs/screenshots"))
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.text.recognition)
    // Voice and video calls (phone to phone; signals go through the encrypted chat).
    implementation(libs.webrtc)
    // "Hey Life" wake word, offline (the small model is downloaded once when the user turns it on).
    implementation(libs.vosk.android)
    // Optional on-device language model for free-form questions (the user adds the model file).
    implementation(libs.mediapipe.genai)
    implementation(libs.tesseract4android)
    // End-to-end chat encryption: X25519, Ed25519, HKDF, AES-GCM (Apache 2.0).
    implementation(libs.tink.android)
    // Chat server connection (WebSocket + HTTPS).
    implementation(libs.okhttp)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.firestore)
    implementation(libs.androidx.work)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.google.id)
    implementation(libs.kotlinx.coroutines.play.services)
    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.okhttp.mockwebserver)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.androidx.ui.test.manifest)
}
