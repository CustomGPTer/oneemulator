import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val ks = Properties().apply { rootProject.file("keys/keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

// The one official key (kept in Drive, APK's > One Emulator > Latest). A build with any other key stops here.
val officialKey = "a9c0f9c498e2a858eff9255a23178a647dc1d086df4c253d2877dc265743f833"
if (ks.isNotEmpty()) {
    val store = KeyStore.getInstance("PKCS12")
    rootProject.file("keys/" + ks.getProperty("storeFile")).inputStream().use { store.load(it, ks.getProperty("storePassword").toCharArray()) }
    val got = MessageDigest.getInstance("SHA-256").digest(store.getCertificate(ks.getProperty("keyAlias")).encoded).joinToString("") { "%02x".format(it) }
    require(got == officialKey) { "This isn't One Emulator's official signing key ($got)" }
}

android {
    namespace = "uk.jj.oneemulator"
    compileSdk = 36
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "uk.jj.oneemulator"
        minSdk = 29
        targetSdk = 36
        versionCode = 6
        versionName = "1.0.0"
        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release") } }
    }

    signingConfigs {
        create("release") {
            if (ks.isNotEmpty()) {
                storeFile = rootProject.file("keys/" + ks.getProperty("storeFile").substringAfterLast('/'))
                storePassword = ks.getProperty("storePassword")
                keyAlias = ks.getProperty("keyAlias")
                keyPassword = ks.getProperty("keyPassword")
            }
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            // Shrink only (no renaming), so crash reports stay readable and nothing reflective breaks.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguard-rules.pro")
            if (ks.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17); optIn.add("androidx.compose.animation.ExperimentalSharedTransitionApi") } }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    // Only the languages the app itself speaks, so the parts it's built from never answer in another.
    androidResources { localeFilters += listOf("en", "zh-rCN", "de", "es", "fr", "hi", "in", "it", "pt-rBR", "ru", "tr") }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += listOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/INDEX.LIST", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    }
    androidResources { noCompress += listOf("bin") }
    testOptions { unitTests { isIncludeAndroidResources = true; isReturnDefaultValues = true } }
    lint { abortOnError = false; checkReleaseBuilds = false }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    implementation(platform("androidx.compose:compose-bom:2026.03.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("io.coil-kt.coil3:coil-compose:3.4.0")
    implementation("com.hierynomus:smbj:0.15.0")
    // .7z game archives (LZMA/LZMA2 through XZ for Java).
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("org.tukaani:xz:1.10")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

val robolectricRuntime: Configuration by configurations.creating
// Android 15 for most tests, and Android 10 for what older phones do their own way. Two versions of one thing, so fetched side by side.
val robolectricOld: Configuration by configurations.creating
dependencies { robolectricRuntime("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7"); robolectricOld("org.robolectric:android-all-instrumented:10-robolectric-5803371-i7") }
val robolectricDeps = layout.buildDirectory.dir("robolectric-deps")
val copyRobolectric by tasks.registering(Copy::class) { from(robolectricRuntime); from(robolectricOld); into(robolectricDeps) }

tasks.withType<Test>().configureEach {
    maxHeapSize = "1536m"
    dependsOn(copyRobolectric)
    systemProperty("robolectric.logging.enabled", "false")
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricDeps.get().asFile.absolutePath)
}
