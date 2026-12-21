import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.cashmere.svt"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.cashmere.svt"
        minSdk = 26
        targetSdk = 36
        versionCode = 26122100
        versionName = "1.0.4"

        val apiPlaceholders = mapOf(
            "API_BBS_HOST" to "https://bbs-api.example.invalid",
            "API_TAKUMI_HOST" to "https://takumi-api.example.invalid",
            "API_RECORD_HOST" to "https://record-api.example.invalid",
            "API_PASSPORT_HOST" to "https://passport-api.example.invalid",
            "API_PLANET_CDK_HOST" to "https://cdk-api.example.invalid",
            "API_WEB_ORIGIN" to "https://www.example.invalid",
            "API_APP_ORIGIN" to "https://app.example.invalid",
            "API_WEBSTATIC_ORIGIN" to "https://webstatic.example.invalid",
            "API_PLANET_WEB_ORIGIN" to "https://planet.example.invalid",
            "API_PLANET_RECORD_H5" to "https://act.example.invalid/placeholder/record/index.html",
            "API_GEETEST_V3_SCRIPT" to "https://captcha.example.invalid/placeholder/v3.js",
            "API_GEETEST_V4_SCRIPT" to "https://captcha.example.invalid/placeholder/v4.js",
            "API_PATH_QR_CREATE" to "/placeholder/qr/create",
            "API_PATH_QR_QUERY" to "/placeholder/qr/query",
            "API_PATH_SMS_SEND" to "/placeholder/sms/send",
            "API_PATH_SMS_LOGIN" to "/placeholder/sms/login",
            "API_PATH_SESSION_EXCHANGE" to "/placeholder/session/exchange",
            "API_PATH_SESSION_LOGOUT" to "/placeholder/session/logout",
            "API_PATH_COOKIE_TOKEN" to "/placeholder/auth/cookie-token",
            "API_PATH_LTOKEN" to "/placeholder/auth/ltoken",
            "API_PATH_USER_PROFILE" to "/placeholder/user/profile",
            "API_PATH_BOUND_ROLES" to "/placeholder/binding/roles",
            "API_PATH_PLANET_INDEX" to "/placeholder/planet/index",
            "API_PATH_PLANET_BASIC" to "/placeholder/planet/basic",
            "API_PATH_PLANET_CDK" to "/placeholder/planet/cdk",
            "API_APP_ID" to "PLACEHOLDER_APP_ID",
            "API_APP_VERSION" to "0.0.0",
            "API_DS1_WEB_SALT" to "PLACEHOLDER_DS1_SALT",
            "API_DS2_SALT" to "PLACEHOLDER_DS2_SALT",
            "API_RSA_PUBLIC_KEY" to "PLACEHOLDER_RSA_PUBLIC_KEY",
            "API_PLANET_GAME_BIZ" to "PLACEHOLDER_GAME_BIZ",
            "API_RPC_PACKAGE" to "PLACEHOLDER_RPC_PACKAGE",
            "API_RPC_CHANNEL_APP" to "PLACEHOLDER_CHANNEL_APP",
            "API_RPC_CHANNEL_WEB" to "PLACEHOLDER_CHANNEL_WEB",
            "API_UA_APP_TAG" to "PLACEHOLDER_UA_TAG",
        )
        val useApiPlaceholders = providers.gradleProperty("useApiPlaceholders").orNull?.equals("true", ignoreCase = true) == true
        val apiProps = Properties().apply {
            val file = rootProject.file("api.local.properties")
            if (!useApiPlaceholders && file.exists()) {
                file.inputStream().use { load(it) }
            }
        }
        apiPlaceholders.forEach { (key, placeholder) ->
            val resolved = if (useApiPlaceholders) placeholder else apiProps.getProperty(key)?.trim().takeUnless { it.isNullOrEmpty() } ?: placeholder
            val escaped = resolved.replace("\\", "\\\\").replace("\"", "\\\"")
            buildConfigField("String", key, "\"$escaped\"")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.foundation:foundation:1.11.0")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    // Backdrop 2.0.0's Android AAR requires compileSdk 37.
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("com.google.code.gson:gson:2.13.2")
    testImplementation("junit:junit:4.13.2")
}
