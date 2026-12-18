plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.wultonhan.cursorxr"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.wultonhan.cursorxr"
        minSdk = 35
        targetSdk = 35
        versionCode = 11
        versionName = "1.0.0"
        resValue("string", "product_name", rootProject.name)
        resValue("string", "app_name", rootProject.name)

        ndk { abiFilters.add("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    androidResources {
        // AssetFileDescriptor requires a contiguous entry in the APK.
        noCompress += listOf("jpg", "wav", "mp4", "mov", "heic", "heif", "bundle", "onnx")
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation(fileTree("libs") { include("*.aar") })
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.spatial.ui.sense)
    implementation("com.pico.spatial.ml:securemr:6.3.4")
    implementation("com.pico.spatial.ml:readback:6.3.4")
    implementation(libs.spatial.ui.tracking)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    testImplementation(libs.junit)
}

// Spatial supplies its own Compose 3D implementation of these artifacts.
configurations.configureEach {
    exclude(group = "androidx.compose.ui", module = "ui")
    exclude(group = "androidx.compose.ui", module = "ui-graphics")
    exclude(group = "androidx.compose.ui", module = "ui-text")
    exclude(group = "androidx.compose.foundation", module = "foundation")
}
