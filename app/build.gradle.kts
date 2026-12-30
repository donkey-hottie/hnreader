import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signing = Properties().apply {
    val file = rootProject.file("signing/keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

val appVersion: String = System.getenv("APP_VERSION")?.takeIf { it.isNotBlank() }
    ?: Properties().apply {
        val file = rootProject.file("version.properties")
        if (file.exists()) file.inputStream().use(::load)
    }.getProperty("versionName", "000000.00").trim()
require(Regex("""\d{6}\.\d{2}""").matches(appVersion)) { "Version $appVersion isn't yymmdd.nn" }

android {
    namespace = "com.sprvnp.hnreader"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.sprvnp.hnreader"
        minSdk = 29
        targetSdk = 37
        versionCode = appVersion.replace(".", "").toInt().coerceAtLeast(1)
        versionName = appVersion
    }

    androidResources { localeFilters += "en" }

    signingConfigs {
        if (!signing.isEmpty) {
            create("local") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("local")
            vcsInfo.include = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    packaging {
        dex.useLegacyPackaging = true
        resources.excludes += listOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
            "/META-INF/*.version",
            "/META-INF/*.kotlin_module",
            "/META-INF/versions/**",
            "/kotlin/**",
            "**.kotlin_builtins",
            "DebugProbesKt.bin",
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
