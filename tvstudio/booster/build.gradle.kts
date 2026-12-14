plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/*
 * TV-side companion for the phone app's Volume Boost. Installed onto Android TV / Google TV /
 * Fire TV over ADB and driven with `am start-foreground-service`; it has no UI of its own.
 */
android {
    namespace = "com.funproject.tvstudio.booster"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.funproject.tvstudio.booster"
        minSdk = 22
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
