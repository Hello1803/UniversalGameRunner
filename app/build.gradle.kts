
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.gamerunner"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.gamerunner"
        minSdk = 26
        targetSdk = 36

        val service = providers.gradleProperty("ugrSignalUrl").orElse("").get().trim().trimEnd('/')
        require(service.isEmpty() || service.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?"))) {
            "Set ugrSignalUrl to an HTTPS origin without a path"
        }
        resValue("string", "friend_service", service)
        versionCode = 15
        versionName = "0.11.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.core:core:1.13.1")
}
