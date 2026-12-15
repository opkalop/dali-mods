import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dali.mods"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.dali.mods"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        resourceConfigurations += listOf("ru", "hy")
    }

    signingConfigs {
        create("release") {
            storeFile = file("../keystore/dali-mods.p12")
            storeType = "PKCS12"
            storePassword = "dalimods"
            keyAlias = "dali-mods"
            keyPassword = "dalimods"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.11"
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.android.tools.build:apksig:8.3.2")
    implementation("androidx.core:core-ktx:1.13.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
}

// ---------------------------------------------------------------------------
// The key that signs the modded games is generated locally, on your machine.
// It is never published: every checkout gets its own key.
// ---------------------------------------------------------------------------

val modKeyFile = file("src/main/assets/modsigning.key")
val modCertFile = file("src/main/assets/modsigning.crt")

fun pemBlock(type: String, der: ByteArray): String {
    val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der)
    return "-----BEGIN $type-----\n$body\n-----END $type-----\n"
}

val ensureModSigningKey by tasks.registering {
    description = "Creates the key that signs modded games (once per machine)."
    val keyFile = modKeyFile
    val certFile = modCertFile
    outputs.files(keyFile, certFile)
    doLast {
        if (keyFile.exists() && certFile.exists()) return@doLast
        keyFile.parentFile?.mkdirs()
        val p12 = File(temporaryDir, "mod.p12")
        p12.parentFile?.mkdirs()
        val keytool = File(System.getProperty("java.home"), "bin/keytool")
        check(keytool.exists()) { "keytool not found at ${keytool.absolutePath}" }
        val process = ProcessBuilder(
            keytool.absolutePath, "-genkeypair",
            "-keystore", p12.absolutePath,
            "-storetype", "PKCS12",
            "-alias", "dali-mods",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", "10000",
            "-storepass", "dalimods",
            "-keypass", "dalimods",
            "-dname", "CN=Dali Mods",
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { "keytool failed: $output" }

        val store = KeyStore.getInstance("PKCS12")
        p12.inputStream().use { store.load(it, "dalimods".toCharArray()) }
        val key = store.getKey("dali-mods", "dalimods".toCharArray()) as PrivateKey
        val cert = store.getCertificate("dali-mods") as X509Certificate
        keyFile.writeText(pemBlock("PRIVATE KEY", key.encoded))
        certFile.writeText(pemBlock("CERTIFICATE", cert.encoded))
        p12.delete()
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(ensureModSigningKey)
}
