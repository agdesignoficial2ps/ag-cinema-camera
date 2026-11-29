package com.agdesign.agcinemacamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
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
    private lateinit var isoLabel: TextView
    private lateinit var shutterLabel: TextView
    private lateinit var focusLabel: TextView
    private var focusProgress = 0
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var camera: Camera? = null
    private var isRecording = false
    private var manualExposure = false
    private var isoValue = 400
    private var shutterIndex = 3
    private val shutterDenominators = intArrayOf(24, 30, 60, 100, 125, 250, 500, 1000, 2000)
    private val isoValues = intArrayOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasPermissions()) startCamera() else statusText.text = "Permissões de câmera e áudio necessárias"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        if (hasPermissions()) startCamera()
        else permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun hasPermissions() =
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
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(0xCC080A0D.toInt())
        }
        top.addView(TextView(this).apply {
            text = "AG  /  CINEMA CAMERA  •  PRO"
            setTextColor(Color.WHITE); textSize = 15f
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        statusText = TextView(this).apply {
            text = "INICIALIZANDO CÂMERA"; setTextColor(0xFFB7C5D3.toInt())
            textSize = 11f; gravity = Gravity.END
        }
        top.addView(statusText, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(top, FrameLayout.LayoutParams(-1, dp(58), Gravity.TOP))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0xE610141B.toInt())
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val isoCol = controlColumn("ISO")
        isoLabel = valueLabel("ISO 400")
        isoCol.addView(isoLabel)
        isoCol.addView(SeekBar(this).apply {
            max = isoValues.lastIndex
            progress = isoValues.indexOf(400)
            setOnSeekBarChangeListener(seek { p ->
                isoValue = isoValues[p]; isoLabel.text = "ISO " + isoValue; applyExposure()
            })
        })
        row.addView(isoCol, LinearLayout.LayoutParams(0, -2, 1f))

        val shutterCol = controlColumn("SHUTTER")
        shutterLabel = valueLabel("1/100")
        shutterCol.addView(shutterLabel)
        shutterCol.addView(SeekBar(this).apply {
            max = shutterDenominators.lastIndex
            progress = shutterIndex
            setOnSeekBarChangeListener(seek { p ->
                shutterIndex = p
                shutterLabel.text = "1/" + shutterDenominators[p]
                applyExposure()
            })
        })
        row.addView(shutterCol, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(row)

        val focusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val focusCol = controlColumn("FOCO MANUAL / AUTO")
        focusLabel = valueLabel("FOCO AUTO")
        focusCol.addView(focusLabel)
        focusCol.addView(SeekBar(this).apply {
            max = 100
            progress = 0
            setOnSeekBarChangeListener(seek { p ->
                focusProgress = p
                focusLabel.text = if (p == 0) "FOCO AUTO" else "FOCO MANUAL  •  $p%"
                applyFocus()
            })
        })
        focusRow.addView(focusCol, LinearLayout.LayoutParams(-1, -2, 1f))
        panel.addView(focusRow)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val wb = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("WB AUTO", "DAYLIGHT", "CLOUDY", "TUNGSTEN", "FLUORESCENT"))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    applyWhiteBalance(position)
                }
            }
        }
        actions.addView(wb, LinearLayout.LayoutParams(0, dp(46), 1f))
        val auto = Button(this).apply {
            text = "AUTO EXP"
            setOnClickListener {
                manualExposure = !manualExposure
                text = if (manualExposure) "MANUAL" else "AUTO EXP"
                applyExposure()
            }
        }
        actions.addView(auto)
        recordButton = Button(this).apply { text = "● REC"; setOnClickListener { toggleRecording() } }
        actions.addView(recordButton)
        panel.addView(actions)
        root.addView(panel, FrameLayout.LayoutParams(-1, dp(210), Gravity.BOTTOM))
        setContentView(root)
    }

    private fun controlColumn(title: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(6), 0)
        addView(TextView(this@MainActivity).apply { text = title; setTextColor(0xFF8FA4B8.toInt()); textSize = 10f })
    }
    private fun valueLabel(value: String) = TextView(this).apply {
        text = value; setTextColor(Color.WHITE); textSize = 14f; setPadding(0, dp(3), 0, dp(2))
    }
    private fun seek(action: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser) action(value) }
        override fun onStartTrackingTouch(bar: SeekBar?) {}
        override fun onStopTrackingTouch(bar: SeekBar?) {}
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val recorder = Recorder.Builder().setQualitySelector(
                QualitySelector.fromOrderedList(listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD))
            ).build()
            val capture = VideoCapture.withOutput(recorder)
            videoCapture = capture
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                statusText.text = "CÂMERA PRONTA  •  PRO"
                applyExposure()
            } catch (_: Exception) { statusText.text = "ERRO AO ABRIR CÂMERA" }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun applyExposure() {
        val active = camera ?: return
        try {
            val options = CaptureRequestOptions.Builder()
            if (manualExposure) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, isoValue)
                options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, 1_000_000_000L / shutterDenominators[shutterIndex])
            } else {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options.build())
        } catch (_: Exception) { statusText.text = "EXPOSIÇÃO MANUAL INDISPONÍVEL" }
    }

    private fun applyFocus() {
        val active = camera ?: return
        try {
            val cameraInfo = Camera2CameraInfo.from(active.cameraInfo)
            val minFocusDistance = cameraInfo.getCameraCharacteristic(
                CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE
            ) ?: run {
                focusLabel.text = "FOCO MANUAL NÃO SUPORTADO"
                return
            }
            val options = CaptureRequestOptions.Builder()
            if (focusProgress == 0) {
                options.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                )
            } else {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                options.setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    minFocusDistance * (focusProgress / 100f)
                )
            }
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options.build())
        } catch (_: Exception) {
            focusLabel.text = "FOCO MANUAL INDISPONÍVEL"
        }
    }

    private fun applyWhiteBalance(position: Int) {
        val active = camera ?: return
        val modes = intArrayOf(
            CaptureRequest.CONTROL_AWB_MODE_AUTO,
            CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT,
            CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
            CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT,
            CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
        )
        try {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, modes[position.coerceIn(0, modes.lastIndex)])
                .build()
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options)
        } catch (_: Exception) { statusText.text = "WB MANUAL INDISPONÍVEL" }
    }

    private fun toggleRecording() {
        if (isRecording) { activeRecording?.stop(); return }
        val capture = videoCapture ?: run { statusText.text = "CÂMERA NÃO ESTÁ PRONTA"; return }
        val name = "AGC_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AG Cinema Camera")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        var pending: PendingRecording = capture.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    isRecording = true; recordingFrame.visibility = View.VISIBLE
                    recordButton.text = "■ STOP"; statusText.text = "● REC"
                }
                is VideoRecordEvent.Finalize -> {
                    isRecording = false; recordingFrame.visibility = View.GONE
                    recordButton.text = "● REC"
                    statusText.text = if (event.hasError()) "ERRO AO SALVAR" else "VÍDEO SALVO"
                    activeRecording = null
                }
            }
        }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}