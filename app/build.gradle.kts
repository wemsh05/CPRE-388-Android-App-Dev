plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
}

android {
    namespace = "com.example.cpre388proj2"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.cpre388proj2"
        minSdk = 27
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "GEMINI_API_KEY", "\"AIzaSyC7nLbGHI6E8sPHu0oHddHPHEEWANhbbEk\"")
        buildConfigField("String", "GEMINI_MODEL", "\"gemini-1.5-flash\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { buildConfig = true }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)

    // Firebase via version catalog
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.firestore)

    // Play Services base for availability checks
    implementation(libs.play.services.base)

    // Glide for image loading
    implementation("com.github.bumptech.glide:glide:4.16.0")
    // Gemini API HTTP client
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // AmbilWarna color picker (HSV spectrum)
    implementation("com.github.yukuku:ambilwarna:2.0.1")
}