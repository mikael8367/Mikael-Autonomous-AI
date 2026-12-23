plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// GitHub Actions run numbers make each generated Android package version
// monotonically increase, so Android does not reject an older versionCode.
// Local builds keep a simple development fallback.
val ciVersionCode = System.getenv("GITHUB_RUN_NUMBER")
    ?.toIntOrNull()
    ?.takeIf { it > 0 }
    ?: 1

android {
    namespace = "com.mikael.autonomousai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mikael.autonomousai"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        jniLibs {
            // CI supplies a rebuilt ARM64 libonde.so with the optional ARM
            // dot-product instruction disabled. Prefer the app-local library
            // over the copy bundled in the Onde Maven AAR.
            pickFirsts += "**/libonde.so"
        }
    }
}

dependencies {
    implementation("com.ondeinference:onde-inference:1.3.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
