plugins {
    id("com.android.application")
}
android {
    namespace = "com.sidnamo.aiagent"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.sidnamo.aiagent"
        minSdk = 33
        targetSdk = 36
        versionCode = 54
        versionName = "1.0.25"
    }
    signingConfigs {
        create("release") {
            val storePath = System.getenv("AIAGENT_KEYSTORE_FILE")
            if (storePath != null) {
                storeFile = file(storePath)
                storeType = "pkcs12"
                storePassword = System.getenv("AIAGENT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("AIAGENT_KEY_ALIAS")
                keyPassword = System.getenv("AIAGENT_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (System.getenv("AIAGENT_KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.1")
    testImplementation("junit:junit:4.13.2")
}
