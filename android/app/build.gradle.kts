import java.util.Properties

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    namespace = "red.elevated.widgetcentral"
    compileSdk = 36

    defaultConfig {
        applicationId = "red.elevated.widgetcentral"
        // RemoteViews sizing/tint APIs (setViewLayoutWidth, setColorStateList, ...) need 31.
        minSdk = 31
        targetSdk = 36
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    // The release key: CENTRAL_KEYSTORE and its passwords (the GitHub build, see
    // .github/workflows/release.yml), else the file ~/.android/widget-central/release.properties
    // (storeFile, storePassword, keyAlias, keyPassword) on a developer's machine. Releases signed
    // with it install over each other. Without either the release is signed with this machine's
    // debug key.
    val keyFile = File(System.getProperty("user.home"), ".android/widget-central/release.properties")
    val keyProps = Properties().apply { if (keyFile.isFile) keyFile.inputStream().use { load(it) } }
    fun key(env: String, prop: String): String? =
        System.getenv(env)?.takeIf { it.isNotBlank() } ?: keyProps.getProperty(prop)?.takeIf { it.isNotBlank() }
    val releaseKeystore = key("CENTRAL_KEYSTORE", "storeFile")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = key("CENTRAL_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = key("CENTRAL_KEY_ALIAS", "keyAlias")
                keyPassword = key("CENTRAL_KEY_PASSWORD", "keyPassword") ?: key("CENTRAL_KEYSTORE_PASSWORD", "storePassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }
    packaging {
        // Compressed native libraries: a much smaller APK to sideload (extracted on install).
        jniLibs.useLegacyPackaging = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core-ktx:1.7.0")
}

// Robolectric tests package the merged assets, which the Flutter plugin also writes to.
tasks.matching { it.name.matches(Regex("package(\\w+)UnitTestForUnitTest")) }.configureEach {
    val variant = Regex("package(\\w+)UnitTestForUnitTest").find(name)!!.groupValues[1]
    dependsOn("copyFlutterAssets$variant")
}
