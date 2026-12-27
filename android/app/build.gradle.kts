plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val timerLocalQa = providers.gradleProperty("gym.timerLocalQa").orNull == "true"
val webConfig = rootProject.file("../js/firebase-config.js").readText()
fun webValue(key: String) = Regex("$key:\\s*'([^']+)'").find(webConfig)?.groupValues?.get(1)
    ?: error("Missing public Firebase configuration: $key")

android {
    namespace = "es.codeoverdose.gym"
    compileSdk = 35
    defaultConfig {
        applicationId = "es.codeoverdose.gym"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.1.4-pilot"
        buildConfigField("String", "FIREBASE_PROJECT", "\"${webValue("projectId")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${webValue("apiKey")}\"")
        buildConfigField("boolean","LOCAL_TIMER_QA","false")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    val requestedTestType = providers.gradleProperty("gym.qaBuildType").getOrElse("debug")
    require((requestedTestType == "timerLocalQa") == timerLocalQa) {
        "Local timer QA requires its explicit isolated build and test flags"
    }
    testBuildType = requestedTestType
    if (providers.gradleProperty("gym.qaSigning").orNull == "emulator") {
        signingConfigs.getByName("debug").storeFile = file(
            providers.environmentVariable("GYM_QA_KEYSTORE").get()
        )
    }
    buildTypes {
        if(timerLocalQa) create("timerLocalQa") {
            initWith(getByName("debug"))
            isDebuggable=true
            applicationIdSuffix=".timerqa"
            versionNameSuffix="-local-timer-qa"
            buildConfigField("String","FIREBASE_PROJECT","\"demo-gym-sync\"")
            buildConfigField("String","FIREBASE_API_KEY","\"gym-local-timer-qa\"")
            buildConfigField("boolean","LOCAL_TIMER_QA","true")
            matchingFallbacks += listOf("debug")
        }
        release {
            isMinifyEnabled = false
            // A personal release is signed externally; no signing secrets are in Git.
            if(providers.gradleProperty("gym.qaSigning").orNull=="emulator") signingConfig=signingConfigs.getByName("debug")
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "1g"
    maxParallelForks = 1
    // Native-graphics Robolectric cases observed a prior Application in
    // other configured fixtures in a reused worker. Isolate each class in
    // its own JVM; keep the existing sequential test gate and reports.
    forkEvery = 1L
    // Diagnostics only: the previous full run reached testDebugUnitTest
    // but timed out leaving no test XML. Report the real suite/worker and
    // case names/status, without raw stdout or exception content in CI logs.
    // Existing XML result/failure reporting, test filters and timeout remain.
    testLogging {
        events("started", "passed", "failed", "skipped")
        minGranularity = 0
        displayGranularity = 0
        showStandardStreams = false
        showExceptions = false
        showCauses = false
        showStackTraces = false
    }
    systemProperty("gym.repositoryRoot", rootProject.file("..").absolutePath)
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    System.getProperties().stringPropertyNames().filter {
        it in setOf("http.proxyHost","http.proxyPort","https.proxyHost","https.proxyPort","javax.net.ssl.trustStore")
    }.forEach { systemProperty(it,System.getProperty(it)) }
    systemProperty("http.nonProxyHosts","localhost|127.*|[::1]")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
