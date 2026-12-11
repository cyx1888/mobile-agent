import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val signingKeys = mapOf(
    "KEYSTORE_PATH" to "storeFile",
    "KEYSTORE_PASSWORD" to "storePassword",
    "KEY_ALIAS" to "keyAlias",
    "KEY_PASSWORD" to "keyPassword",
)
val signingEnvironment = signingKeys.keys.associateWith { providers.environmentVariable(it).orNull }
val releaseCredentials = if (signingEnvironment.values.any { it != null }) {
    signingEnvironment
} else {
    providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties")).asText.orNull?.let { text ->
        val properties = Properties().apply { load(StringReader(text)) }
        signingKeys.mapValues { (name, property) ->
            properties.getProperty(property) ?: properties.getProperty(name)
        }
    }
}
val releaseKeystore = releaseCredentials?.let { values ->
    val missing = signingKeys.keys.filter { values[it].isNullOrBlank() }
    require(missing.isEmpty()) { "Incomplete release signing configuration. Missing ${missing.joinToString()}." }
    rootProject.file(requireNotNull(values["KEYSTORE_PATH"])).also {
        require(it.isFile) { "Release keystore file not found. Check storeFile or KEYSTORE_PATH." }
    }
}

android {
    namespace = "com.notiradar.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.notiradar.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.1.0"
    }

    buildFeatures { compose = true }
    sourceSets.getByName("test").resources.srcDir("schemas")

    val releaseSigning = if (releaseKeystore != null && releaseCredentials != null) {
        signingConfigs.create("release") {
            storeFile = releaseKeystore
            storePassword = releaseCredentials["KEYSTORE_PASSWORD"]
            keyAlias = releaseCredentials["KEY_ALIAS"]
            keyPassword = releaseCredentials["KEY_PASSWORD"]
        }
    } else {
        signingConfigs.getByName("debug")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = releaseSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.androidx.work)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
}
