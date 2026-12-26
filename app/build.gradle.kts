import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

// Release signing comes from (first match wins per value):
//   1. env vars   TRENDING_KEYSTORE, TRENDING_STORE_PASSWORD, TRENDING_KEY_ALIAS, TRENDING_KEY_PASSWORD
//   2. -P props   trendingKeystore, trendingStorePass, trendingKeyAlias, trendingKeyPass
//   3. keystore.properties in the repo root (gitignored): storeFile, storePassword, keyAlias, keyPassword
// With none of them the release APK is left unsigned (F-Droid signs its own builds).
// The debug keystore in the repo is public and is never used for release builds.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

fun signingValue(env: String, prop: String, fileKey: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() }
        ?: (project.findProperty(prop) as String?)?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(fileKey)?.takeIf { it.isNotBlank() }

// -Pabi=arm64-v8a|armeabi-v7a|x86_64|x86 builds one native library and one APK.
// -PallAbis keeps the full set. Release tasks keep the LTO profile; debug uses devopt.
val requestedAbi = (project.findProperty("abi") as String?)?.trim()?.takeIf { it.isNotEmpty() }
val allAbis = project.hasProperty("allAbis")

android {
    namespace = "app.karmugil.trending"
    compileSdk = 36

    defaultConfig {
        // Keep the installed package id so release updates preserve on-device data.
        // Kotlin/R namespace can stay app.karmugil.trending; applicationId is what Android stores.
        applicationId = "app.omalauncher.trending"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "2.0.0"
    }

    splits {
        abi {
            isEnable = true
            reset()
            when {
                requestedAbi != null -> {
                    include(requestedAbi)
                    isUniversalApk = false
                }
                allAbis -> {
                    include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
                    isUniversalApk = true
                }
                else -> {
                    include("arm64-v8a")
                    isUniversalApk = false
                }
            }
        }
    }

    val releaseStore = signingValue("TRENDING_KEYSTORE", "trendingKeystore", "storeFile")
    val releaseStorePass = signingValue("TRENDING_STORE_PASSWORD", "trendingStorePass", "storePassword")
    val releaseKeyAlias = signingValue("TRENDING_KEY_ALIAS", "trendingKeyAlias", "keyAlias")
    val releaseKeyPass = signingValue("TRENDING_KEY_PASSWORD", "trendingKeyPass", "keyPassword")
    val releaseStoreFile = releaseStore?.let { rootProject.file(it) }

    if (releaseStore != null) {
        require(releaseStoreFile?.isFile == true) { "Release keystore not found: $releaseStore" }
        require(releaseStorePass != null && releaseKeyAlias != null && releaseKeyPass != null) {
            "Release keystore is set but store password, key alias or key password is missing " +
                "(TRENDING_STORE_PASSWORD / TRENDING_KEY_ALIAS / TRENDING_KEY_PASSWORD or keystore.properties)."
        }
    }

    signingConfigs {
        // Debug builds only. This key is public (it is in the repo), so it must never sign a release.
        create("devDebug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePass
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android.txt"),
                "proguard-rules.pro",
            )
            // Unsigned (…-release-unsigned.apk) when no release key is configured.
            signingConfig = signingConfigs.findByName("release")
            if (signingConfig == null) {
                logger.warn("No release keystore configured: release APK will be unsigned.")
            }
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("devDebug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    lint { checkReleaseBuilds = false }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        jniLibs { useLegacyPackaging = false }
    }
    testOptions {
        // Real org.json on the unit-test classpath (see testImplementation below).
        unitTests.isReturnDefaultValues = true
    }

    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("rustJniLibs"))
}

val home = System.getProperty("user.home")

// cargo from $CARGO, ~/.cargo, /root/.cargo (the phone build), or PATH.
val cargo = listOfNotNull(System.getenv("CARGO"), "$home/.cargo/bin/cargo", "/root/.cargo/bin/cargo")
    .firstOrNull { File(it).canExecute() } ?: "cargo"

val sdkDir = localProps.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
val ndkDir: File? = System.getenv("ANDROID_NDK_HOME")?.let(::File)?.takeIf { it.isDirectory }
    ?: sdkDir?.let { File(it, "ndk").listFiles()?.filter { dir -> dir.isDirectory }?.maxByOrNull { dir -> dir.name } }

val osName = System.getProperty("os.name").lowercase()
val hostTag = when {
    osName.contains("mac") -> "darwin-x86_64"
    osName.contains("win") -> "windows-x86_64"
    else -> "linux-x86_64"
}
val armHost = System.getProperty("os.arch") in setOf("aarch64", "arm64") && !osName.contains("mac")
val ndkBin = ndkDir?.resolve("toolchains/llvm/prebuilt/$hostTag/bin")
val androidAr: String = ndkBin?.resolve("llvm-ar")?.takeIf { !armHost && it.isFile }?.absolutePath ?: "/usr/bin/llvm-ar"

data class RustTargetConfig(
    val abi: String,
    val rustTarget: String,
    val clangPrefix: String,
)

// Play bundles ship arm64, 32-bit arm and x86_64. Play serves each phone its own.
val playBundle = gradle.startParameter.taskNames.any { it.contains("bundle", ignoreCase = true) }
val releaseNative = gradle.startParameter.taskNames.any { raw ->
    val name = raw.substringAfterLast(":")
    name.contains("Release", ignoreCase = true) || name.contains("bundle", ignoreCase = true)
}
val nativeProfile = if (releaseNative) "release" else "devopt"
val rustCatalog = listOf(
    RustTargetConfig("arm64-v8a", "aarch64-linux-android", "aarch64-linux-android26-clang"),
    RustTargetConfig("armeabi-v7a", "armv7-linux-androideabi", "armv7a-linux-androideabi26-clang"),
    RustTargetConfig("x86_64", "x86_64-linux-android", "x86_64-linux-android26-clang"),
    RustTargetConfig("x86", "i686-linux-android", "i686-linux-android26-clang"),
)
val rustTargets = when {
    requestedAbi != null -> {
        val match = rustCatalog.filter { it.abi == requestedAbi }
        require(match.isNotEmpty()) {
            "Unknown -Pabi=$requestedAbi. Use arm64-v8a, armeabi-v7a, x86_64, or x86."
        }
        match
    }
    playBundle && !allAbis -> rustCatalog.filter { it.abi != "x86" }
    allAbis -> rustCatalog
    else -> rustCatalog.filter { it.abi == "arm64-v8a" }
}

val copyTasks = rustTargets.map { target ->
    val buildTask = tasks.register<Exec>("buildTrendingRust_${target.abi}") {
        group = "build"
        description = "Rust $nativeProfile library for ${target.abi}"
        workingDir = rootProject.file("core")
        inputs.dir(rootProject.file("core/src"))
        inputs.file(rootProject.file("core/Cargo.toml"))
        rootProject.file("core/Cargo.lock").takeIf { it.isFile }?.let { inputs.file(it) }
        outputs.file(rootProject.file("core/target/${target.rustTarget}/$nativeProfile/libtrending.so"))

        val clang = ndkBin?.resolve(if (osName.contains("win")) "${target.clangPrefix}.cmd" else target.clangPrefix)
        val linker = if (!armHost && clang?.isFile == true) clang else rootProject.file("core/android-link.sh")
        val targetEnv = target.rustTarget.replace("-", "_").uppercase()
        val targetUnder = target.rustTarget.replace("-", "_")

        environment("PATH", "$home/.cargo/bin:" + (System.getenv("PATH") ?: ""))
        environment("CARGO_TARGET_${targetEnv}_LINKER", linker.absolutePath)
        environment("CC_${targetUnder}", linker.absolutePath)
        environment("CARGO_TARGET_${targetEnv}_AR", androidAr)
        environment("AR_${targetUnder}", androidAr)
        ndkDir?.let { environment("ANDROID_NDK_HOME", it.absolutePath) }
        val cargoArgs = mutableListOf(cargo, "build")
        if (releaseNative) cargoArgs += "--release" else cargoArgs += listOf("--profile", "devopt")
        cargoArgs += listOf("--target", target.rustTarget)
        commandLine(cargoArgs)
    }

    tasks.register<Copy>("copyTrendingRust_${target.abi}") {
        dependsOn(buildTask)
        from(rootProject.file("core/target/${target.rustTarget}/$nativeProfile/libtrending.so"))
        into(layout.buildDirectory.dir("rustJniLibs/${target.abi}"))
    }
}

val copyAllRust = tasks.register("copyTrendingRust") {
    dependsOn(copyTasks)
}

tasks.register<Exec>("testTrendingRust") {
    group = "verification"
    description = "Host unit tests for the Rust core"
    workingDir = rootProject.file("core")
    commandLine(cargo, "test")
}

tasks.named("preBuild").configure {
    dependsOn(copyAllRust)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Installs assets/dexopt/baseline.prof after install so ART can AOT hot startup paths.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is stubbed in JVM unit tests; use the real library there.
    testImplementation("org.json:json:20240303")
}
