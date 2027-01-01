import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
}

val resolvedVersionCode = (findProperty("versionCode") as String?)?.trim()?.toIntOrNull()
  ?.coerceAtLeast(107)
  ?: System.getenv("VERSION_CODE")?.trim()?.toIntOrNull()?.coerceAtLeast(107)
  ?: 107

val defaultBuildDate: String = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
  timeZone = TimeZone.getTimeZone("UTC")
}.format(Date())

val resolvedVersionName = (findProperty("versionName") as String?)?.trim()?.takeIf { it.isNotEmpty() }
  ?: System.getenv("VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }
  ?: "1.$resolvedVersionCode.$defaultBuildDate.0.0.0-local"

android {
  namespace = "com.tanmaydatta.onecraft"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.tanmaydatta.onecraft"
    minSdk = 24
    targetSdk = 36
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName
    val resolvedBuildTimestampMs = (findProperty("buildTimestampMs") as String?)?.trim()?.toLongOrNull()
      ?: System.getenv("BUILD_TIMESTAMP_MS")?.trim()?.toLongOrNull()
      ?: 0L
    buildConfigField("long", "BUILD_TIMESTAMP_MS", "${resolvedBuildTimestampMs}L")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    ndk {
      abiFilters += listOf("arm64-v8a")
    }
  }

  androidResources {
    localeFilters += listOf("en")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  packaging {
    jniLibs {
      useLegacyPackaging = true
      excludes += listOf(
        "lib/armeabi-v7a/**",
        "lib/x86/**",
        "lib/x86_64/**"
      )
      pickFirsts += listOf(
        "**/libc++_shared.so"
      )
    }
    resources {
      excludes += listOf(
        "META-INF/AL2.0",
        "META-INF/LGPL2.1",
        "META-INF/DEPENDENCIES",
        "META-INF/NOTICE*",
        "META-INF/LICENSE*",
        "META-INF/*.txt",
        "META-INF/*.md",
        "META-INF/INDEX.LIST",
        "META-INF/io.netty.versions.properties",
        "DebugProbesKt.bin",
        "org/bouncycastle/pqc/**"
      )
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

tasks.register<Delete>("cleanStaleRootApk") {
  delete(rootProject.layout.projectDirectory.file("app-debug.apk"))
}

afterEvaluate {
  tasks.findByName("assembleDebug")?.finalizedBy("cleanStaleRootApk")
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  // Unused — no @Preview composables remain
  // implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // Unused — OneCraft uses state-driven navigation with BackHandler
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.palette.ktx)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.coil.video)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.transformer)
  implementation(libs.androidx.media3.effect)
  implementation(libs.androidx.media3.common)
  // Removed nextlib-media3ext, youtubedl-library, and youtubedl-ffmpeg to shrink APK size;
  // playback and downloads use Android OS MediaCodec/Media3 + NewPipeExtractor + ChunkedDownloadEngine.
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.newpipe.extractor)
  implementation(libs.okhttp)
  implementation(libs.jaudiotagger)
  implementation(libs.pdfbox.android)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services.auth)
  implementation(libs.googleid)
  implementation(libs.play.services.auth)
  coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric) {
    exclude(group = "org.bouncycastle", module = "bcprov-jdk18on")
  }
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  // Unused — no @Preview composables remain
  // debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
}
