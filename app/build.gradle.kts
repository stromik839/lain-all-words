plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.lainwords"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.lainwords"
        // Android 8.0+
        minSdk = 26
        targetSdk = 35
        // every build on GitHub gets its own, always growing number: the phone installs it over the old one
        val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        val ciCommit = System.getenv("GITHUB_SHA")?.take(7)
        versionCode = if (ciRun != null) 1000 + ciRun else 1
        versionName = "0.1.0" + (ciCommit?.let { "-$it" } ?: "")
        vectorDrawables { useSupportLibrary = true }
    }

    splits {
        // the video engine (VLC) is large: one APK per processor type keeps each one small
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    signingConfigs {
        // A private key from the environment, when there is one (see README); otherwise the build
        // machine's debug key, which CI keeps between builds so every new APK installs over the old one.
        val privateStore = System.getenv("LAINWORDS_KEYSTORE")
        if (!privateStore.isNullOrBlank() && file(privateStore).isFile) {
            create("private") {
                storeFile = file(privateStore)
                storePassword = System.getenv("LAINWORDS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("LAINWORDS_KEY_ALIAS")
                keyPassword = System.getenv("LAINWORDS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("private") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
    buildFeatures {
        compose = true
    }
    packaging {
        // The video engine's libraries are stored uncompressed and used straight from the APK:
        // some phones (Xiaomi) failed to unpack them at install ("Failed to extract native
        // libraries", shown as "not enough space"). The APK is larger, the install has no unpacking.
        jniLibs { useLegacyPackaging = false }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
    }
    lint {
        // calls that an older Android does not have would crash the app there: they stop the build
        checkOnly += "NewApi"
        fatal += "NewApi"
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.libvlc)
}
