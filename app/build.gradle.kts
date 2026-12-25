plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val ruStoreKeystorePath = System.getenv("RUSTORE_KEYSTORE_PATH")
val ruStoreKeystorePassword = System.getenv("RUSTORE_KEYSTORE_PASSWORD")
val ruStoreKeyAlias = System.getenv("RUSTORE_KEY_ALIAS")
val ruStoreKeyPassword = System.getenv("RUSTORE_KEY_PASSWORD")
val hasRuStoreSigning = listOf(
    ruStoreKeystorePath, ruStoreKeystorePassword, ruStoreKeyAlias, ruStoreKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "com.neurofotorf"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.neurofotorf"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (hasRuStoreSigning) {
            create("ruStoreRelease") {
                storeFile = file(ruStoreKeystorePath!!)
                storePassword = ruStoreKeystorePassword
                keyAlias = ruStoreKeyAlias
                keyPassword = ruStoreKeyPassword
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasRuStoreSigning) signingConfig = signingConfigs.getByName("ruStoreRelease")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.compose.runtime:runtime-livedata")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
