plugins { id("com.android.application") version "9.2.1" }
android {
    namespace = "cn.learn.quest"
    compileSdk = 36
    defaultConfig {
        applicationId = "cn.learn.quest"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "cn.learn.quest.TrailInteractionChecks"
        versionCode = 6
        versionName = "0.4"
        // 故事生成的 DeepSeek 密钥在构建时从仓库根目录的 .env.local 注入进 APK，
        // 应用内不再提供任何配置入口；.env.local 已被 .gitignore 排除，不会进 git。
        val env = rootProject.file(".env.local").takeIf { it.exists() }?.readLines()
            ?.mapNotNull { line ->
                line.split('=', limit = 2).takeIf { it.size == 2 && !it[0].startsWith("#") }
                    ?.let { it[0].trim() to it[1].trim() }
            }?.toMap() ?: emptyMap()
        fun secret(name: String, fallback: String) =
            (env[name]?.takeIf { it.isNotBlank() } ?: fallback).replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "DEEPSEEK_KEY", "\"${secret("DEEPSEEK_API_KEY", "")}\"")
        buildConfigField("String", "DEEPSEEK_MODEL", "\"${secret("DEEPSEEK_MODEL", "deepseek-chat")}\"")
        buildConfigField("String", "DOUBAO_KEY", "\"${secret("DOUBAO_API_KEY", "")}\"")
    }
    if (!providers.gradleProperty("includeServiceKeys").map { it.toBoolean() }.getOrElse(false)) buildTypes.named("release") {
        buildConfigField("String", "DEEPSEEK_KEY", "\"\"")
        buildConfigField("String", "DOUBAO_KEY", "\"\"")
    }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation(files("libs/commonmark-0.21.0.jar"))
}
