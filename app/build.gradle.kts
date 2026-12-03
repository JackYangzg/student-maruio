plugins { id("com.android.application") version "9.2.1" }
android {
    namespace = "cn.learn.quest"
    compileSdk = 36
    defaultConfig {
        applicationId = "cn.learn.quest"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
}

dependencies {
    implementation(files("libs/commonmark-0.21.0.jar"))
}
