plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "de.hoerraum"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "de.hoerraum"
        minSdk = 26
        targetSdk = 37
        versionCode = 25
        versionName = "3.1"
        manifestPlaceholders["appLabel"] = "Hörraum"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        // Non-debuggable sideload variant for devices updating from the original private APK.
        create("sideload") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        // Test version that installs next to the normal app. Signed after the build with its own key.
        create("beta") {
            initWith(getByName("sideload"))
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta.1"
            manifestPlaceholders["appLabel"] = "Hörraum Beta"
            signingConfig = null
            matchingFallbacks += "release"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources {
        // Android's own settings offer these for Hörraum, whatever language the phone speaks.
        generateLocaleConfig = true
        // Languages only the libraries know would hide a second language the listener understands.
        localeFilters += listOf("en", "de", "fr", "es", "it", "pt", "nl", "pl", "cs", "tr",
            "sv", "da", "nb", "fi", "hu", "ro", "bg", "el", "hr", "sk", "uk", "ru", "sr", "hi", "vi", "ja", "ko", "zh-rCN", "zh-rTW", "in")
    }
    sourceSets["main"].assets.srcDir(rootProject.file("licenses"))
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-core")
    implementation("com.materialkolor:material-kolor:5.0.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("androidx.media3:media3-session:1.11.2")
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.2")
    implementation("androidx.media3:media3-cast:1.11.2")
    implementation("androidx.car.app:app:1.8.0")
    "sideloadImplementation"("androidx.car.app:app-projected:1.8.0")
    "betaImplementation"("androidx.car.app:app-projected:1.8.0")
    releaseImplementation("androidx.car.app:app-projected:1.8.0")
    // The window a car with Android inside opens. Only for looking at the pages in a simulated one.
    debugImplementation("androidx.car.app:app-automotive:1.8.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.car.app:app-testing:1.8.0")
}
