package vn.posecamera.nativeapp
import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker

class PoseEngine(context: Context): AutoCloseable {
    private val model = PoseLandmarker.createFromOptions(context, PoseLandmarker.PoseLandmarkerOptions.builder()
        .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
        .setRunningMode(RunningMode.IMAGE).setNumPoses(1).setMinPoseDetectionConfidence(.55f)
        .setMinPosePresenceConfidence(.55f).build())
    fun detect(bitmap: Bitmap): List<Joint> {
        val mp = BitmapImageBuilder(bitmap).build()
        try { return model.detect(mp).landmarks().firstOrNull()?.map { Joint(it.x(),it.y(),it.visibility().orElse(0f)) } ?: emptyList() }
        finally { mp.close() }
    }
    override fun close() { model.close() }
}
