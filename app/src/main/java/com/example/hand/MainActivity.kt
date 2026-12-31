package com.example.hand

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val site = "https://www.google.com"   // آدرس سایت شما
    private val apps = mapOf(
        "Victory" to ("سایت" to site),
        "Pointing_Up" to ("یوتیوب" to "https://www.youtube.com"),
        "Thumb_Down" to ("تلگرام" to "tg://resolve"),
        "ILoveYou" to ("نقشه" to "geo:0,0")
    )

    private lateinit var view: PreviewView
    private lateinit var recognizer: GestureRecognizer
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var readyAt = 0L
    private var last = ""
    private var count = 0
    private var pending: String? = null
    private var volumeAt = 0L

    private val askCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startCamera() else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = PreviewView(this)
        setContentView(view)
        val options = GestureRecognizer.GestureRecognizerOptions.builder()
            .setBaseOptions(BaseOptions.builder()
                .setModelAssetPath("gesture_recognizer.task").build())
            .build()
        recognizer = GestureRecognizer.createFromOptions(this, options)
        askCamera.launch(Manifest.permission.CAMERA)
    }

    override fun onResume() {
        super.onResume()
        readyAt = SystemClock.uptimeMillis() + 2000
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(view.surfaceProvider)
            val analysis = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(worker) { frame ->
                val turn = Matrix().apply {
                    postRotate(frame.imageInfo.rotationDegrees.toFloat())
                }
                val raw = frame.toBitmap()
                val image = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, turn, true)
                frame.close()
                handle(image)
            }
            future.get().bindToLifecycle(
                this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun handle(image: Bitmap) {
        val result = recognizer.recognize(BitmapImageBuilder(image).build())
        val top = result.gestures().firstOrNull()?.firstOrNull()
        val name = if (top != null && top.score() > 0.6f) top.categoryName() else ""
        count = if (name == last) count + 1 else 1
        last = name
        val now = SystemClock.uptimeMillis()
        if (now < readyAt || count < 4) return

        if (name == "Open_Palm") {
            val hand = result.landmarks().firstOrNull() ?: return
            val dx = (hand[9].x() - hand[0].x()) * image.width
            val dy = (hand[9].y() - hand[0].y()) * image.height
            val angle = Math.toDegrees(kotlin.math.atan2(dx.toDouble(), -dy.toDouble()))
            if (kotlin.math.abs(angle) > 30) {
                if (now - volumeAt > 700) {
                    volumeAt = now
                    val way = if (angle < 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                    getSystemService(AudioManager::class.java).adjustStreamVolume(
                        AudioManager.STREAM_MUSIC, way, AudioManager.FLAG_SHOW_UI)
                }
            } else if (pending != null && kotlin.math.abs(angle) < 15) {
                pending = null
                show("لغو شد")
            }
            return
        }

        if (count != 4) return
        val choice = apps[name]
        if (choice != null) {
            pending = name
            show("${choice.first}: برای تأیید 👍")
        } else if (name == "Thumb_Up") {
            val target = apps[pending]?.second ?: return
            pending = null
            readyAt = now + 3000
            runOnUiThread { open(target) }
        }
    }

    private fun show(text: String) = runOnUiThread {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun open(address: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
        } catch (e: Exception) {
            show("برنامه پیدا نشد")
        }
    }
}
