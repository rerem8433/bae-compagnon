import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.bae.compagnon"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.bae.compagnon"
        minSdk = 23
        targetSdk = 34
        versionCode = 11
        // suit la version de Bae ; un 4e nombre (1.6.1.1) pour une version de Compagnon entre deux versions de Bae
        versionName = "1.8.0.1"
    }

    // Clé de signature des versions publiées : gardée hors du dépôt (signature/ est ignoré par git).
    // Sans elle, la compilation utilise la clé de débogage d'Android.
    val key = file("signature/compagnon.p12")
    val keyProps = Properties().apply { file("signature/cle.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
    signingConfigs {
        if (key.exists() && keyProps.getProperty("password") != null) create("compagnon") {
            storeFile = key
            storeType = "PKCS12"
            storePassword = keyProps.getProperty("password")
            keyAlias = "compagnon"
            keyPassword = keyProps.getProperty("password")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("compagnon") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    sourceSets["main"].java.srcDirs("src/main/kotlin")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
}
