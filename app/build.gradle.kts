plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Nomor build dari GitHub Actions (naik tiap build) + kunci tanda tangan tetap
val runNo = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val ks = file("liquidcam.jks")

android {
    namespace = "com.liquidcam"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.liquidcam"
        minSdk = 29
        targetSdk = 34
        versionCode = runNo
        versionName = "1.0.$runNo"
    }

    // Kunci tetap: tiap build memakai tanda tangan yang sama, jadi APK baru bisa menimpa yang lama
    signingConfigs {
        if (ks.exists()) {
            create("liquid") {
                storeFile = ks
                storePassword = "liquidcam"
                keyAlias = "liquidcam"
                keyPassword = "liquidcam"
            }
        }
    }

    buildTypes {
        release {
            // R8 aktif: APK kecil + Compose jauh lebih ngebut dibanding debug
            isMinifyEnabled = true
            isShrinkResources = true
            // Pakai kunci tetap kalau ada; kalau tidak, kunci debug
            signingConfig = if (ks.exists()) signingConfigs.getByName("liquid") else signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    // A. Biar build release gak ke-stop gara-gara lint
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")

    val cx = "1.3.4"
    implementation("androidx.camera:camera-core:$cx")
    implementation("androidx.camera:camera-camera2:$cx")
    implementation("androidx.camera:camera-lifecycle:$cx")
    implementation("androidx.camera:camera-view:$cx")
    implementation("androidx.camera:camera-video:$cx")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}
