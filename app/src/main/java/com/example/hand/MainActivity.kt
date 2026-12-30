package com.example.hand

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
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
    private lateinit var view: PreviewView
    private lateinit var recognizer: GestureRecognizer
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var readyAt = 0L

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
        readyAt = SystemClock.uptimeMillis() + 3000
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
                val result = recognizer.recognize(BitmapImageBuilder(image).build())
                val top = result.gestures().firstOrNull()?.firstOrNull()
                if (top != null && top.categoryName() == "Victory" && top.score() > 0.6f
                    && SystemClock.uptimeMillis() > readyAt) {
                    readyAt = Long.MAX_VALUE
                    runOnUiThread { openSite() }
                }
            }
            future.get().bindToLifecycle(
                this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun openSite() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(site))
        try {
            startActivity(Intent(intent).setPackage("com.android.chrome"))
        } catch (e: Exception) {
            startActivity(intent)
        }
    }
}
