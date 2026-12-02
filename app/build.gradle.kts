plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.cownow.rsmod"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.cownow.rsmod"
        minSdk = 28
        targetSdk = 37
        versionCode = 12
        versionName = "1.10.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // LSPosed 只能安装签名过的 APK；这里沿用本机 debug keystore，避免产出 unsigned 包
            signingConfig = signingConfigs.getByName("debug")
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
    testOptions {
        unitTests {
            // Robolectric 需要真实资源才能 inflate 设置页
            isIncludeAndroidResources = true
        }
    }
}

// Robolectric 的 ASM 读不了 JDK 25 的字节码（major 69），单测固定跑在 JDK 17 上
tasks.withType<Test>().configureEach {
    javaLauncher.set(
        javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(17))
        }
    )
}

dependencies {
    // Xposed / LSPosed 编译期 API：运行时由框架提供，不打包进 APK
    compileOnly("de.robv.android.xposed:api:82")

    implementation(libs.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
