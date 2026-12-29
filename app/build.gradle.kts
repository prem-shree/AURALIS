import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Release signing, looked up in this order: `keystore.properties` in the project root, then the
 * environment. Neither belongs in version control. See docs/BUILDING.md.
 */
val signing: Map<String, String> = run {
    val file = rootProject.file("keystore.properties")
    val fromFile = Properties().apply { if (file.exists()) file.inputStream().use(::load) }
    listOf("storeFile", "storePassword", "keyAlias", "keyPassword").mapNotNull { key ->
        val variable = "AURALIS_" + key.replace(Regex("([A-Z])"), "_$1").uppercase()
        (fromFile.getProperty(key) ?: providers.environmentVariable(variable).orNull)?.let { key to it }
    }.toMap()
}
val canSignRelease = signing.size == 4

android {
    namespace = "app.auralis"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.auralis.companion"
        minSdk = 29
        // Not 37: from there on Android silently ignores volume changes made by a service that was
        // started in the background, which Conversation Awareness depends on.
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }

    signingConfigs {
        if (canSignRelease) {
            create("release") {
                storeFile = rootProject.file(signing.getValue("storeFile"))
                storePassword = signing.getValue("storePassword")
                keyAlias = signing.getValue("keyAlias")
                keyPassword = signing.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a key the APK is built unsigned and says so by its file name.
            signingConfig = if (canSignRelease) signingConfigs.getByName("release") else null
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/*.version", "kotlin/**", "DebugProbesKt.bin")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxParallelForks = 2
                it.maxHeapSize = "2g"
                // Pictures of all sections for a look at the design: -Pscreenshots
                val takesScreenshots = providers.gradleProperty("screenshots").isPresent
                it.systemProperty("auralis.screenshots", takesScreenshots)
                if (takesScreenshots) it.systemProperty("roborazzi.test.record", true)
            }
        }
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        // Deliberate, see targetSdk above.
        disable += "OldTargetApi"
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(projects.bluetooth)
    implementation(projects.designsystem)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(testFixtures(projects.device))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}
