import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val developmentApiUrl = providers.gradleProperty("luminoDevApiUrl")
    .orElse("http://10.0.2.2:3215/api/v1/")
    .get()
val stagingApiUrl = providers.gradleProperty("luminoStagingApiUrl").orElse("").get()
val productionApiUrl = providers.gradleProperty("luminoProductionApiUrl").orElse("").get()
val isolatedPhysicalTestPackage = providers.gradleProperty("luminoSp02IsolatedPhysical")
    .map(String::toBooleanStrict)
    .orElse(false)
    .get()
val isolatedPhysicalTestApplicationIdSuffix = providers.gradleProperty("luminoSp02PhysicalApplicationIdSuffix")
    .orElse("")
    .get()
val isolatedPhysicalLiveRunner = providers.gradleProperty("luminoSp02PhysicalLiveRunner")
    .map(String::toBooleanStrict)
    .orElse(false)
    .get()

require(!isolatedPhysicalLiveRunner || isolatedPhysicalTestPackage) {
    "luminoSp02PhysicalLiveRunner=true requires the isolated synthetic package."
}

if (isolatedPhysicalTestPackage) {
    val packageVariantTasks = setOf("assembleDevDebug", "assembleDevDebugAndroidTest")
    val requestedTasks = gradle.startParameter.taskNames.map { it.substringAfterLast(':') }.toSet()
    require(requestedTasks.isNotEmpty() && requestedTasks.all(packageVariantTasks::contains)) {
        "luminoSp02IsolatedPhysical=true is limited to assembleDevDebug and assembleDevDebugAndroidTest; it cannot be used for install, release, staging, production, or aggregate tasks."
    }
    require(isolatedPhysicalTestApplicationIdSuffix == ".dev.sp02physical.ls0505") {
        "luminoSp02IsolatedPhysical requires the newly authorized isolated package suffix .dev.sp02physical.ls0505."
    }
    val physicalApiUri = URI(developmentApiUrl)
    require(
        physicalApiUri.scheme == "http" &&
            physicalApiUri.host == "127.0.0.1" &&
            physicalApiUri.port in 1..65535 &&
            physicalApiUri.rawUserInfo == null &&
            physicalApiUri.rawQuery == null &&
            physicalApiUri.rawFragment == null &&
            physicalApiUri.rawPath == "/api/v1/",
    ) {
        "luminoSp02IsolatedPhysical requires luminoDevApiUrl=http://127.0.0.1:<valid-port>/api/v1/ with no credentials, query, or fragment."
    }
}

android {
    namespace = "com.wokant.luminostudy"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.wokant.luminostudy"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // Focal instrumentation must not start the Application that purges the installed Room database.
        testInstrumentationRunner = if (isolatedPhysicalLiveRunner) {
            "androidx.test.runner.AndroidJUnitRunner"
        } else {
            "com.wokant.luminostudy.LuminoHiltTestRunner"
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("dev") {
            dimension = "environment"
            applicationIdSuffix = if (isolatedPhysicalTestPackage) isolatedPhysicalTestApplicationIdSuffix else ".dev"
            buildConfigField("String", "API_BASE_URL", "\"$developmentApiUrl\"")
            buildConfigField("boolean", "ALLOW_LOCAL_CLEARTEXT", "true")
        }
        create("staging") {
            dimension = "environment"
            buildConfigField("String", "API_BASE_URL", "\"$stagingApiUrl\"")
            buildConfigField("boolean", "ALLOW_LOCAL_CLEARTEXT", "false")
        }
        create("production") {
            dimension = "environment"
            buildConfigField("String", "API_BASE_URL", "\"$productionApiUrl\"")
            buildConfigField("boolean", "ALLOW_LOCAL_CLEARTEXT", "false")
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    if (isolatedPhysicalTestPackage) {
        val physicalResources = sourceSets.maybeCreate("devDebug").res
        physicalResources.directories.add("src/devPhysical/res")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.mockwebserver)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
