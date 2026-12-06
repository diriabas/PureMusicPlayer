import java.util.Base64


plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signingStoreBase64 = System.getenv("ANDROID_KEYSTORE_BASE64") ?: ""
val signingStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: ""
val signingKeyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: ""
val signingKeyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: ""

val signingStoreFile = layout.buildDirectory.file("secure-signing/puremusic.jks").get().asFile
if (signingStoreBase64.isNotBlank()) {
    signingStoreFile.parentFile.mkdirs()
    signingStoreFile.writeBytes(Base64.getDecoder().decode(signingStoreBase64))
}

android {
    namespace = "com.diriabas.puremusicplayer"
    compileSdk = 35

    signingConfigs {
        create("stable") {
            storeFile = signingStoreFile
            storePassword = signingStorePassword
            keyAlias = signingKeyAlias
            keyPassword = signingKeyPassword
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("stable")
        }
    }

    defaultConfig {
        applicationId = "com.diriabas.puremusicplayer"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "0.1.5"
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("com.mpatric:mp3agic:0.9.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
