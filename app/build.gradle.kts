plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.ideabridge.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ideabridge.app"
        minSdk = 24
        // Google Play يشترط استهداف Android 16 (API 36) للتطبيقات الجديدة وتحديثاتها (منذ 31 أغسطس 2026)
        targetSdk = 36
        // رقم الإصدار يزيد مع كل تشغيل على GitHub ليقبله الهاتف تحديثًا فوق السابق
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.6.0"
        resourceConfigurations += listOf("ar")
        // معرّفات AdMob تأتي من متغيرات بيئة (GitHub Variables) في بناء الإصدار.
        // بدونها يُستعمل معرّفا الاختبار العامان من Google، فلا تُحتسب نقرات حقيقية أثناء التطوير.
        manifestPlaceholders["admobAppId"] = System.getenv("ADMOB_APP_ID") ?: "ca-app-pub-3940256099942544~3347511713"
        buildConfigField(
            "String", "ADMOB_BANNER_ID",
            "\"" + (System.getenv("ADMOB_BANNER_ID") ?: "ca-app-pub-3940256099942544/6300978111") + "\""
        )
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // التوقيع يُقرأ من متغيرات بيئة يضعها سير عمل الإصدار من GitHub Secrets فقط.
    // لا مفاتيح ولا كلمات مرور في المستودع، وبدون هذه المتغيرات يُبنى الإصدار غير موقّع كما كان.
    val releaseKeystore = System.getenv("IDEABRIDGE_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    if (releaseKeystore != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("IDEABRIDGE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("IDEABRIDGE_KEY_ALIAS")
                keyPassword = System.getenv("IDEABRIDGE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // نسخة الاختبار تُوقَّع بمفتاحك نفسه حين يتوفر، فتتحدّث فوق نسخة الإصدار وفوق نفسها دون حذف البيانات
        debug {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
        }
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

// لا يُبنى إصدار موقّع بمعرّفات الاختبار بالخطأ (الفحص على مهام الإصدار فقط، فلا يمنع بناء الاختبار)
gradle.taskGraph.whenReady {
    val buildsRelease = allTasks.any { it.path.startsWith(":app:") && it.name.contains("Release") }
    val signed = !System.getenv("IDEABRIDGE_KEYSTORE_FILE").isNullOrBlank()
    if (buildsRelease && signed && (System.getenv("ADMOB_APP_ID").isNullOrBlank() || System.getenv("ADMOB_BANNER_ID").isNullOrBlank())) {
        throw GradleException("ADMOB_APP_ID and ADMOB_BANNER_ID must be set for a signed release build (see docs/ADS.md)")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    // إعلانات AdMob (بانر) ومعها منصة موافقة المستخدم UMP كاعتمادية تابعة
    implementation("com.google.android.gms:play-services-ads:24.3.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
