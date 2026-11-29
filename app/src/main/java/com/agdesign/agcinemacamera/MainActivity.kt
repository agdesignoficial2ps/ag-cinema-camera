package com.agdesign.agcinemacamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.PendingRecording
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var recordButton: Button
    private lateinit var statusText: TextView
    private lateinit var recordingFrame: View
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var isRecording = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasPermissions()) startCamera()
            else statusText.text = "Permissões de câmera e áudio necessárias"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        if (hasPermissions()) startCamera()
        else permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun hasPermissions(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun buildInterface() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        recordingFrame = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(5), Color.RED)
            }
            visibility = View.GONE
        }
        root.addView(recordingFrame, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(0x99000000.toInt())
        }
        val brand = TextView(this).apply {
            text = "AG  /  CINEMA CAMERA"
            setTextColor(Color.WHITE)
            textSize = 15f
        }
        statusText = TextView(this).apply {
            text = "INICIALIZANDO CÂMERA"
            setTextColor(Color.LTGRAY)
            textSize = 11f
            gravity = Gravity.END
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(40), 1f))
        top.addView(statusText, LinearLayout.LayoutParams(0, dp(40), 1f))
        root.addView(top, FrameLayout.LayoutParams(-1, dp(64), Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(16))
            setBackgroundColor(0x99000000.toInt())
        }
        val info = TextView(this).apply {
            text = "MODO VÍDEO  •  QUALIDADE MÁXIMA DISPONÍVEL"
            setTextColor(Color.WHITE)
            textSize = 11f
            gravity = Gravity.CENTER
        }
        recordButton = Button(this).apply {
            text = "●  INICIAR GRAVAÇÃO"
            setOnClickListener { toggleRecording() }
        }
        bottom.addView(info, LinearLayout.LayoutParams(-1, dp(28)))
        bottom.addView(recordButton, LinearLayout.LayoutParams(dp(250), dp(54)))
        root.addView(bottom, FrameLayout.LayoutParams(-1, dp(112), Gravity.BOTTOM))
        setContentView(root)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.fromOrderedList(listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD))
                )
                .build()
            val capture = VideoCapture.withOutput(recorder)
            videoCapture = capture
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                statusText.text = "CÂMERA PRONTA  •  AUTO"
            } catch (e: Exception) {
                statusText.text = "ERRO AO ABRIR CÂMERA"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun toggleRecording() {
        if (isRecording) {
            activeRecording?.stop()
            return
        }
        val capture = videoCapture ?: run {
            statusText.text = "CÂMERA NÃO ESTÁ PRONTA"
            return
        }
        val name = "AGC_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AG Cinema Camera")
        }
        val output = MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        var pending: PendingRecording = capture.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) pending = pending.withAudioEnabled()

        activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    isRecording = true
                    recordingFrame.visibility = View.VISIBLE
                    recordButton.text = "■  PARAR GRAVAÇÃO"
                    statusText.text = "● REC"
                }
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    recordingFrame.visibility = View.GONE
                    recordButton.text = "●  INICIAR GRAVAÇÃO"
                    statusText.text = if (event.hasError()) "FALHA AO SALVAR VÍDEO" else "VÍDEO SALVO"
                    activeRecording = null
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
