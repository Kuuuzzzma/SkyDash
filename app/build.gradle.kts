import java.io.File
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// --- Release signing: keystore.properties and the .jks live OUTSIDE the repo, in D:\AI\Keys ---
val keystoreKeysDir = File("D:/AI/Keys")
val keystorePropsFile = keystoreKeysDir.resolve("keystore.properties").takeIf { it.exists() }
    ?: rootProject.file("keystore.properties") // fallback: repo root (local setup only)
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { load(it) }
    }
}

android {
    namespace = "com.mynissan.skyline"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.mynissan.skyline"
        minSdk = 24
        targetSdk = 37
        versionCode = 6
        versionName = "1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                // Absolute path in keystore.properties (e.g. D:/AI/Keys/skydash-release.jks);
                // relative paths resolve against the folder that contains keystore.properties.
                storeFile = keystoreProps.getProperty("storeFile")?.let { raw ->
                    val f = File(raw)
                    if (f.isAbsolute) f else keystorePropsFile.parentFile.resolve(raw)
                }
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 must not strip classes/resources: minify & resource shrinking disabled,
            // and the AGP optimization (packageScope) is turned off.
            isMinifyEnabled = false
            isShrinkResources = false
            optimization {
                enable = false
            }
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

// Rename release APK output to SkyDash_v<versionName>.apk (e.g. SkyDash_v1.1.apk)
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            output.outputFileName.set("SkyDash_v${output.versionName.get()}.apk")
        }
    }
}

// Convenience task: builds the release APK and copies it to the project root.
tasks.register<Copy>("copyReleaseApk") {
    dependsOn("assembleRelease")
    from(layout.buildDirectory.dir("outputs/apk/release"))
    include("SkyDash_v*.apk")
    into(rootDir)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("com.github.mik3y:usb-serial-for-android:3.8.0")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
}

