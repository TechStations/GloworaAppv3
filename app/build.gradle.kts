plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.glowora.app"
    compileSdk = 34
    defaultConfig { applicationId = "com.glowora.app"; minSdk = 24; targetSdk = 34; versionCode = 3; versionName = "3.0" }
    signingConfigs {
        // Fixed key used only for GitHub builds so every new APK installs OVER the old one and keeps data.
        create("ci") { storeFile = file("glowora-ci.jks"); storePassword = "glowora123"; keyAlias = "glowora"; keyPassword = "glowora123" }
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        getByName("debug") { if (System.getenv("CI") != null) signingConfig = signingConfigs.getByName("ci") }
        getByName("release") { isMinifyEnabled = false }
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
}
