import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "com.aistudio.rivoiceoperator.bqnkzm"
    minSdk = 24
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Real phones only: 64-bit ARM (most 4-8 GB devices) + 32-bit ARM for older phones.
    // Dropping x86/x86_64 emulator slices keeps the APK roughly 30 MB smaller.
    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }
  }

  packaging {
    jniLibs {
      // Uncompressed + page-aligned inside the APK: loaded straight from the APK,
      // so Android does not keep a second extracted copy of the ~35 MB native libs.
      useLegacyPackaging = false
      // The Kotlin/JNI bindings only need libsherpa-onnx-jni.so + libonnxruntime.so.
      // The C/C++ API wrappers in the AAR are unused and would add ~13 MB to the APK.
      excludes += listOf(
        "**/libsherpa-onnx-c-api.so",
        "**/libsherpa-onnx-cxx-api.so"
      )
    }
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
      isMinifyEnabled = false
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
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
    viewBinding = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Fail the build unless the REAL Bengali model and native AAR have been fetched.
// Run `./scripts/fetch-sherpa-assets.sh` locally; GitHub Actions does this automatically.
val verifyBundledSherpaAssets by tasks.registering {
  group = "verification"
  description = "Verifies that the bundled Bengali Sherpa-ONNX model files and native AAR are real (not placeholders)."

  val modelDir = layout.projectDirectory.dir("src/main/assets/models/bn-sherpa")
  val libsDir = layout.projectDirectory.dir("libs")
  val requiredFiles = mapOf(
    "tokens.txt" to 6_252L,
    "encoder.onnx" to 90_994_145L,
    "decoder.onnx" to 2_093_080L,
    "joiner.onnx" to 1_026_462L
  )

  doLast {
    val problems = mutableListOf<String>()
    requiredFiles.forEach { (name, expectedSize) ->
      val file = modelDir.file(name).asFile
      when {
        !file.isFile -> problems += "missing assets/models/bn-sherpa/$name"
        file.length() != expectedSize ->
          problems += "assets/models/bn-sherpa/$name is ${file.length()} bytes, expected $expectedSize (placeholder?)"
      }
    }
    val metadata = modelDir.file("model.json").asFile
    if (!metadata.isFile || !metadata.readText().contains("streaming_transducer")) {
      problems += "missing/invalid assets/models/bn-sherpa/model.json (expected streaming_transducer)"
    }
    val aars = libsDir.asFile.listFiles { f -> f.isFile && f.name.endsWith(".aar") }.orEmpty()
    val sherpaAar = aars.firstOrNull { it.name.startsWith("sherpa-onnx") }
    when {
      aars.isEmpty() -> problems += "missing app/libs/sherpa-onnx-*.aar"
      sherpaAar == null -> problems += "app/libs has AAR files but no sherpa-onnx-*.aar"
      sherpaAar.length() < 50_000_000L ->
        problems += "app/libs/${sherpaAar.name} is unexpectedly small (${sherpaAar.length()} bytes)"
    }

    if (problems.isNotEmpty()) {
      throw GradleException(
        buildString {
          appendLine("Bundled Bengali Sherpa-ONNX assets are not ready:")
          problems.forEach { appendLine("  - $it") }
          appendLine("Run: ./scripts/fetch-sherpa-assets.sh")
          appendLine("(This project never builds with placeholder model files or a placeholder AAR.)")
        }
      )
    }
    val aarInfo = sherpaAar!!.let { "${it.name} (${it.length() / 1_000_000} MB)" }
    logger.lifecycle("[RiVoice] Verified real bundled model: ${requiredFiles.keys.joinToString(", ")} + sherpa AAR $aarInfo")
  }
}

tasks.matching { it.name == "preBuild" }.configureEach {
  dependsOn(verifyBundledSherpaAssets)
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
