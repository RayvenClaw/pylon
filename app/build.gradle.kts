plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.serialization)
    alias(libs.plugins.roborazzi)
}

// 1.2.3 -> 1002003; Android installs only versions with a higher code
val version = providers.gradleProperty("appVersion").getOrElse("0.2.0")
val versionNumber = version.substringBefore('-').split('.').map(String::toInt).let { (a, b, c) -> a * 1_000_000 + b * 1_000 + c }

android {
    namespace = "at.linuxio.pylon"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "at.linuxio.pylon"
        minSdk = 29
        targetSdk = 37
        versionCode = versionNumber
        versionName = version
    }

    // the key stays outside of the repository: scripts/new-signing-key.sh
    val keystore = providers.environmentVariable("PYLON_KEYSTORE").orNull
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("PYLON_KEYSTORE_PASSWORD").get()
                keyAlias = "pylon"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // the licences the app shows are the files of the repository
    sourceSets["main"].assets.directories.add("../licences")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // the list of dependencies that Google can read is not wanted in the APK
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                // with PYLON_LAB=1 the app is also walked through against the two nodes of scripts/lab
                val lab = providers.environmentVariable("PYLON_LAB").orNull.orEmpty()
                it.systemProperty("lab", lab)
                if (lab.isNotEmpty()) {
                    it.outputs.upToDateWhen { false }
                    it.testLogging.showStandardStreams = true
                    it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                    // most of the time they wait for a node; no two classes touch the same things there
                    it.maxParallelForks = 2
                }
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // ./gradlew test -Pscreenshots=/some/folder makes a picture of every page
                val folder = providers.gradleProperty("screenshots").getOrElse("")
                it.systemProperty("screenshots", folder)
                it.systemProperty("roborazzi.test.record", folder.isNotEmpty().toString())
            }
        }
    }

    lint {
        abortOnError = true
        disable += listOf("OldTargetApi", "UnusedAttribute", "UseKtx")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.core)
    implementation(libs.lifecycle.compose)
    implementation(libs.coroutines.android)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.test.manifest)
}
