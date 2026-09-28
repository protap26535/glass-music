import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.Certificate

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.example"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aistudio.glassmusic.vwwmfh"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        fun getSecretOrEnv(name: String, default: String = ""): String {
            val envVal = System.getenv(name)
            if (!envVal.isNullOrBlank()) return envVal
            val envFile = rootProject.file(".env")
            if (envFile.exists()) {
                val lines = envFile.readLines()
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("$name=")) {
                        val value = trimmed.substringAfter("$name=").trim().removeSurrounding("\"").removeSurrounding("'")
                        if (value.isNotBlank()) return value
                    }
                }
            }
            return default
        }

        val supabaseUrl = getSecretOrEnv("SUPABASE_URL")
        val supabaseAnonKey = getSecretOrEnv("SUPABASE_ANON_KEY")
        val r2PublicBaseUrl = getSecretOrEnv("R2_PUBLIC_BASE_URL", "optional")
        val geminiApiKey = getSecretOrEnv("GEMINI_API_KEY")

        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "R2_PUBLIC_BASE_URL", "\"$r2PublicBaseUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.navigation.compose)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Image loading
    implementation(libs.coil.compose)

    // Networking & Serialization
    implementation(libs.okhttp)
    implementation(libs.logging.interceptor)
    implementation(libs.retrofit)
    implementation(libs.converter.moshi)
    implementation(libs.moshi.kotlin)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // Audio & Media
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.datasource)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.appcheck.debug)
    implementation(libs.firebase.appcheck.recaptcha)

    // Google Play Auth & Modern Credential Manager
    implementation(libs.play.services.auth)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    // ID3 Tagging
    implementation(libs.mp3agic)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.core)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register("printSigningCertificates") {
    group = "diagnostics"
    description = "Prints SHA-1 and SHA-256 signing fingerprints for Google Sign-In and Firebase configuration"
    doLast {
        println("\n=======================================================================")
        println("         GOOGLE SIGN-IN & FIREBASE CERTIFICATE DIAGNOSTICS             ")
        println("=======================================================================")
        println("Application ID: ${android.defaultConfig.applicationId}")

        val keystores = mutableListOf<File>()
        val defaultDebugKeystore = File(System.getProperty("user.home"), ".android/debug.keystore")
        if (defaultDebugKeystore.exists()) keystores.add(defaultDebugKeystore)
        val projectDebugKeystore = rootProject.file("debug.keystore")
        if (projectDebugKeystore.exists() && projectDebugKeystore.absolutePath != defaultDebugKeystore.absolutePath) {
            keystores.add(projectDebugKeystore)
        }

        keystores.forEachIndexed { index, file ->
            try {
                val ks = KeyStore.getInstance(KeyStore.getDefaultType())
                FileInputStream(file).use { fis ->
                    ks.load(fis, "android".toCharArray())
                }
                val cert: Certificate? = ks.getCertificate("androiddebugkey")
                if (cert != null) {
                    val mdSha1 = MessageDigest.getInstance("SHA-1")
                    val sha1 = mdSha1.digest(cert.encoded).joinToString(":") { String.format("%02X", it) }
                    val mdSha256 = MessageDigest.getInstance("SHA-256")
                    val sha256 = mdSha256.digest(cert.encoded).joinToString(":") { String.format("%02X", it) }

                    println("\nKeystore [${index + 1}]: ${file.absolutePath}")
                    println("  Alias     : androiddebugkey")
                    println("  SHA-1     : $sha1")
                    println("  SHA-256   : $sha256")
                }
            } catch (e: Exception) {
                println("\nKeystore [${index + 1}]: ${file.absolutePath} (Error: ${e.message})")
            }
        }

        val googleServicesFile = file("google-services.json")
        if (googleServicesFile.exists()) {
            val content = googleServicesFile.readText()
            println("\nGoogle Services Configuration (app/google-services.json):")
            val webClientIdRegex = Regex("\"client_id\":\\s*\"([^\"]+\\.apps\\.googleusercontent\\.com)\"")
            val matches = webClientIdRegex.findAll(content).map { it.groupValues[1] }.distinct().toList()
            matches.forEach { id ->
                println("  OAuth Client ID: $id")
            }
        }
        println("\nAction required if Status 10 occurs:")
        println("  Copy the SHA-1 above -> Firebase Console -> Project Settings -> Your Apps -> Add Fingerprint")
        println("=======================================================================\n")
    }
}
