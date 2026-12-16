import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ---------------------------------------------------------------------------
// Rust core engine configuration
// ---------------------------------------------------------------------------
data class RustTarget(val triple: String, val linker: String)

val ndkVersionString = "27.2.12479018"

val rustTargets: List<Pair<String, RustTarget>> = listOf(
    "arm64-v8a" to RustTarget("aarch64-linux-android", "aarch64-linux-android26-clang"),
    "armeabi-v7a" to RustTarget("armv7-linux-androideabi", "armv7a-linux-androideabi26-clang"),
    "x86_64" to RustTarget("x86_64-linux-android", "x86_64-linux-android26-clang"),
)

fun readSdkDir(): File {
    val propsFile = rootProject.file("local.properties")
    if (propsFile.isFile) {
        val props = Properties()
        propsFile.inputStream().use { props.load(it) }
        val dir = props.getProperty("sdk.dir")
        if (!dir.isNullOrBlank()) return File(dir)
    }
    val env = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
    if (!env.isNullOrBlank()) return File(env)
    throw GradleException("Android SDK not found. Set sdk.dir in local.properties or ANDROID_HOME.")
}

val rustProjectDir: File = rootProject.layout.projectDirectory.dir("rust").asFile
val rustJniLibsDir = layout.buildDirectory.dir("rustJniLibs")

val cargoExecutable: String = System.getenv("CARGO")?.takeIf { it.isNotBlank() }
    ?: File(System.getProperty("user.home"), ".cargo/bin/cargo").takeIf { it.isFile }?.absolutePath
    ?: "cargo"

val buildRustAndroid = tasks.register<Exec>("buildRustAndroid") {
    group = "onev"
    description = "Builds the Rust core engine (libonev_core.so) for arm64-v8a, armeabi-v7a and x86_64."
    workingDir = rustProjectDir

    val ndkDir = File(readSdkDir(), "ndk/$ndkVersionString")
    val prebuiltCandidates = listOf("linux-x86_64", "darwin-x86_64", "darwin-arm64", "windows-x86_64")
    val prebuilt = prebuiltCandidates.map { File(ndkDir, "toolchains/llvm/prebuilt/$it") }.firstOrNull { it.isDirectory }
        ?: throw GradleException("Android NDK $ndkVersionString not found under $ndkDir. Install it via sdkmanager.")
    val binDir = File(prebuilt, "bin")

    environment("ANDROID_NDK_HOME", ndkDir.absolutePath)
    for ((_, target) in rustTargets) {
        val envKey = "CARGO_TARGET_${target.triple.uppercase().replace('-', '_')}_LINKER"
        environment(envKey, File(binDir, target.linker).absolutePath)
    }

    val command = mutableListOf(cargoExecutable, "build", "--release", "--lib")
    for ((_, target) in rustTargets) {
        command += listOf("--target", target.triple)
    }
    commandLine(command)

    inputs.dir(File(rustProjectDir, "onev-core/src"))
    inputs.files(
        File(rustProjectDir, "Cargo.toml"),
        File(rustProjectDir, "onev-core/Cargo.toml"),
        File(rustProjectDir, "Cargo.lock"),
        File(rustProjectDir, ".cargo/config.toml"),
    )
    outputs.files(rustTargets.map { File(rustProjectDir, "target/${it.second.triple}/release/libonev_core.so") })
}

val syncRustJniLibs = tasks.register<Sync>("syncRustJniLibs") {
    group = "onev"
    description = "Copies the compiled Rust libraries into the Android jniLibs staging directory."
    dependsOn(buildRustAndroid)
    into(rustJniLibsDir)
    for ((abi, target) in rustTargets) {
        from(File(rustProjectDir, "target/${target.triple}/release/libonev_core.so")) {
            into(abi)
        }
    }
}

tasks.named("preBuild") {
    dependsOn(syncRustJniLibs)
}

// ---------------------------------------------------------------------------
// Android application
// ---------------------------------------------------------------------------
android {
    namespace = "com.onev.app.window"
    compileSdk = 35
    ndkVersion = ndkVersionString

    defaultConfig {
        applicationId = "com.onev.app.window"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "CORE_ENGINE_LANGUAGE", "\"Rust\"")
        ndk {
            abiFilters += rustTargets.map { it.first }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    bundle {
        language {
            // The in-app language switch works offline; ship every locale in the APK.
            enableSplit = false
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // We run lint explicitly in CI/verification; do not block debug builds on
        // advisory checks, but keep real errors visible in the report.
        abortOnError = false
        checkReleaseBuilds = false
    }

    sourceSets.getByName("main").jniLibs.srcDir(rustJniLibsDir)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
