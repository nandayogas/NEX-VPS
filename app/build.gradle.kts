plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Nomor build dari GitHub Actions, naik otomatis tiap build. Build lokal memakai 0.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
// Kunci tanda tangan tetap. Tanpa ini tiap mesin build memakai kunci berbeda dan update ditolak Android.
val keystorePath: String? = System.getenv("NEX_KEYSTORE_FILE")

android {
    namespace = "com.nexvps.app"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "com.nexvps.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 100 + buildNumber
        versionName = "0.8.0-phase8.$buildNumber"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        getByName("debug") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("NEX_KEYSTORE_PASSWORD")
                keyAlias = "nexvps"
                keyPassword = System.getenv("NEX_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            // PRoot dan loader harus berada di nativeLibraryDir dalam bentuk file terekstrak agar bisa dieksekusi.
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("org.apache.commons:commons-compress:1.27.1")

    testImplementation("junit:junit:4.13.2")
}
