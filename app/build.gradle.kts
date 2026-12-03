import java.io.File
import java.net.URI
import java.util.zip.ZipFile
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "vn.posecamera.nativeapp"
    compileSdk = 35
    defaultConfig { applicationId = "vn.posecamera.nativeapp"; minSdk = 29; targetSdk = 34; versionCode = 200; versionName = "2.0.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "task" }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/poseAssets"))
}
val modelFile = layout.buildDirectory.file("generated/poseAssets/pose_landmarker_lite.task")
val preparePoseModel by tasks.registering {
    outputs.file(modelFile)
    doLast {
        val dest = modelFile.get().asFile
        dest.parentFile.mkdirs()
        val supplied = rootProject.file("model/pose_landmarker_lite.task")
        val temp: File = File(dest.parentFile, "model.part")
        try {
            if (supplied.exists()) supplied.copyTo(temp, overwrite = true) else {
                val connection = URI("https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task").toURL().openConnection()
                connection.connectTimeout = 30000; connection.readTimeout = 90000
                connection.getInputStream().use { src -> temp.outputStream().use { output -> src.copyTo(output) } }
            }
            check(temp.length() in 4_000_000L..10_000_000L) { "Invalid Lite model size" }
            ZipFile(temp).use { zip -> check(zip.size() > 0) }
            temp.copyTo(dest, overwrite = true)
        } finally { temp.delete() }
    }
}
tasks.named("preBuild") { dependsOn(preparePoseModel) }
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mediapipe:tasks-vision:0.10.21")
    testImplementation("junit:junit:4.13.2")
}
