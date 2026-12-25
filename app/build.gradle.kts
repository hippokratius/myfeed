import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * Fortlaufender Fallback-versionCode für lokale Builds und CI-Debug-APKs:
 * dieselbe Zählung wie die Releases (Anzahl Commits). Der frühere Default 1
 * war kleiner als jede installierte Release-App – Android lehnt ein solches
 * Update als Downgrade ab, und erst ein Deinstallieren (mit Verlust aller
 * Feeds) machte die APK installierbar.
 */
fun gitCommitCount(): Int = runCatching {
    val process = ProcessBuilder("git", "rev-list", "--count", "HEAD")
        .directory(rootProject.projectDir)
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
    if (process.waitFor() == 0) output.toIntOrNull() ?: 1 else 1
}.getOrDefault(1)

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "de.hippokratius.myfeed"
    compileSdk = 35

    defaultConfig {
        // Bleibt trotz Umbenennung in "MyFeed" bei der alten ID: Eine geänderte
        // applicationId wäre für Android eine neue App – Updates über bestehende
        // Installationen würden abgelehnt, Feeds und Einstellungen gingen verloren.
        applicationId = "de.hippokratius.kvaesitsorss"
        minSdk = 26
        targetSdk = 35
        // Die CI setzt Version automatisch per -PversionCode/-PversionName
        // (CalVer, siehe .github/workflows/release.yml); ohne Property gilt
        // die Commit-Anzahl, damit lokale und CI-Debug-APKs immer neuer sind
        // als die zuletzt installierte Release-App.
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: gitCommitCount()
        versionName = (findProperty("versionName") as String?) ?: "1.0.0"
    }

    // Fester Debug-Keystore, damit CI-Builds über Installationen hinweg
    // dieselbe Signatur tragen (sonst lehnt Android Updates ab).
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("signing/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            // Gleicher fester Keystore wie debug: Die Release-APK aus der CI
            // muss über bestehende (debug-signierte) Installationen updatebar
            // sein – ein anderer Key würde von Android abgelehnt.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Von der Nextcloud-SSO-Bibliothek verlangt (java.time & Co. auf minSdk 26).
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Die SSO-Bibliothek zieht transitiv eine neuere kotlin-stdlib (2.2.x), deren
// Metadaten der 2.0.21-Compiler nicht lesen kann. Die Bibliothek selbst ist
// Java – die stdlib auf die Projekt-Kotlin-Version zu pinnen ist daher sicher.
configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}")
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Nextcloud-Backend: Konto + Netzwerk über die Files-App (SSO), JSON in :core.
    implementation(libs.nextcloud.sso)
    implementation(libs.kotlinx.serialization.json)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
