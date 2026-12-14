import org.gradle.api.tasks.Exec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val pythonVersion: String =
    providers.gradleProperty("mobilestudio.pythonVersion").getOrElse("3.14")

android {
    namespace = "com.mobilestudio"
    compileSdk = 35

    providers.gradleProperty("mobilestudio.ndkVersion").orNull?.let {
        ndkVersion = it
    }

    defaultConfig {
        applicationId = "com.mobilestudio"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0-alpha.1"

        buildConfigField(
            "String",
            "PYTHON_VERSION",
            "\"$pythonVersion\""
        )

        ndk {
            abiFilters += listOf(
                "armeabi-v7a",
                "arm64-v8a",
                "x86",
                "x86_64"
            )
        }

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += "-DPYTHON_VERSION=$pythonVersion"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

val editorDir = rootProject.layout.projectDirectory.dir("editor-web")

val buildEditor by tasks.registering(Exec::class) {
    workingDir = editorDir.asFile
    commandLine(
        "sh",
        "-c",
        "npm install --no-audit --no-fund && npm run build"
    )

    inputs.dir(editorDir.dir("src"))
    inputs.file(editorDir.file("package.json"))
    inputs.file(editorDir.file("index.html"))
    inputs.file(editorDir.file("build.mjs"))

    outputs.dir(
        layout.projectDirectory.dir("src/main/assets/editor")
    )

    onlyIf {
        !project.hasProperty("skipEditorBuild")
    }
}

tasks.named("preBuild") {
    dependsOn(buildEditor)
}

afterEvaluate {
    tasks.matching {
        it.name.startsWith("merge") &&
            it.name.endsWith("JniLibFolders")
    }.configureEach {
        dependsOn(
            tasks.matching {
                it.name.startsWith("buildCMake")
            }
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.webkit:webkit:1.12.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
