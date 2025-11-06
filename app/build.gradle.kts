plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.example.talk_adventure"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.talk_adventure"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters.add("armeabi-v7a")
            abiFilters.add("arm64-v8a")
        }
    }
    sourceSets {
        named("main") {
            jniLibs.srcDirs("libs")
        }
    }
    buildFeatures{
        viewBinding = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
        kotlinCompilerVersion = "1.9.24"
    }
}

dependencies {
    //Gson 提供的各种 JSON 解析功能
    implementation("com.google.code.gson:gson:2.8.8")
    //bottom 弹出框
    implementation ("com.sothree.slidinguppanel:library:3.4.0")
    //文生图配置
    implementation("com.google.guava:guava:31.0.1-jre")
    //豆包chat
    implementation("commons-codec:commons-codec:1.16.0")
//网络请求okp3
    implementation("com.squareup.okhttp3:okhttp:4.10.0")
    //图片圆角化
    implementation("de.hdodenhof:circleimageview:3.0.1")
    //google手写识别
    implementation ("com.google.auto.value:auto-value-annotations:1.6.5")
    annotationProcessor ("com.google.auto.value:auto-value:1.6.3")

    implementation ("androidx.multidex:multidex:2.0.1")
    implementation ("com.google.guava:guava:28.0-android")
    implementation ("com.google.mlkit:digital-ink-recognition:18.1.0")
    //科大讯飞语音识别
    implementation(files("libs\\Msc.jar"))
    //lottie库
    implementation ("com.airbnb.android:lottie:6.6.0")
    //3D模型
    implementation ("io.github.sceneview:sceneview:2.2.1")
    //Glide库加载图片和视频
    implementation("com.github.bumptech.glide:glide:4.13.2")
    //图片圆角化
    implementation("de.hdodenhof:circleimageview:3.0.1")
    //compose
    implementation ("androidx.compose.ui:ui:1.6.7")
    implementation ("androidx.compose.foundation:foundation:1.6.7")
    implementation ("androidx.activity:activity-compose:1.9.0")
    implementation ("androidx.compose.material:material:1.6.7")
    implementation ("androidx.compose.ui:ui-tooling-preview:1.6.7")
    implementation ("androidx.navigation:navigation-compose:2.7.7")
    // ARSceneview
    implementation ("io.github.sceneview:arsceneview:2.2.1")
    //单词识别
    //将模型与您的应用捆绑在一起
    implementation ("com.google.mlkit:text-recognition:16.0.1")
    implementation(libs.androidx.material3.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}