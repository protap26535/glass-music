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
        versionCode = 2
        versionName = "2.0"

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
        val shareBaseUrl = getSecretOrEnv("SHARE_BASE_URL")
        val geminiApiKey = getSecretOrEnv("GEMINI_API_KEY")

        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "R2_PUBLIC_BASE_URL", "\"$r2PublicBaseUrl\"")
        buildConfigField("String", "SHARE_BASE_URL", "\"$shareBaseUrl\"")
    }

    signingConfigs {
        getByName("debug") {
            val projectKeystore = rootProject.file("debug.keystore")
            if (projectKeystore.exists()) {
                storeFile = projectKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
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
            signingConfig = signingConfigs.getByName("debug")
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
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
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

    // WorkManager (Offline analytics synchronization)
    implementation(libs.androidx.work.runtime.ktx)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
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

        var activeSha1: String? = null
        var activeSha256: String? = null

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

                    if (activeSha1 == null) {
                        activeSha1 = sha1
                        activeSha256 = sha256
                    }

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
            
            try {
                @Suppress("UNCHECKED_CAST")
                val rootJson = groovy.json.JsonSlurper().parseText(content) as? Map<String, Any>
                @Suppress("UNCHECKED_CAST")
                val projectInfo = rootJson?.get("project_info") as? Map<String, Any>
                val projectId = projectInfo?.get("project_id")?.toString() ?: "Unknown"
                println("  Project ID     : $projectId")

                @Suppress("UNCHECKED_CAST")
                val clientList = rootJson?.get("client") as? List<Map<String, Any>>
                if (!clientList.isNullOrEmpty()) {
                    val clientObj = clientList[0]
                    @Suppress("UNCHECKED_CAST")
                    val clientInfo = clientObj["client_info"] as? Map<String, Any>
                    @Suppress("UNCHECKED_CAST")
                    val androidClientInfo = clientInfo?.get("android_client_info") as? Map<String, Any>
                    val pkgName = androidClientInfo?.get("package_name")?.toString() ?: "Unknown"
                    println("  Package Name   : $pkgName")

                    println("  Registered OAuth Clients in Firebase:")
                    @Suppress("UNCHECKED_CAST")
                    val oauthList = clientObj["oauth_client"] as? List<Map<String, Any>>
                    oauthList?.forEach { oauthObj ->
                        val clientId = oauthObj["client_id"]?.toString() ?: ""
                        val clientType = oauthObj["client_type"]?.toString() ?: ""
                        val typeLabel = when (clientType) {
                            "1" -> "Android (Type 1)"
                            "3" -> "Web OAuth (Type 3)"
                            else -> "Type $clientType"
                        }
                        @Suppress("UNCHECKED_CAST")
                        val androidInfo = oauthObj["android_info"] as? Map<String, Any>
                        val certHash = androidInfo?.get("certificate_hash")?.toString()

                        println("    • [$typeLabel] $clientId")
                        if (!certHash.isNullOrBlank()) {
                            val formattedHash = certHash.chunked(2).joinToString(":").uppercase()
                            val matchesActive = activeSha1?.replace(":", "")?.equals(certHash, ignoreCase = true) == true
                            println("      Certificate SHA-1 : $formattedHash ${if (matchesActive) "✓ [MATCHES ACTIVE SIGNING CERTIFICATE]" else ""}")
                        }
                    }
                }
            } catch (e: Exception) {
                println("  Error parsing JSON: ${e.message}")
            }
        } else {
            println("\nWARNING: app/google-services.json NOT FOUND!")
        }

        val activeHashRaw = activeSha1?.replace(":", "")?.lowercase()
        val isRegistered = googleServicesFile.exists() && activeHashRaw != null && googleServicesFile.readText().lowercase().contains(activeHashRaw)
        println("\nFingerprint Match Status:")
        if (isRegistered) {
            println("  ✓ SUCCESS: Local signing certificate ($activeSha1) is REGISTERED in google-services.json!")
        } else {
            println("  ✗ MISMATCH: Local signing certificate ($activeSha1) NOT found in google-services.json.")
        }
        println("=======================================================================\n")
    }
}
