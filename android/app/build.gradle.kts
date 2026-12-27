plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// El motor en Rust (android/motor): `cargo ndk` deja libluma_motor.so en build/motor/jniLibs/<abi>/, y para las pruebas se compila
// además para este ordenador. Necesita `rustup target add aarch64-linux-android`, `cargo install cargo-ndk` y el NDK.
val motorDir = rootProject.file("motor")
val motorOut = layout.buildDirectory.dir("motor/jniLibs")
val motorPc = layout.buildDirectory.file("motor/pc/libluma_motor.so")
// CARGO_TARGET_DIR, si está puesto, manda también aquí.
// Solo para probar en el emulador del ordenador: -PmotorAbi=x86_64
val abi = providers.gradleProperty("motorAbi").getOrElse("arm64-v8a")
val motorTarget = System.getenv("CARGO_TARGET_DIR")?.let(::File) ?: motorDir.resolve("target")

android {
    ndkVersion = "27.3.13750724"
    namespace = "app.luma.gallery"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.luma.gallery"
        minSdk = 29 // RELATIVE_PATH (albums by folder) and scoped storage
        targetSdk = 36
        versionCode = 27
        versionName = "1.3.0"
        // Native code only for 64-bit ARM phones (all recent ones): the engine in android/motor.
        ndk { abiFilters += abi }
    }
    sourceSets.getByName("main").jniLibs.srcDir(motorOut)
    // Lo que se le puede pedir al complemento «Búsqueda de Galería».
    sourceSets.getByName("main").aidl.srcDir(rootProject.file("busqueda/src/main/aidl"))
    buildFeatures { compose = true; buildConfig = true; aidl = true }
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
        unitTests.all {
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("java.library.path", motorPc.get().asFile.parent) // el motor, para este ordenador
            // Java solo deja cargar una biblioteca nativa una vez por proceso, y Robolectric hace un cargador por clase de prueba.
            it.setForkEvery(1); it.maxParallelForks = 2
        }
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

fun Exec.fuentes() { workingDir = motorDir; inputs.dir(motorDir.resolve("src")); inputs.files(motorDir.resolve("Cargo.toml"), motorDir.resolve("Cargo.lock")) }
val buildMotor by tasks.registering(Exec::class) {
    description = "Compila el motor en Rust para Android."
    fuentes(); inputs.property("abi", abi); outputs.dir(motorOut)
    val ndk = android.ndkDirectory.absolutePath
    environment("ANDROID_NDK_HOME", ndk)
    commandLine("cargo", "ndk", "-t", abi, "-P", "29",
        "-o", motorOut.get().asFile.absolutePath, "build", "--release", "--locked")
    // cargo-ndk copia también la .so de una biblioteca que ya va dentro; la app solo carga libluma_motor.so.
    val out = motorOut.get().asFile
    doLast { out.walk().filter { it.isFile && it.name != "libluma_motor.so" }.forEach { it.delete() } }
}
val testMotor by tasks.registering(Exec::class) {
    description = "Pruebas del motor en Rust."
    fuentes(); inputs.dir(motorDir.resolve("tests"))
    commandLine("cargo", "test", "--release", "--locked")
}
val buildMotorPc by tasks.registering(Exec::class) {
    description = "Compila el motor en Rust para este ordenador: lo usan las pruebas de la app."
    fuentes(); outputs.file(motorPc)
    commandLine("cargo", "build", "--release", "--locked")
    val de = motorTarget.resolve("release/libluma_motor.so"); val a = motorPc.get().asFile
    doLast { de.copyTo(a, overwrite = true) }
}
tasks.named("preBuild") { dependsOn(buildMotor) }
tasks.matching { it.name.startsWith("test") && it.name.endsWith("UnitTest") }.configureEach { dependsOn(testMotor, buildMotorPc) }
