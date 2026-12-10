plugins { alias(libs.plugins.android.library) }

java { toolchain { languageVersion = Versions.JAVA } }

android {
    namespace = "master.flame.danmaku"
    compileSdk = Versions.COMPILE_SDK
    compileSdkMinor = Versions.COMPILE_SDK_MINOR
    buildToolsVersion = Versions.BUILD_TOOLS

    defaultConfig { minSdk = Versions.MIN_SDK }

    buildTypes {
        named("release") { isMinifyEnabled = false }
        register("staging") { initWith(getByName("release")) }
    }

    // DFM 大量使用反射与 JNI，保留类名避免 R8 裁剪出问题
    sourceSets {
        getByName("main") { java.srcDirs("src/main/java") }
    }
}

dependencies { implementation(libs.androidx.annotation) }
