package com.agdesign.agcinemacamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Build
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.TextPaint
import android.graphics.Bitmap
import android.util.Size
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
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
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.io.File
import java.io.ByteArrayInputStream

/** CameraX controls only: no fake ISO, shutter, codec, LUT or scopes controls. */
class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var recordButton: TextView
    private lateinit var statusText: TextView
    private lateinit var qualityButton: TextView
    private lateinit var lensButton: TextView
    private lateinit var torchButton: TextView
    private lateinit var zoomLabel: TextView
    private lateinit var exposureLabel: TextView
    private lateinit var recordingFrame: View
    private lateinit var isoLabel: TextView
    private lateinit var shutterButton: TextView
    private lateinit var whiteBalanceButton: TextView
    private lateinit var autoExposureButton: TextView
    private lateinit var orientationButton: TextView
    private lateinit var guideButton: TextView
    private lateinit var histogramButton: TextView
    private lateinit var timecodeButton: TextView
    private lateinit var metadataButton: TextView
    private lateinit var presetButton: TextView
    private lateinit var galleryButton: TextView
    private lateinit var hudTopText: TextView
    private lateinit var hudBottomText: TextView
    private lateinit var hudTimerText: TextView
    private lateinit var guideOverlay: FrameGuideOverlay
    private lateinit var histogramOverlay: HistogramOverlay
    private lateinit var processedPreview: ImageView
    private lateinit var lutButton: TextView
    private lateinit var assistButton: TextView
    private var lutEnabled = false
    private var activeLut: Lut3D? = null
    private var assistMode = 0

    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var isRecording = false
    private var useFrontCamera = false
    private var torchEnabled = false
    private var selectedQuality = Quality.FHD
    private var exposureMin = 0
    private var exposureMax = 0
    private var isoMin = 0
    private var isoMax = 0
    private var exposureTimeMinNs = 0L
    private var exposureTimeMaxNs = 0L
    private var manualExposureEnabled = false
    private var selectedIso = 200
    private var selectedExposureTimeNs = 16_666_667L
    private var selectedWhiteBalance = CaptureRequest.CONTROL_AWB_MODE_AUTO
    private var guideMode = 0 // 0 off, 1 thirds, 2 center, 3 safe area
    private var histogramEnabled = false
    private var timecodeEnabled = true
    private var sceneName = "01"
    private var shotName = "A"
    private var takeNumber = "01"
    private var takeNotes = ""
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasPermissions()) startCamera()
            else statusText.text = "PERMISSÃO DE CÂMERA/ÁUDIO NEGADA"
        }

    private val lutPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Não foi possível ler o arquivo.")
                    val parsed = Lut3D.parse(ByteArrayInputStream(bytes))
                    File(filesDir, "ag_active_lut.cube").writeBytes(bytes)
                    activeLut = parsed
                    lutEnabled = true
                    lutButton.text = "LUT 3D  •  ON"
                    Toast.makeText(this, "LUT 3D carregada.", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    lutEnabled = false
                    activeLut = null
                    Toast.makeText(this, e.message ?: "Arquivo LUT inválido.", Toast.LENGTH_LONG).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySavedOrientation()
        buildInterface()
        runCatching {
            val savedLut = File(filesDir, "ag_active_lut.cube")
            if (savedLut.exists()) {
                activeLut = savedLut.inputStream().use { Lut3D.parse(it) }
                lutButton.text = "LUT 3D  •  OFF"
            }
        }
        if (hasPermissions()) startCamera()
        else permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun hasPermissions(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun buildInterface() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        )

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        processedPreview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
        }
        root.addView(processedPreview, FrameLayout.LayoutParams(-1, -1))

        recordingFrame = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.RED)
            }
            visibility = View.GONE
            isClickable = false
        }
        root.addView(recordingFrame, FrameLayout.LayoutParams(-1, -1))

        guideOverlay = FrameGuideOverlay(this).apply { setMode(guideMode) }
        root.addView(guideOverlay, FrameLayout.LayoutParams(-1, -1))
        histogramOverlay = HistogramOverlay(this).apply { visibility = View.GONE }
        root.addView(histogramOverlay, FrameLayout.LayoutParams(dp(190), dp(92), Gravity.BOTTOM or Gravity.START).apply {
            setMargins(dp(12), 0, 0, dp(60))
        })

        // HUD integrado às próprias bordas: os campos são links de toque e não cobrem o preview.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(3), dp(7), dp(3))
            background = panelBackground(0xE6101318.toInt(), 0)
        }
        val brand = makeText("AG", 10f, Color.WHITE).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        hudTopText = makeText("", 8f, Color.WHITE).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), 0, dp(5), 0)
            typeface = android.graphics.Typeface.MONOSPACE
            isSingleLine = true
            movementMethod = LinkMovementMethod.getInstance()
            highlightColor = Color.TRANSPARENT
        }
        hudTimerText = makeText("00:00:00", 9f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(5), 0, dp(5), 0)
        }
        // Mantém referências dos controles existentes para atualização de estado e compatibilidade.
        statusText = makeText("CONECTANDO...", 8f, Color.LTGRAY)
        qualityButton = makeButton("FHD") { showQualityPicker() }
        lensButton = makeButton("TRASEIRA") { switchLens() }
        torchButton = makeButton("FLASH OFF") { toggleTorch() }
        val settingsButton = makeButton("AJUSTES") { openQuickSettings() }

        top.addView(brand, LinearLayout.LayoutParams(dp(28), -1))
        top.addView(hudTopText, LinearLayout.LayoutParams(0, -1, 1f))
        top.addView(hudTimerText, LinearLayout.LayoutParams(dp(58), -1))
        root.addView(top, FrameLayout.LayoutParams(-1, dp(38), Gravity.TOP))

        // A borda inferior concentra os ajustes rápidos; REC permanece sempre acessível.
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = panelBackground(0xE6101318.toInt(), 0)
        }
        hudBottomText = makeText("", 8f, Color.WHITE).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), 0, dp(5), 0)
            typeface = android.graphics.Typeface.MONOSPACE
            isSingleLine = true
            movementMethod = LinkMovementMethod.getInstance()
            highlightColor = Color.TRANSPARENT
        }
        recordButton = makeButton("● REC") { toggleRecording() }.apply {
            setTextColor(Color.WHITE)
            background = panelBackground(0xFFD62828.toInt(), dp(7))
        }
        bottom.addView(hudBottomText, LinearLayout.LayoutParams(0, -1, 1f))
        bottom.addView(recordButton, LinearLayout.LayoutParams(dp(66), dp(34)).apply {
            setMargins(dp(5), 0, 0, 0)
        })
        root.addView(bottom, FrameLayout.LayoutParams(-1, dp(42), Gravity.BOTTOM))

        // Ajustes ficam recolhidos por padrão e só ocupam espaço quando solicitados.
        settingsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = panelBackground(0xE6101318.toInt(), dp(10))
            visibility = View.GONE
        }

        zoomLabel = makeText("ZOOM  1.0x", 10f, Color.WHITE)
        settingsPanel.addView(zoomLabel)
        val zoom = SeekBar(this).apply {
            max = 100
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) setZoom(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        settingsPanel.addView(zoom, LinearLayout.LayoutParams(-1, dp(28)))

        exposureLabel = makeText("EXPOSIÇÃO  0 EV", 10f, Color.WHITE)
        settingsPanel.addView(exposureLabel)
        val exposure = SeekBar(this).apply {
            max = 24
            progress = 12
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) setExposure(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        settingsPanel.addView(exposure, LinearLayout.LayoutParams(-1, dp(28)))

        // Controles manuais Camera2: só são ativados quando o sensor declara suporte.
        isoLabel = makeText("ISO 200  •  AUTOMÁTICO", 10f, Color.WHITE)
        settingsPanel.addView(isoLabel)
        val iso = SeekBar(this).apply {
            max = 100
            progress = 35
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        if (!manualExposureEnabled) manualExposureEnabled = true
                        val min = isoMin.takeIf { it > 0 } ?: 100
                        val maxValue = isoMax.takeIf { it > min } ?: 1600
                        selectedIso = (min + (maxValue - min) * progress / 100f).toInt()
                        applyCameraControls()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        settingsPanel.addView(iso, LinearLayout.LayoutParams(-1, dp(26)))

        shutterButton = makeButton("OBTURADOR  1/60") { cycleShutter() }
        settingsPanel.addView(shutterButton, LinearLayout.LayoutParams(-1, dp(30)).apply {
            topMargin = dp(4)
        })
        whiteBalanceButton = makeButton("WB  AUTOMÁTICO") { showWhiteBalancePicker() }
        settingsPanel.addView(whiteBalanceButton, LinearLayout.LayoutParams(-1, dp(30)).apply {
            topMargin = dp(4)
        })
        orientationButton = makeButton("ORIENTAÇÃO  •  AUTOMÁTICA") { cycleOrientationMode() }
        settingsPanel.addView(orientationButton, LinearLayout.LayoutParams(-1, dp(30)).apply {
            topMargin = dp(4)
        })
        updateOrientationLabel()

        guideButton = makeButton("GUIAS  •  DESLIGADAS") { cycleGuideMode() }
        settingsPanel.addView(guideButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        histogramButton = makeButton("HISTOGRAMA  •  OFF") { toggleHistogram() }
        settingsPanel.addView(histogramButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        timecodeButton = makeButton("TIMECODE  •  ON") { toggleTimecode() }
        settingsPanel.addView(timecodeButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        metadataButton = makeButton("METADADOS DO TAKE") { showTakeMetadataDialog() }
        settingsPanel.addView(metadataButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        presetButton = makeButton("PRESETS  •  SALVAR / ABRIR") { showPresetDialog() }
        settingsPanel.addView(presetButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        galleryButton = makeButton("GALERIA DE GRAVAÇÕES") { showRecordingGallery() }
        settingsPanel.addView(galleryButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        lutButton = makeButton("LUT 3D  •  IMPORTAR") {
            android.app.AlertDialog.Builder(this)
                .setTitle("LUT 3D")
                .setItems(arrayOf("Importar arquivo .CUBE", if (lutEnabled) "Desativar LUT" else "Ativar LUT")) { _, which ->
                    if (which == 0) lutPicker.launch(arrayOf("*/*"))
                    else {
                        lutEnabled = !lutEnabled && activeLut != null
                        lutButton.text = if (lutEnabled) "LUT 3D  •  ON" else "LUT 3D  •  OFF"
                    }
                }.show()
        }
        settingsPanel.addView(lutButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })
        assistButton = makeButton("ASSISTÊNCIA  •  OFF") { cycleAssistMode() }
        settingsPanel.addView(assistButton, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(4) })

        autoExposureButton = makeButton("VOLTAR AO AUTOMÁTICO") {
            manualExposureEnabled = false
            applyCameraControls()
        }
        settingsPanel.addView(autoExposureButton, LinearLayout.LayoutParams(-1, dp(30)).apply {
            topMargin = dp(4)
        })
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val settingsParams = if (portrait) {
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                setMargins(dp(10), 0, dp(10), dp(58))
            }
        } else {
            FrameLayout.LayoutParams(dp(250), -2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                setMargins(0, dp(40), dp(10), dp(54))
            }
        }
        root.addView(settingsPanel, settingsParams)

        previewView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) focusAt(event.x, event.y)
            true
        }
        setContentView(root)
    }

    private lateinit var settingsPanel: LinearLayout

    // 0 = automático, 1 = vertical, 2 = horizontal.
    private fun applySavedOrientation() {
        val mode = getSharedPreferences("camera_preferences", MODE_PRIVATE).getInt("orientation_mode", 0)
        requestedOrientation = when (mode) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun cycleOrientationMode() {
        val prefs = getSharedPreferences("camera_preferences", MODE_PRIVATE)
        val next = (prefs.getInt("orientation_mode", 0) + 1) % 3
        prefs.edit().putInt("orientation_mode", next).apply()
        applySavedOrientation()
        updateOrientationLabel()
        val message = when (next) {
            1 -> "Orientação vertical"
            2 -> "Orientação horizontal"
            else -> "Orientação automática"
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun updateOrientationLabel() {
        if (!::orientationButton.isInitialized) return
        val mode = getSharedPreferences("camera_preferences", MODE_PRIVATE).getInt("orientation_mode", 0)
        val label = when (mode) {
            1 -> "VERTICAL"
            2 -> "HORIZONTAL"
            else -> "AUTOMÁTICA"
        }
        orientationButton.text = "ORIENTAÇÃO  •  $label"
    }


    private fun makeText(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }

    private fun makeButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 9f
        setTextColor(0xFFF1F3F5.toInt())
        gravity = Gravity.CENTER
        includeFontPadding = false
        isSingleLine = true
        setPadding(dp(4), 0, dp(4), 0)
        background = panelBackground(0xD92A3038.toInt(), dp(7))
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun panelBackground(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            setStroke(dp(1), 0x334B5563)
        }

    private fun analyzeLuma(image: ImageProxy) {
        val bins = IntArray(64)
        try {
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val width = image.width
            val height = image.height
            val rowStep = (height / 48).coerceAtLeast(1)
            val colStep = (width / 64).coerceAtLeast(1)
            var samples = 0
            var y = 0
            while (y < height) {
                var x = 0
                while (x < width) {
                    val index = y * plane.rowStride + x * plane.pixelStride
                    if (index < buffer.limit()) {
                        val luma = buffer.get(index).toInt() and 0xFF
                        bins[(luma * 64 / 256).coerceIn(0, 63)]++
                        samples++
                    }
                    x += colStep
                }
                y += rowStep
            }
            if (samples > 0) runOnUiThread {
                if (::histogramOverlay.isInitialized && histogramEnabled) histogramOverlay.setHistogram(bins)
            }
            if (lutEnabled || assistMode != 0) {
                val bitmap = CinemaFrameProcessor.render(image, if (lutEnabled) activeLut else null, assistMode)
                runOnUiThread {
                    if (::processedPreview.isInitialized) {
                        processedPreview.setImageBitmap(bitmap)
                        processedPreview.visibility = View.VISIBLE
                    }
                }
            } else {
                runOnUiThread { if (::processedPreview.isInitialized) processedPreview.visibility = View.GONE }
            }
        } catch (_: Exception) {
            // Ignore occasional frames that cannot be processed.
        } finally {
            image.close()
        }
    }

    private fun cycleAssistMode() {
        assistMode = (assistMode + 1) % 4
        assistButton.text = when (assistMode) {
            1 -> "ZEBRA  •  ON"
            2 -> "FOCUS PEAKING  •  ON"
            3 -> "FALSE COLOR  •  ON"
            else -> "ASSISTÊNCIA  •  OFF"
        }
    }

    private fun cycleGuideMode() {
        guideMode = (guideMode + 1) % 4
        guideOverlay.setMode(guideMode)
        guideButton.text = when (guideMode) {
            1 -> "GUIAS  •  TERÇOS"
            2 -> "GUIAS  •  CENTRO"
            3 -> "GUIAS  •  ÁREA SEGURA"
            else -> "GUIAS  •  DESLIGADAS"
        }
    }

    private fun toggleHistogram() {
        histogramEnabled = !histogramEnabled
        histogramOverlay.visibility = if (histogramEnabled) View.VISIBLE else View.GONE
        histogramButton.text = if (histogramEnabled) "HISTOGRAMA  •  ON" else "HISTOGRAMA  •  OFF"
    }


    private fun toggleTimecode() {
        timecodeEnabled = !timecodeEnabled
        timecodeButton.text = if (timecodeEnabled) "TIMECODE  •  ON" else "TIMECODE  •  OFF"
        if (!isRecording) statusText.text = if (timecodeEnabled) "TIMECODE PRONTO" else "CÂMERA PRONTA"
    }

    private fun formatTimecode(durationNanos: Long): String {
        val totalFrames = (durationNanos.coerceAtLeast(0L) * 30L) / 1_000_000_000L
        val frames = totalFrames % 30L
        val totalSeconds = totalFrames / 30L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        return "%02d:%02d:%02d:%02d".format(Locale.US, hours, minutes, seconds, frames)
    }

    private fun showTakeMetadataDialog() {
        val prefs = getSharedPreferences("camera_preferences", MODE_PRIVATE)
        val scene = EditText(this).apply { hint = "Cena (ex.: 01)"; setText(prefs.getString("take_scene", sceneName)) }
        val shot = EditText(this).apply { hint = "Plano (ex.: A)"; setText(prefs.getString("take_shot", shotName)) }
        val take = EditText(this).apply { hint = "Take (ex.: 01)"; setText(prefs.getString("take_number", takeNumber)) }
        val notes = EditText(this).apply {
            hint = "Observações do take"
            minLines = 2
            setText(prefs.getString("take_notes", takeNotes))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(scene)
            addView(shot)
            addView(take)
            addView(notes)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Metadados da gravação")
            .setView(content)
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("SALVAR") { _, _ ->
                sceneName = scene.text.toString().trim().ifBlank { "01" }
                shotName = shot.text.toString().trim().ifBlank { "A" }
                takeNumber = take.text.toString().trim().ifBlank { "01" }
                takeNotes = notes.text.toString().trim()
                prefs.edit()
                    .putString("take_scene", sceneName)
                    .putString("take_shot", shotName)
                    .putString("take_number", takeNumber)
                    .putString("take_notes", takeNotes)
                    .apply()
                Toast.makeText(this, "Metadados do take salvos.", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showPresetDialog() {
        val prefs = getSharedPreferences("camera_preferences", MODE_PRIVATE)
        val names = prefs.getStringSet("preset_names", emptySet())?.toList()?.sorted() ?: emptyList()
        val options = listOf("＋  Salvar configuração atual") + names
        android.app.AlertDialog.Builder(this)
            .setTitle("Presets da câmera")
            .setItems(options.toTypedArray()) { _, which ->
                if (which == 0) saveCurrentPreset()
                else loadPreset(names[which - 1])
            }
            .setNegativeButton("FECHAR", null)
            .show()
    }

    private fun saveCurrentPreset() {
        val input = EditText(this).apply { hint = "Nome do preset" }
        android.app.AlertDialog.Builder(this)
            .setTitle("Salvar preset")
            .setView(input)
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("SALVAR") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) {
                    Toast.makeText(this, "Informe um nome para o preset.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val prefs = getSharedPreferences("camera_preferences", MODE_PRIVATE)
                val names = (prefs.getStringSet("preset_names", emptySet()) ?: emptySet()).toMutableSet()
                names.add(name)
                prefs.edit()
                    .putStringSet("preset_names", names)
                    .putString("preset_$name", "${qualityPresetKey(selectedQuality)}|${selectedWhiteBalance}")
                    .apply()
                Toast.makeText(this, "Preset '$name' salvo.", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun loadPreset(name: String) {
        val prefs = getSharedPreferences("camera_preferences", MODE_PRIVATE)
        val values = prefs.getString("preset_$name", null)?.split("|") ?: return
        try {
            selectedQuality = when (values[0]) {
                "UHD" -> Quality.UHD
                "FHD" -> Quality.FHD
                "HD" -> Quality.HD
                "SD" -> Quality.SD
                else -> Quality.FHD
            }
            selectedWhiteBalance = values.getOrNull(1)?.toIntOrNull() ?: CaptureRequest.CONTROL_AWB_MODE_AUTO
            qualityButton.text = qualityName(selectedQuality)
            whiteBalanceButton.text = "WB  PRESET"
            applyCameraControls()
            if (!isRecording) bindCamera()
            Toast.makeText(this, "Preset '$name' aplicado.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Não foi possível carregar este preset.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showRecordingGallery() {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATE_ADDED
        )
        val selection: String?
        val selectionArgs: Array<String>?
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = "${MediaStore.Video.Media.RELATIVE_PATH} = ?"
            selectionArgs = arrayOf("Movies/AG Cinema Camera/")
        } else {
            selection = null
            selectionArgs = null
        }
        val items = mutableListOf<Pair<String, android.net.Uri>>()
        try {
            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                while (cursor.moveToNext() && items.size < 100) {
                    val id = cursor.getLong(idColumn)
                    val name = cursor.getString(nameColumn) ?: "Vídeo"
                    val uri = android.content.ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    items.add(name to uri)
                }
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Não foi possível abrir a galeria.", Toast.LENGTH_SHORT).show()
            return
        }
        if (items.isEmpty()) {
            Toast.makeText(this, "Ainda não há gravações nesta pasta.", Toast.LENGTH_SHORT).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("AG Cinema • Gravações")
            .setItems(items.map { it.first }.toTypedArray()) { _, which ->
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(items[which].second, "video/mp4")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this, "Nenhum reprodutor de vídeo disponível.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("FECHAR", null)
            .show()
    }

    override fun onDestroy() {
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            cameraProvider = future.get()
            bindCamera()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        try {
            if (!provider.hasCamera(selector)) {
                useFrontCamera = false
                Toast.makeText(this, "Lente selecionada indisponível.", Toast.LENGTH_SHORT).show()
                return
            }
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val qualitySelector = QualitySelector.from(
                selectedQuality,
                FallbackStrategy.lowerQualityOrHigherThan(selectedQuality)
            )
            val recorder = Recorder.Builder().setQualitySelector(qualitySelector).build()
            val capture = VideoCapture.withOutput(recorder)
            provider.unbindAll()
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(analysisExecutor) { image -> analyzeLuma(image) }
            camera = try {
                provider.bindToLifecycle(this, selector, preview, capture, analysis)
            } catch (analysisError: Exception) {
                provider.unbindAll()
                Toast.makeText(this, "Histograma indisponível nesta combinação de câmera.", Toast.LENGTH_SHORT).show()
                provider.bindToLifecycle(this, selector, preview, capture)
            }
            videoCapture = capture
            val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange
            exposureMin = range?.lower ?: 0
            exposureMax = range?.upper ?: 0
            val cameraInfo = camera?.cameraInfo
            val isoRange = cameraInfo?.let {
                Camera2CameraInfo.from(it).getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            }
            val exposureRange = cameraInfo?.let {
                Camera2CameraInfo.from(it).getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            }
            isoMin = isoRange?.lower ?: 0
            isoMax = isoRange?.upper ?: 0
            exposureTimeMinNs = exposureRange?.lower ?: 0L
            exposureTimeMaxNs = exposureRange?.upper ?: 0L
            manualExposureEnabled = false
            selectedIso = if (isoMin > 0) isoMin.coerceAtMost(200).coerceAtLeast(isoMin) else 200
            selectedExposureTimeNs = 16_666_667L.coerceIn(
                exposureTimeMinNs.takeIf { it > 0L } ?: 1L,
                exposureTimeMaxNs.takeIf { it > 0L } ?: Long.MAX_VALUE
            )
            isoLabel.text = if (isoMin > 0 && isoMax >= isoMin) {
                "ISO $selectedIso  •  MANUAL DISPONÍVEL"
            } else "ISO MANUAL NÃO SUPORTADO NESTA CÂMERA"
            shutterButton.isEnabled = exposureTimeMinNs > 0L && exposureTimeMaxNs >= exposureTimeMinNs
            autoExposureButton.isEnabled = true
            applyCameraControls()
            torchEnabled = false
            torchButton.text = "FLASH OFF"
            lensButton.text = if (useFrontCamera) "FRONTAL" else "TRASEIRA"
            qualityButton.text = qualityName(selectedQuality)
            statusText.text = "CÂMERA PRONTA • AUTO"
            updateHud()
        } catch (e: Exception) {
            statusText.text = "FALHA AO ABRIR CÂMERA"
            Toast.makeText(this, e.localizedMessage ?: "Erro ao iniciar câmera", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyCameraControls() {
        val activeCamera = camera ?: return
        try {
            val builder = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    if (manualExposureEnabled && isoMin > 0 && exposureTimeMinNs > 0L)
                        CaptureRequest.CONTROL_AE_MODE_OFF else CaptureRequest.CONTROL_AE_MODE_ON
                )
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, selectedWhiteBalance)

            if (manualExposureEnabled && isoMin > 0 && exposureTimeMinNs > 0L) {
                selectedIso = selectedIso.coerceIn(isoMin, isoMax)
                selectedExposureTimeNs = selectedExposureTimeNs.coerceIn(exposureTimeMinNs, exposureTimeMaxNs)
                builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, selectedIso)
                builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, selectedExposureTimeNs)
                isoLabel.text = "ISO $selectedIso  •  MANUAL"
                autoExposureButton.text = "VOLTAR AO AUTOMÁTICO"
            } else {
                isoLabel.text = if (isoMin > 0) "ISO AUTO  •  SENSOR DISPONÍVEL" else "ISO MANUAL NÃO SUPORTADO"
            }
            updateHud()
            Camera2CameraControl.from(activeCamera.cameraControl)
                .setCaptureRequestOptions(builder.build())
        } catch (e: Exception) {
            Toast.makeText(this, "Este controle não é compatível com esta câmera.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cycleShutter() {
        if (exposureTimeMinNs <= 0L || exposureTimeMaxNs < exposureTimeMinNs) {
            Toast.makeText(this, "Obturador manual não suportado nesta lente.", Toast.LENGTH_SHORT).show()
            return
        }
        val choices = listOf(
            1_000_000_000L to "1s", 500_000_000L to "1/2", 250_000_000L to "1/4",
            125_000_000L to "1/8", 60_000_000L to "1/16", 33_333_333L to "1/30",
            16_666_667L to "1/60", 8_333_333L to "1/120", 4_000_000L to "1/250",
            2_000_000L to "1/500", 1_000_000L to "1/1000"
        ).filter { it.first in exposureTimeMinNs..exposureTimeMaxNs }
        if (choices.isEmpty()) return
        val next = (choices.indexOfFirst { it.first == selectedExposureTimeNs }.let { if (it < 0) -1 else it } + 1) % choices.size
        selectedExposureTimeNs = choices[next].first
        shutterButton.text = "OBTURADOR  ${choices[next].second}"
        manualExposureEnabled = true
        applyCameraControls()
    }

    private fun showWhiteBalancePicker() {
        val labels = arrayOf("Automático", "Luz do dia", "Nublado", "Sombra", "Fluorescente", "Incandescente")
        val modes = intArrayOf(
            CaptureRequest.CONTROL_AWB_MODE_AUTO,
            CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT,
            CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
            CaptureRequest.CONTROL_AWB_MODE_SHADE,
            CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT,
            CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("Balanço de branco")
            .setItems(labels) { _, which ->
                selectedWhiteBalance = modes[which]
                whiteBalanceButton.text = "WB  ${labels[which].uppercase(Locale.getDefault())}"
                updateHud()
                applyCameraControls()
            }
            .show()
    }

    private fun setZoom(progress: Int) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        val ratio = state.minZoomRatio + (state.maxZoomRatio - state.minZoomRatio) * (progress / 100f)
        camera?.cameraControl?.setZoomRatio(ratio)
        zoomLabel.text = "ZOOM  %.1fx".format(Locale.US, ratio)
    }

    private fun setExposure(progress: Int) {
        val index = exposureMin + ((exposureMax - exposureMin) * progress / 24f).toInt()
        camera?.cameraControl?.setExposureCompensationIndex(index)
        val step = camera?.cameraInfo?.exposureState?.exposureCompensationStep
        val ev = if (step != null) index * step.toFloat() else index.toFloat()
        exposureLabel.text = "EXPOSIÇÃO  %+.1f EV".format(Locale.US, ev)
        updateHud()
    }

    private fun focusAt(x: Float, y: Float) {
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        camera?.cameraControl?.startFocusAndMetering(action)
    }

    private fun showQualityPicker() {
        val labels = arrayOf("UHD / 4K", "FHD / 1080p", "HD / 720p", "SD")
        val values = arrayOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
        android.app.AlertDialog.Builder(this)
            .setTitle("Qualidade de gravação")
            .setItems(labels) { _, which ->
                selectedQuality = values[which]
                qualityButton.text = labels[which].substringBefore(" / ")
                if (!isRecording) bindCamera()
                else Toast.makeText(this, "Pare a gravação para aplicar a qualidade.", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun switchLens() {
        if (isRecording) {
            Toast.makeText(this, "Pare a gravação antes de trocar a lente.", Toast.LENGTH_SHORT).show()
            return
        }
        useFrontCamera = !useFrontCamera
        bindCamera()
    }

    private fun toggleTorch() {
        val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
        if (!hasFlash || useFrontCamera) {
            Toast.makeText(this, "Flash indisponível nesta lente.", Toast.LENGTH_SHORT).show()
            return
        }
        torchEnabled = !torchEnabled
        camera?.cameraControl?.enableTorch(torchEnabled)
        torchButton.text = if (torchEnabled) "FLASH ON" else "FLASH OFF"
    }

    private fun toggleRecording() {
        if (isRecording) {
            activeRecording?.stop()
            return
        }
        val capture = videoCapture ?: return
        val name = "AGC_S${sceneName.replace(Regex("[^A-Za-z0-9_-]"), "_")}_P${shotName.replace(Regex("[^A-Za-z0-9_-]"), "_")}_T${takeNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AG Cinema Camera")
            val safeScene = sceneName.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val safeShot = shotName.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val safeTake = takeNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
            put(MediaStore.Video.Media.DESCRIPTION, "Cena: $sceneName | Plano: $shotName | Take: $takeNumber | $takeNotes")
        }
        val output = MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        var pending = capture.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) pending = pending.withAudioEnabled()

        activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    isRecording = true
                    hudTimerText.text = "00:00:00"
                    recordingFrame.visibility = View.VISIBLE
                    recordButton.text = "■  PARAR"
                    statusText.text = "● REC"
                    qualityButton.isEnabled = false
                    lensButton.isEnabled = false
                }
                is VideoRecordEvent.Status -> {
                    val seconds = event.recordingStats.recordedDurationNanos / 1_000_000_000
                    hudTimerText.text = "%02d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60)
                    updateHud()
                    statusText.text = if (timecodeEnabled) "● REC  ${formatTimecode(event.recordingStats.recordedDurationNanos)}" else "● REC  %02d:%02d".format(seconds / 60, seconds % 60)
                }
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    recordingFrame.visibility = View.GONE
                    recordButton.text = "●  GRAVAR"
                    statusText.text = if (event.hasError()) "ERRO AO SALVAR" else "VÍDEO SALVO"
                    qualityButton.isEnabled = true
                    lensButton.isEnabled = true
                    activeRecording = null
                    if (!event.hasError()) {
                        Toast.makeText(this, "Salvo em Movies/AG Cinema Camera", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun qualityPresetKey(quality: Quality): String = when (quality) {
        Quality.UHD -> "UHD"
        Quality.FHD -> "FHD"
        Quality.HD -> "HD"
        else -> "SD"
    }

    private fun qualityName(quality: Quality) = when (quality) {
        Quality.UHD -> "4K"
        Quality.FHD -> "FHD"
        Quality.HD -> "HD"
        else -> "SD"
    }

    private fun setHudLinks(view: TextView, value: String, actions: List<Pair<String, () -> Unit>>) {
        val styled = SpannableString(value)
        actions.forEach { (label, action) ->
            val index = value.indexOf(label)
            if (index >= 0) styled.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) = action()
                override fun updateDrawState(ds: TextPaint) {
                    ds.color = Color.WHITE
                    ds.isUnderlineText = false
                    ds.isFakeBoldText = true
                }
            }, index, index + label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        view.text = styled
    }

    private fun openQuickSettings() {
        if (::settingsPanel.isInitialized) {
            settingsPanel.visibility = View.VISIBLE
            settingsPanel.bringToFront()
        }
    }

    private fun showUnsupportedControl(control: String) {
        Toast.makeText(this, "$control ainda não é disponibilizado pelo controle atual da câmera.", Toast.LENGTH_SHORT).show()
    }

    private fun updateHud() {
        if (!::hudTopText.isInitialized || !::hudBottomText.isInitialized) return
        val lens = if (useFrontCamera) "FRONTAL" else "TRASEIRA"
        val shutter = if (manualExposureEnabled) "1/${(1_000_000_000L / selectedExposureTimeNs.coerceAtLeast(1L))}" else "AUTO"
        val topLine = "LENTE $lens   FPS AUTO   SHUTTER $shutter   IRIS N/D"
        setHudLinks(hudTopText, topLine, listOf(
            "LENTE" to { switchLens() },
            "FPS" to { showUnsupportedControl("Seleção de FPS") },
            "SHUTTER" to { cycleShutter() },
            "IRIS" to { showUnsupportedControl("Abertura da lente") }
        ))
        val iso = if (manualExposureEnabled) "ISO $selectedIso" else "ISO AUTO"
        val wb = whiteBalanceButton.text.toString().removePrefix("WB").trim()
        val ev = exposureLabel.text.toString().substringAfter("EXPOSIÇÃO").trim()
        val bottomLine = "$iso   WB $wb   EXP $ev   RES ${qualityName(selectedQuality)}   AJUSTES"
        setHudLinks(hudBottomText, bottomLine, listOf(
            "ISO" to { openQuickSettings() },
            "WB" to { showWhiteBalancePicker() },
            "EXP" to { openQuickSettings() },
            "RES" to { showQualityPicker() },
            "AJUSTES" to { openQuickSettings() }
        ))
    }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
