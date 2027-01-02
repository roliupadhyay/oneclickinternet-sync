import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.oneclick.adminsync"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "com.oneclick.adminsync"
    minSdk = 24
    targetSdk = 37
    val envRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.trim()?.toIntOrNull()
    val propVersionCode = project.findProperty("versionCode")?.toString()?.trim()?.toIntOrNull()
      ?: project.findProperty("APP_VERSION_CODE")?.toString()?.trim()?.toIntOrNull()
      ?: envRunNumber?.let { 100 + it }
      ?: 184
    val defaultVersionName = "v${envRunNumber ?: (propVersionCode - 100).coerceAtLeast(1)}"
    val propVersionName = project.findProperty("versionName")?.toString()?.trim()?.takeIf { it.isNotBlank() }
      ?: project.findProperty("APP_VERSION_NAME")?.toString()?.trim()?.takeIf { it.isNotBlank() }
      ?: defaultVersionName
    versionCode = propVersionCode
    versionName = propVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val releaseKeystorePath = (
    System.getenv("KEYSTORE_FILE")
      ?: System.getenv("ANDROID_KEYSTORE_PATH")
      ?: (project.findProperty("KEYSTORE_FILE") as? String)
      ?: (project.findProperty("ANDROID_KEYSTORE_PATH") as? String)
    )?.trim()?.takeIf { it.isNotEmpty() }
  val releaseKeystoreFile = releaseKeystorePath
    ?.let { file(it) }
    ?.takeIf { it.exists() && it.length() > 0L }
  val releaseStorePassword = (
    System.getenv("KEYSTORE_PASSWORD")
      ?: System.getenv("STORE_PASSWORD")
      ?: (project.findProperty("KEYSTORE_PASSWORD") as? String)
    )?.takeIf { it.isNotEmpty() }
  val releaseKeyAlias = (
    System.getenv("KEY_ALIAS")
      ?: (project.findProperty("KEY_ALIAS") as? String)
    )?.takeIf { it.isNotEmpty() }
  val releaseKeyPassword = (
    System.getenv("KEY_PASSWORD")
      ?: (project.findProperty("KEY_PASSWORD") as? String)
    )?.takeIf { it.isNotEmpty() }
    ?: releaseStorePassword

  signingConfigs {
    create("release") {
      if (releaseKeystoreFile != null) {
        storeFile = releaseKeystoreFile
      }
      if (!releaseStorePassword.isNullOrEmpty()) {
        storePassword = releaseStorePassword
      }
      if (!releaseKeyAlias.isNullOrEmpty()) {
        keyAlias = releaseKeyAlias
      }
      if (!releaseKeyPassword.isNullOrEmpty()) {
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig = signingConfigs.getByName("debug")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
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

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.osmdroid.android)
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
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.messaging)
  implementation(libs.firebase.storage)
  implementation(libs.androidx.work.runtime.ktx)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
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
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

/**
 * Build-time verification and sanitizer to guarantee that strictly ONE launcher icon
 * (MainActivity) exists in the merged manifest and final APK.
 */
abstract class VerifyMergedManifestTask : DefaultTask() {
  @get:Internal
  abstract val buildDir: DirectoryProperty

  @get:Input
  abstract val targetVariant: Property<String>

  @TaskAction
  fun verifyManifest() {
    val variant = targetVariant.get()
    val rootBuildDir = buildDir.get().asFile
    val capitalizedVariant = variant.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

    // Candidate manifest paths created across AGP versions
    val directCanonical = File(rootBuildDir, "intermediates/merged_manifests/$variant/AndroidManifest.xml")
    val mainManifest = File(rootBuildDir, "intermediates/merged_manifest/$variant/process${capitalizedVariant}MainManifest/AndroidManifest.xml")
    val mergedManifest = File(rootBuildDir, "intermediates/merged_manifests/$variant/process${capitalizedVariant}Manifest/AndroidManifest.xml")
    val packagedManifest = File(rootBuildDir, "intermediates/packaged_manifests/$variant/process${capitalizedVariant}ManifestForPackage/AndroidManifest.xml")

    // Ensure build/intermediates/merged_manifests/release/AndroidManifest.xml exists for downstream tools
    val existingSource = listOf(mainManifest, mergedManifest, directCanonical, packagedManifest).firstOrNull { it.exists() }
    if (existingSource != null && !directCanonical.exists()) {
      directCanonical.parentFile.mkdirs()
      existingSource.copyTo(directCanonical, overwrite = true)
    }

    val candidates = listOf(directCanonical, mainManifest, mergedManifest, packagedManifest)
      .distinct()
      .filter { it.exists() }

    if (candidates.isEmpty()) {
      println("[VerifyMergedManifest] Notice: No merged manifest found yet for $variant.")
      return
    }

    candidates.forEach { file ->
      verifyAndSanitizeFile(file, variant)
    }

    // Keep direct canonical file updated
    if (directCanonical.exists() && existingSource != null && existingSource != directCanonical && existingSource.exists()) {
      directCanonical.copyTo(existingSource, overwrite = true)
    }
  }

  private fun verifyAndSanitizeFile(manifestFile: File, variant: String) {
    val launcherRegex = Regex("""<category\s+android:name=["']android\.intent\.category\.LAUNCHER["']\s*/>""")
    var content = manifestFile.readText()
    var count = launcherRegex.findAll(content).count()

    if (count <= 1) {
      println("✓ [VerifyMergedManifest] Checked $variant (${manifestFile.name}): strictly $count LAUNCHER category.")
      return
    }

    println("⚠️ [VerifyMergedManifest] Found $count LAUNCHER categories in $variant (${manifestFile.path})! Stripping duplicate launcher entries...")

    val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = true
    }
    val builder = factory.newDocumentBuilder()
    val doc = builder.parse(manifestFile)
    val offendingComponents = mutableListOf<String>()

    // 1. Strip all <activity-alias> elements completely
    val aliasList = doc.getElementsByTagName("activity-alias")
    val aliasesToRemove = mutableListOf<org.w3c.dom.Element>()
    for (i in 0 until aliasList.length) {
      aliasesToRemove.add(aliasList.item(i) as org.w3c.dom.Element)
    }
    for (alias in aliasesToRemove) {
      val name = alias.getAttribute("android:name").ifBlank { "unnamed-alias" }
      offendingComponents.add("activity-alias: $name")
      alias.parentNode?.removeChild(alias)
    }

    // 2. Strip LAUNCHER and MAIN from every <activity> except MainActivity
    val activityList = doc.getElementsByTagName("activity")
    for (i in 0 until activityList.length) {
      val act = activityList.item(i) as org.w3c.dom.Element
      val actName = act.getAttribute("android:name")
      val isMainActivity = actName.endsWith(".MainActivity") ||
        actName == "MainActivity" ||
        actName == "com.oneclick.adminsync.MainActivity"

      if (!isMainActivity) {
        val categories = act.getElementsByTagName("category")
        val catToRemove = mutableListOf<org.w3c.dom.Element>()
        for (j in 0 until categories.length) {
          val cat = categories.item(j) as org.w3c.dom.Element
          if (cat.getAttribute("android:name") == "android.intent.category.LAUNCHER") {
            catToRemove.add(cat)
            offendingComponents.add("activity: $actName")
          }
        }
        for (cat in catToRemove) {
          val parent = cat.parentNode
          parent?.removeChild(cat)

          // Remove companion android.intent.action.MAIN if present in the same intent filter
          val actions = (parent as? org.w3c.dom.Element)?.getElementsByTagName("action")
          if (actions != null) {
            val actToRemove = mutableListOf<org.w3c.dom.Element>()
            for (k in 0 until actions.length) {
              val a = actions.item(k) as org.w3c.dom.Element
              if (a.getAttribute("android:name") == "android.intent.action.MAIN") {
                actToRemove.add(a)
              }
            }
            for (a in actToRemove) {
              parent?.removeChild(a)
            }
          }
        }
      }
    }

    val transformer = javax.xml.transform.TransformerFactory.newInstance().newTransformer().apply {
      setOutputProperty(javax.xml.transform.OutputKeys.INDENT, "yes")
    }
    val source = javax.xml.transform.dom.DOMSource(doc)
    val result = javax.xml.transform.stream.StreamResult(manifestFile)
    transformer.transform(source, result)

    // Re-verify strictly ONE launcher exists
    content = manifestFile.readText()
    count = launcherRegex.findAll(content).count()
    if (count > 1) {
      throw GradleException(
        "FATAL: Merged manifest verification failed for $variant! " +
        "Found $count LAUNCHER icons in ${manifestFile.path}. " +
        "Offending components: $offendingComponents"
      )
    }
    println("✓ [VerifyMergedManifest] Successfully sanitized $variant manifest. Stripped: $offendingComponents. Final LAUNCHER count: $count")
  }
}

val verifyReleaseMergedManifest = tasks.register<VerifyMergedManifestTask>("verifyReleaseMergedManifest") {
  targetVariant.set("release")
  buildDir.set(layout.buildDirectory)
}

val verifyDebugMergedManifest = tasks.register<VerifyMergedManifestTask>("verifyDebugMergedManifest") {
  targetVariant.set("debug")
  buildDir.set(layout.buildDirectory)
}

tasks.matching { it.name == "processReleaseMainManifest" || it.name == "processReleaseManifest" }.configureEach {
  finalizedBy(verifyReleaseMergedManifest)
}

tasks.matching { it.name == "processReleaseManifestForPackage" || it.name == "packageRelease" }.configureEach {
  dependsOn(verifyReleaseMergedManifest)
}

tasks.matching { it.name == "processDebugMainManifest" || it.name == "processDebugManifest" }.configureEach {
  finalizedBy(verifyDebugMergedManifest)
}

tasks.matching { it.name == "processDebugManifestForPackage" || it.name == "packageDebug" }.configureEach {
  dependsOn(verifyDebugMergedManifest)
}
