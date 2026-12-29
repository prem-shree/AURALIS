plugins {
    alias(libs.plugins.android.application)
}

// OPTIONAL. A separate APK for rooted phones with an Xposed framework. The Auralis app never needs,
// installs or mentions it unless the control channel cannot be opened otherwise.
android {
    namespace = "app.auralis.bridge"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    ndkVersion = "30.0.14904198"

    defaultConfig {
        applicationId = "app.auralis.bridge"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        // The hook reads 64-bit ELF files only.
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }
    }

    // Signed with the debug key: the module is not part of the release and has to be installed by hand.
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    // The framework loads the library straight from the APK.
    packaging { jniLibs { useLegacyPackaging = false } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        disable += setOf("OldTargetApi", "MissingApplicationIcon")
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    compileOnly(libs.libxposed.api)
}
