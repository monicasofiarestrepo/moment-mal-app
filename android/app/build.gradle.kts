import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Content lives in its own git repo next to android/ (one per flavor). Bundle manifest + decks as the offline/initial copy.
//   personal → ../content     (Deutsch, Systemdesign, …)
//   francais → ../content-fr  (French for Spanish speakers)
val contentDirs = mapOf("personal" to "../content", "francais" to "../content-fr")
val syncContentTasks = contentDirs.map { (flavor, dir) ->
    tasks.register<Sync>("syncContent${flavor.replaceFirstChar { it.uppercase() }}") {
        from(rootProject.file(dir)) { include("manifest.json", "decks/**") }
        into(layout.buildDirectory.dir("generated/content-assets/$flavor/content"))
    }
}

// APK and bundle files are called flashpause-<flavor>-<type>. The application id is app.flashpause
// (it was app.momentmal: that build is a different app on the phone; move data over with Backup).
base { archivesName.set("flashpause") }

android {
    namespace = "app.momentmal"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.flashpause"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    flavorDimensions += "contenido"
    productFlavors {
        create("personal") {
            dimension = "contenido"
            isDefault = true
            buildConfigField("String", "CONTENT_REPO", "\"monicasofiarestrepo/moment-mal-content\"")
        }
        create("francais") {
            dimension = "contenido"
            applicationIdSuffix = ".francais"
            buildConfigField("String", "CONTENT_REPO", "\"monicasofiarestrepo/moment-mal-francais\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal app, sideloaded: the debug key is fine.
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

    contentDirs.keys.forEach { flavor ->
        sourceSets[flavor].assets.srcDir(layout.buildDirectory.dir("generated/content-assets/$flavor"))
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

tasks.named("preBuild") { dependsOn(syncContentTasks) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.sqlite.jdbc)
}
