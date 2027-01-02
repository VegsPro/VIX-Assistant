plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.vegspro.vixassistant"
    compileSdk = 36
    defaultConfig {
        ndk { abiFilters += setOf("arm64-v8a") }
        applicationId = "com.vix.assistant.ms"
        minSdk = 26
        targetSdk = 35
        versionCode = 54
        versionName = "0.27.5" // Voice startup indicator and headless background assistant execution
    }
    signingConfigs {
        create("release") {
            val storeFilePath = System.getenv("ANDROID_KEYSTORE_PATH")
            if (!storeFilePath.isNullOrBlank()) {
                storeFile = file(storeFilePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    androidResources { noCompress += "mp4" }
    packaging {
        jniLibs {
            // Soniqo speech SDK and the direct Java KWS API both use the same ORT 1.27 runtime.
            pickFirsts += "**/libonnxruntime.so"
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7") {
        version { strictly("2.8.7") }
    }
    implementation("androidx.core:core-ktx:1.15.0") { version { strictly("1.15.0") } }
    implementation("androidx.core:core:1.15.0") { version { strictly("1.15.0") } }
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("com.github.slaviboy:SiriAnimation:1.0.0")
    implementation("com.github.skydoves:cloudy:0.7.1")
    implementation("audio.soniqo:speech:0.0.30")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.27.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("io.github.webrtc-sdk:android:150.7871.10")
    testImplementation("junit:junit:4.13.2")
    // Use the real JSON implementation in local JVM tests instead of Android's mockable stub.
    testImplementation("org.json:json:20240303")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
