import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

fun prop(name: String): String = providers.gradleProperty(name).get()

android {
    namespace = "tn.taxistes.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "tn.taxistes"
        minSdk = 26 // §9.11
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("long", "CLOUD_PROJECT_NUMBER", "${prop("taxistes.cloudProjectNumber")}L")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "API_BASE_URL", "\"${prop("taxistes.apiBaseUrl.debug")}\"")
            buildConfigField("String", "MAP_STYLE_URL", "\"${prop("taxistes.mapStyleUrl.debug")}\"")
            // debug builds attest with a fixed fake token; the backend's test mode accepts it (§9.10)
            buildConfigField("boolean", "FAKE_INTEGRITY", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "API_BASE_URL", "\"${prop("taxistes.apiBaseUrl.release")}\"")
            buildConfigField("String", "MAP_STYLE_URL", "\"${prop("taxistes.mapStyleUrl.release")}\"")
            buildConfigField("boolean", "FAKE_INTEGRITY", "false")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets.getByName("main").kotlin.directories += layout.buildDirectory.dir("generated/openapi/src/main/kotlin").get().asFile.path
    sourceSets.getByName("main").assets.directories += layout.buildDirectory.dir("generated/gazetteer").get().asFile.path

    testOptions.unitTests.isReturnDefaultValues = true

    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
}

// Retrofit client generated from the shared contract (api/openapi.yaml, exported by the backend's OpenApiExportIT).
val openApiGenerate = tasks.named<GenerateTask>("openApiGenerate") {
    generatorName.set("kotlin")
    library.set("jvm-retrofit2")
    inputSpec.set(rootProject.file("../api/openapi.yaml").path)
    outputDir.set(layout.buildDirectory.dir("generated/openapi").get().asFile.path)
    packageName.set("tn.taxistes.api")
    globalProperties.set(mapOf("apis" to "", "models" to "", "supportingFiles" to "", "modelDocs" to "false", "apiDocs" to "false"))
    configOptions.set(
        mapOf(
            "serializationLibrary" to "kotlinx_serialization",
            "useCoroutines" to "true",
            "dateLibrary" to "java8",
            "enumUnknownDefaultCase" to "true",
            "omitGradleWrapper" to "true",
            "sourceFolder" to "src/main/kotlin",
        ),
    )
    inputs.file(rootProject.file("../api/openapi.yaml"))
}
// The gazetteer snapshot shipped in the APK, so AREA mode works offline from the first launch (§9.5).
val copyGazetteer = tasks.register<Copy>("copyGazetteer") {
    from(rootProject.file("../api/gazetteer-bundle.json"))
    into(layout.buildDirectory.dir("generated/gazetteer"))
}
tasks.named("preBuild") { dependsOn(openApiGenerate, copyGazetteer) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging) // used by the generated ApiClient; we build our own client
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.retrofit.scalars)
    implementation(libs.maplibre)
    implementation(libs.play.integrity)
    implementation(libs.androidx.work)
    // evidence videos are re-encoded to 720p before upload (Phase 14)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.media3.common)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.accessibility)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.work.testing)
}
