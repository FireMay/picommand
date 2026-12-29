plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    // Kein verschlüsselter Google-Abhängigkeitsblock in der APK (Vorgabe von IzzyOnDroid/F-Droid)
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    namespace = "de.firemay.picommand"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.firemay.picommand"
        minSdk = 29
        targetSdk = 36
        // Build-Nummer = GitHub-Laufnummer -> die App erkennt damit neuere Releases (Tag build-N)
        // Die Play-Store-Fassung zählt ab 10000 (VERSION_CODE), damit sie immer neuer ist als die von GitHub
        versionCode = (System.getenv("VERSION_CODE") ?: System.getenv("GITHUB_RUN_NUMBER"))?.toIntOrNull() ?: 1
        versionName = "3.4.1"
        // Fassung für den Google Play Store (gradle … -Pplay): ohne eigene Update-Suche und ohne Spendenhinweise
        buildConfigField("boolean", "PLAY", project.hasProperty("play").toString())
    }

    // Release-Schlüssel kommt aus GitHub-Secrets (siehe Workflow), nie aus dem Repo.
    val releaseStore = System.getenv("KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseStore != null) {
            create("release") {
                storeFile = releaseStore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "picommand"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // Code verkleinern (R8) und ungenutzte Ressourcen entfernen
            isMinifyEnabled = true
            isShrinkResources = true
            // Nur für den automatischen Test im Emulator (Workflow "screenshots"), nie für veröffentlichte APKs
            isDebuggable = project.hasProperty("pcTestRelease")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Ohne Secrets (z. B. in Forks) wird mit dem lokalen Debug-Schlüssel signiert
            signingConfig = if (releaseStore != null) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/versions/*/OSGI-INF/MANIFEST.MF",
                "META-INF/versions/**/OSGI-INF/**",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    // XZ-Entpacker für Raspberry-Pi-OS-Abbilder (.img.xz)
    implementation("org.tukaani:xz:1.13")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.security:security-crypto:1.0.0")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    // QR-Codes erzeugen und scannen (funktioniert ohne Google-Dienste, z. B. auf Fire-Tablets)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // SSH / SFTP (gepflegter JSch-Fork) + Bouncy Castle für ed25519/curve25519
    implementation("com.github.mwiede:jsch:2.28.9")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")

    testImplementation("junit:junit:4.13.2")
}
