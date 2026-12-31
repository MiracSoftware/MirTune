plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Yeni sürüm için yalnızca bu satır artırılır, sonra release.ps1 çalıştırılır.
val appVersion = "2.1"

android {
    namespace = "com.mir.mirtune"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.mir.mirtune"
        minSdk = 37
        targetSdk = 37
        val (major, minor) = appVersion.split(".").map { it.toInt() }
        versionCode = major * 1000 + minor
        versionName = appVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    buildTypes {
        // Güncellemenin eskisinin üstüne kurulabilmesi için her sürüm aynı anahtarla imzalanır.
        release { signingConfig = signingConfigs.getByName("debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
