plugins { id("com.android.application") }

android {
    namespace = "dev.example.astopdemo"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "dev.example.astopdemo"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    buildFeatures { buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val coreVersion = "26.12.26+2aac4ac.4"
    val localAar = file("libs/core-sdk-$coreVersion.aar")
    if (localAar.isFile) {
        // 直接引用 AAR 时，Gradle 无法读取 POM，需要补齐该版本的依赖。
        implementation(files(localAar))
        implementation("androidx.compose.runtime:runtime-annotation:1.13.0")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
        implementation("org.jetbrains.kotlin:kotlin-stdlib:2.2.10")
        implementation("com.google.protobuf:protobuf-javalite:4.36.2")
        implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.2")
        implementation("org.luckypray:dexkit:2.3.1")
        implementation("androidx.core:core-ktx:1.19.1")
        implementation("androidx.work:work-runtime-ktx:2.12.0")
        implementation("com.squareup.okhttp3:okhttp:5.5.1")
        implementation("io.github.libxposed:service:102.0.0")
    } else {
        implementation("com.zeaolv.astop:core-sdk:$coreVersion")
    }
    compileOnly("io.github.libxposed:api:102.0.0")

    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}
