plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    val clientSuffix = providers.gradleProperty("CLIENT_SUFFIX").orElse("").get()
    val updateVariant = when {
        "testa" in clientSuffix -> "testa"
        "testb" in clientSuffix -> "testb"
        "b" in clientSuffix -> "b"
        else -> "a"
    }
    namespace = "dev.securemessenger"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "dev.securemessenger"
        minSdk = 26
        targetSdk = 37
        versionCode = 6
        versionName = "0.5.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a") }
        buildConfigField("String", "API_BASE_URL", "\"${providers.gradleProperty("API_BASE_URL").orElse("https://127.0.0.1:8443/").get()}\"")
        buildConfigField("String", "API_FALLBACK_URL", "\"${providers.gradleProperty("API_FALLBACK_URL").orElse("").get()}\"")
        buildConfigField("Boolean", "CALLS_ENABLED", "true")
        buildConfigField(
            "String",
            "UPDATE_VARIANT",
            "\"$updateVariant\"",
        )
    }

    val signingEnvironment = listOf(
        "MESSENGER_KEYSTORE_FILE",
        "MESSENGER_KEYSTORE_PASSWORD",
        "MESSENGER_KEY_ALIAS",
        "MESSENGER_KEY_PASSWORD",
    ).associateWith { providers.environmentVariable(it) }
    signingConfigs {
        create("release") {
            if (signingEnvironment.values.any { it.isPresent }) {
                require(signingEnvironment.values.all { it.isPresent }) {
                    "Set all MESSENGER_KEYSTORE_FILE, MESSENGER_KEYSTORE_PASSWORD, MESSENGER_KEY_ALIAS and MESSENGER_KEY_PASSWORD variables"
                }
                storeFile = file(signingEnvironment.getValue("MESSENGER_KEYSTORE_FILE").get())
                storePassword = signingEnvironment.getValue("MESSENGER_KEYSTORE_PASSWORD").get()
                keyAlias = signingEnvironment.getValue("MESSENGER_KEY_ALIAS").get()
                keyPassword = signingEnvironment.getValue("MESSENGER_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = providers.gradleProperty("CLIENT_SUFFIX").orNull
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        release {
            applicationIdSuffix = providers.gradleProperty("CLIENT_SUFFIX").orNull
            buildConfigField(
                "Boolean",
                "CALLS_ENABLED",
                providers.gradleProperty("CALLS_ENABLED").orElse("false").get(),
            )
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    packaging {
        jniLibs {
            excludes += "**/libsignal_jni_testing.so"
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "libsignal_jni*.dylib"
            excludes += "signal_jni*.dll"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.window)
    implementation(libs.okhttp)
    implementation(libs.sqlcipher)
    implementation(libs.libsignal.android)
    implementation(libs.libsignal.client)
    implementation(libs.zxing.core)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.datasource)
    implementation(libs.webrtc)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material3.adaptive.layout)
    implementation(libs.compose.material.icons)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.kotlin.test.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.room.testing)
}
