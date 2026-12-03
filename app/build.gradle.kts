import java.util.Properties

plugins { id("com.android.application") version "9.2.1" }
val development = Properties().apply {
    val file = rootProject.file(".env.local")
    if (file.isFile) file.inputStream().use { load(it) }
}
android {
    buildFeatures { buildConfig = true }
    buildTypes {
        getByName("debug") {
            val key = development.getProperty("DOUBAO_API_KEY", "")
            require(key.all { it.isLetterOrDigit() || it in "-_." }) { "Unsupported credential format" }
            buildConfigField("String", "DEVELOPMENT_JUDGE_KEY", "\"" + key + "\"")
        }
    }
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
