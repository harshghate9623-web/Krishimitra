import java.util.Properties

// Load local.properties safely
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")

if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
    println("✅ local.properties loaded successfully")
} else {
    println("⚠️  WARNING: local.properties not found in project root!")
    println("   Please create it with: GEMINI_API_KEY=your_key_here")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    kotlin("kapt")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.krishimitra"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.krishimitra"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // ✅ Inject API keys from local.properties into BuildConfig
        val geminiKey = localProperties.getProperty("GEMINI_API_KEY", "")
        val weatherKey = localProperties.getProperty("WEATHER_API_KEY", "")
        val dataGovKey = localProperties.getProperty("DATA_GOV_API_KEY", "")
        val newsKey = localProperties.getProperty("NEWS_API_KEY", "")

        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
        buildConfigField("String", "WEATHER_API_KEY", "\"$weatherKey\"")
        buildConfigField("String", "DATA_GOV_API_KEY", "\"$dataGovKey\"")
        buildConfigField("String", "NEWS_API_KEY", "\"$newsKey\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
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
        viewBinding = true
        buildConfig = true  // ✅ REQUIRED for BuildConfig fields
    }

    @Suppress("UnstableApiUsage")
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/DEPENDENCIES"
        }
        jniLibs {
            // TF Lite might need this if you face 16KB alignment issues on Android 15
            // But usually, extractNativeLibs=true in manifest is enough.
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(libs.material)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.constraintlayout)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-storage")
    implementation("com.google.firebase:firebase-appcheck-playintegrity")
    implementation("com.google.firebase:firebase-appcheck-debug")

    // GMS & Play Integrity
    implementation(libs.play.integrity)
    implementation(libs.play.services.location)
    implementation(libs.play.services.auth)
    implementation(libs.play.services.base)

    // Guava
    implementation(libs.guava)

    // Room
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.room.ktx)

    // AndroidX
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.fragment.ktx)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // CameraX
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // TensorFlow Lite
    implementation(libs.tensorflow.lite)
    implementation(libs.tensorflow.lite.gpu)
    implementation(libs.tensorflow.lite.gpu.api)
    implementation(libs.tensorflow.lite.select.tf.ops)

    // Retrofit
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)

    // MPAndroidChart
    implementation(libs.mpandroidchart)

    // Glide
    implementation(libs.glide)
    kapt(libs.glide.compiler)

    // OkHttp
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    // Emoji
    implementation(libs.androidx.emoji2)
    implementation(libs.androidx.emoji2.bundled)

    // Markwon
    implementation(libs.markwon.core)
}
