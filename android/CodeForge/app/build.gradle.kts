plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.codeforge.codeforge"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.codeforge.codeforge"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
    }
    testCoverage {
        jacocoVersion = "0.8.14"
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.navigation:navigation-fragment-ktx:2.9.0")
    implementation("androidx.navigation:navigation-ui-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.paging:paging-runtime-ktx:3.3.6")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil:2.7.0")
    implementation("org.msgpack:msgpack-core:0.9.9")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.camera:camera-video:1.4.2")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    testImplementation(libs.junit)
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-contrib:3.7.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}

val detektCli by configurations.creating
val jacocoCli by configurations.creating
dependencies {
    detektCli("io.gitlab.arturbosch.detekt:detekt-cli:1.23.8")
    jacocoCli("org.jacoco:org.jacoco.cli:0.8.14:nodeps")
}

tasks.register<JavaExec>("detekt") {
    group = "verification"
    description = "Analyze every handwritten Kotlin source with Detekt defaults."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    args("--input", "src", "--build-upon-default-config", "--language-version", "2.2",
        "--report", "html:build/reports/detekt/detekt.html", "--report", "xml:build/reports/detekt/detekt.xml")
}

tasks.named("check") { dependsOn("detekt") }

tasks.register<JavaExec>("combinedCoverage") {
    group = "verification"
    description = "Combine existing JVM and device coverage without excluding application classes."
    classpath = jacocoCli
    mainClass.set("org.jacoco.cli.internal.Main")
    val reportDirectory = layout.buildDirectory.dir("reports/coverage/combined")
    doFirst { reportDirectory.get().asFile.mkdirs() }
    args("report")
    args(fileTree("build/outputs/unit_test_code_coverage") { include("**/*.exec") }.files.map { it.absolutePath })
    args(fileTree("build/verification") { include("*-coverage.ec") }.files.map { it.absolutePath })
    args("--classfiles", "build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes",
        "--classfiles", "build/intermediates/javac/debug/compileDebugJavaWithJavac/classes",
        "--sourcefiles", "src/main/java", "--html", "build/reports/coverage/combined",
        "--xml", "build/reports/coverage/combined/report.xml")
}
