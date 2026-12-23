plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.aetherglass.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aetherglass.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        resourceConfigurations += listOf("en")
    }

    signingConfigs {
        create("release") {
            // Standard self-signed release keystore generated during build so users can install directly on Pixel 10a & Realme C83.
            val ks = file("${rootProject.projectDir}/liquidglass-release.jks")
            if (ks.exists()) {
                storeFile = ks
                storePassword = System.getenv("LG_STORE_PASS") ?: "liquidglass2026"
                keyAlias = System.getenv("LG_KEY_ALIAS") ?: "liquidglass"
                keyPassword = System.getenv("LG_KEY_PASS") ?: "liquidglass2026"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (file("${rootProject.projectDir}/liquidglass-release.jks").exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:1.9.24")
}
