plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "jezaus.tevas.luneplayer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // The id Android and stores know the app by (the same as the code's `namespace` above).
        applicationId = "jezaus.tevas.luneplayer"
        minSdk = 24
        targetSdk = 37
        // Raise both for every release: the updater compares versionName with the GitHub tag
        // (v1.1 → 1.1), and Android refuses an update whose versionCode is lower.
        versionCode = 12
        versionName = "1.10"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        // NewPipeExtractor uses java.time and other Java 8+ library APIs.
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.core.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.okhttp)
    implementation(libs.nanohttpd)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
    implementation(libs.androidx.webkit)
    implementation(libs.play.services.base)
    implementation(libs.newpipe.extractor)
    implementation(libs.dadb)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
