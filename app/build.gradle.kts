plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.phonesecurityinspector"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.phonesecurityinspector"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.3"
    }
}