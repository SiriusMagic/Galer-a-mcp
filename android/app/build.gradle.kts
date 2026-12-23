plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.luma.gallery"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.luma.gallery"
        minSdk = 29 // RELATIVE_PATH (albums by folder) and scoped storage
        targetSdk = 36
        versionCode = 25
        versionName = "1.1.1"
        // Native code only for 64-bit ARM phones (all recent ones); Luma has no native libraries of its own now.
        ndk { abiFilters += "arm64-v8a" }
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed like Stone and Gateway Hub, so the hub recognises Luma as the same developer.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint { disable += "ChromeOsAbiSupport" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Screenshots of the screens land in app/build/screenshots (compare them with design/concepto.png).
        unitTests.all { it.systemProperty("roborazzi.test.record", "true") }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) } }

dependencies {
    // Ajustes compartidos de la familia (de Stone): ver familia/ y FAMILIA.md de Inicio.
    implementation(project(":familia"))
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    // Videos play inside Luma (same Media3 as Stone).
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    // Detalles and Lugares: the camera's data (EXIF) read with AndroidX's maintained reader.
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    // Reading QR codes in photos, on the phone (Apache 2.0, pure Java, no network).
    implementation("com.google.zxing:core:3.5.4")
    // Bóveda: the phone's own lock (fingerprint, face, PIN…).
    implementation("androidx.biometric:biometric:1.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.79.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.79.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// The shared module's tests run with the app's (":app:testDebugUnitTest").
tasks.matching { it.name == "testDebugUnitTest" }.configureEach { dependsOn(":familia:testDebugUnitTest") }
