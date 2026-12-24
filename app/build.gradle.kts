import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// توقيع موحّد لكل النسخ (Debug + Release) حتى يعمل التحديث فوق النسخة السابقة
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

fun propOrEnv(key: String, env: String, default: String = ""): String =
    (keystoreProperties.getProperty(key)
        ?: System.getenv(env)
        ?: default).trim()

val storePasswordVal = propOrEnv("storePassword", "SMARTSTORE_STORE_PASSWORD")
val keyAliasVal = propOrEnv("keyAlias", "SMARTSTORE_KEY_ALIAS")
val keyPasswordVal = propOrEnv("keyPassword", "SMARTSTORE_KEY_PASSWORD")

// ابحث عن ملف المفتاح في أكثر من مسار شائع
val configuredStorePath = propOrEnv("storeFile", "SMARTSTORE_STORE_FILE", "")
val keystoreFile: File? = sequenceOf(
    configuredStorePath,
    "app/smartstore-release.keystore",
    "smartstore-release.keystore",
    "app/keystore/smartstore-release.keystore"
).mapNotNull { path ->
    if (path.isBlank()) null
    else {
        val a = rootProject.file(path)
        val b = project.file(path)
        when {
            a.exists() -> a
            b.exists() -> b
            else -> null
        }
    }
}.firstOrNull()

val hasUnifiedKeystore = keystoreFile != null
require(hasUnifiedKeystore) {
    "SmartStore signing key is required. Configure keystore.properties locally or SMARTSTORE_* environment variables in CI. Refusing to build with the temporary Android debug key."
}
if (hasUnifiedKeystore) {
    require(storePasswordVal.isNotBlank() && keyAliasVal.isNotBlank() && keyPasswordVal.isNotBlank()) {
        "Signing credentials must be provided through keystore.properties or environment variables; no default secrets are allowed."
    }
    println("SmartStore signing: using keystore at ${keystoreFile!!.absolutePath}")
} else {
    println("SmartStore signing: keystore not found — debug will use default Android debug key")
}

android {
    namespace = "com.smartstore.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.smartstore.app"
        minSdk = 24
        targetSdk = 34
        // Increment versionCode for every distributable update; keep versionName human-readable.
        versionCode = 90801
        versionName = "9.8.1"
    }

    signingConfigs {
        if (hasUnifiedKeystore) {
            create("unified") {
                storeFile = keystoreFile
                storePassword = storePasswordVal
                keyAlias = keyAliasVal
                keyPassword = keyPasswordVal
            }
        }
    }

    buildTypes {
        debug {
            // لا تسمح أبداً بالرجوع إلى مفتاح Debug الافتراضي.
            signingConfig = signingConfigs.getByName("unified")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("unified")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    val cameraXVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.print:print:1.1.0")

    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.core:core-ktx:1.13.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.room:room-testing:2.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}
