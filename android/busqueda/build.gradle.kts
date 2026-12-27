plugins {
    id("com.android.application")
    kotlin("android")
}

// «Búsqueda de Galería»: el modelo que entiende fotos y frases, en un APK aparte para que Luma siga pesando poco. El motor es Rust
// (busqueda/motor, igual que android/motor); el modelo no está suelto en git: `modelo/saca.sh` lo saca del APK publicado.
val motorDir = projectDir.resolve("motor")
val motorOut = layout.buildDirectory.dir("motor/jniLibs")
val motorPc = layout.buildDirectory.file("motor/pc/libbusqueda_motor.so")
val motorTarget = System.getenv("CARGO_TARGET_DIR")?.let(::File) ?: motorDir.resolve("target")
// Solo para probar en el emulador del ordenador: -PmotorAbi=x86_64
val abi = providers.gradleProperty("motorAbi").getOrElse("arm64-v8a")

android {
    ndkVersion = "27.3.13750724"
    namespace = "app.luma.busqueda"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.luma.busqueda"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += abi }
    }
    sourceSets.getByName("main").jniLibs.srcDir(motorOut)
    buildFeatures { aidl = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // La misma firma que Luma: el servicio solo responde a quien la tenga.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // Ya viene comprimido, y así se puede leer directamente del APK.
    androidResources { noCompress += "modelo" }
    // El APK tiene que quedar por debajo de 100 MB: la biblioteca va comprimida.
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint { disable += "ChromeOsAbiSupport" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("java.library.path", motorPc.get().asFile.parent)
            it.setForkEvery(1); it.maxHeapSize = "1g"
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) } }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0") // la misma que Luma
}

fun Exec.fuentes() { workingDir = motorDir; inputs.dir(motorDir.resolve("src")); inputs.files(motorDir.resolve("Cargo.toml"), motorDir.resolve("Cargo.lock")) }
val sacaModelo by tasks.registering(Exec::class) {
    description = "Deja el modelo en src/main/assets (del APK publicado) y comprueba su huella."
    commandLine("sh", projectDir.resolve("modelo/saca.sh").path)
}
val buildMotor by tasks.registering(Exec::class) {
    description = "Compila el motor en Rust para Android."
    fuentes(); inputs.property("abi", abi); outputs.dir(motorOut)
    environment("ANDROID_NDK_HOME", android.ndkDirectory.absolutePath)
    commandLine("cargo", "ndk", "-t", abi, "-P", "29", "-o", motorOut.get().asFile.absolutePath, "build", "--release", "--locked")
    val out = motorOut.get().asFile
    doFirst { out.deleteRecursively() }
    doLast { out.walk().filter { it.isFile && it.name != "libbusqueda_motor.so" }.forEach { it.delete() } }
}
val testMotor by tasks.registering(Exec::class) {
    description = "Pruebas del motor en Rust, con el modelo de verdad."
    dependsOn(sacaModelo); fuentes(); inputs.dir(motorDir.resolve("tests"))
    commandLine("cargo", "test", "--release", "--locked")
}
val buildMotorPc by tasks.registering(Exec::class) {
    description = "Compila el motor en Rust para este ordenador: lo usan las pruebas de la app."
    fuentes(); outputs.file(motorPc)
    commandLine("cargo", "build", "--release", "--locked")
    val de = motorTarget.resolve("release/libbusqueda_motor.so"); val a = motorPc.get().asFile
    doLast { de.copyTo(a, overwrite = true) }
}
tasks.named("preBuild") { dependsOn(buildMotor, sacaModelo) }
tasks.matching { it.name.startsWith("test") && it.name.endsWith("UnitTest") }.configureEach { dependsOn(testMotor, buildMotorPc) }
