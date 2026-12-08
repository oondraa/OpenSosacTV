import java.util.Properties

plugins {
    id("com.android.application")
}

// Podpisový klíč mimo git (android/keystore.properties + .jks). Bez něj se podepíše
// ladicím klíčem, a takové APK pak nejde aktualizovat přes verzi podepsanou ostrým.
val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

android {
    namespace = "io.github.oondraa.opensosactv"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.oondraa.opensosactv"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        // Web, který aplikace ukazuje. Aktualizuje se sám s každým pushem do main.
        buildConfigField("String", "APP_URL", "\"https://oondraa.github.io/OpenSosacTV/\"")
    }
    buildFeatures { buildConfig = true }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes {
        // Ladicí verze: web z počítače (npm run build && npx vite preview, adb reverse tcp:4173 tcp:4173).
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "APP_URL", "\"" + (project.findProperty("appUrl") ?: "http://localhost:4173/") + "\"")
            manifestPlaceholders["cleartext"] = "true"
        }
        release {
            manifestPlaceholders["cleartext"] = "false"
            isMinifyEnabled = false
            signingConfig = if (keystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
