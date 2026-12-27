package com.oneexpire.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.oneexpire.app.R
import com.oneexpire.app.core.DateParser
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.core.LabelReader
import com.oneexpire.app.core.LabelResult
import com.oneexpire.app.core.TextLine
import com.oneexpire.app.data.Photos
import com.oneexpire.app.databinding.ActivityScanBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.Executors

/** Reads the expiry date live from the camera, or from a chosen photo. */
class ScanActivity : BaseActivity() {
    private lateinit var binding: ActivityScanBinding
    private val lazyRecognizer = lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val recognizer by lazyRecognizer
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val reader by lazy { LabelReader(DateParser(monthFirst())) }
    private var camera: Camera? = null

    private var lastDate: LocalDate? = null
    private var result: LabelResult? = null
    private var name: String? = null
    private var category: Long? = null
    private var pickedPhoto: Uri? = null

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) showNoCamera() // When granted, onResume starts it.
    }
    private val pick = registerForActivityResult(PickVisualMedia()) { uri -> uri?.let(::readPhoto) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        binding = ActivityScanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.content.padForBars(bottom = true)
        binding.close.setOnClickListener { finish() }
        binding.manual.setOnClickListener { finish() }
        binding.accept.setOnClickListener { accept() }
        binding.gallery.setOnClickListener { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        binding.torch.setOnClickListener { toggleTorch() }
        showLooking()
        if (savedInstanceState == null && !hasCameraPermission()) askCamera.launch(Manifest.permission.CAMERA)
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun monthFirst(): Boolean = when (prefs.dateOrder) {
        "dmy" -> false
        "mdy" -> true
        else -> DateFormat.getDateFormatOrder(this).let { it.indexOf('M') < it.indexOf('d') && it.first() != 'y' }
    }

    // Camera

    private fun startCamera() {
        showLooking()
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isDestroyed) return@addListener
            val preview = Preview.Builder().build().apply { surfaceProvider = binding.preview.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build().apply { setAnalyzer(analysisExecutor, ::analyze) }
            try {
                val provider = future.get()
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                binding.torch.isVisible = camera?.cameraInfo?.hasFlashUnit() == true
            } catch (_: Exception) {
                // No back camera, or another app holds it.
                showNoCamera()
            }
        }, ContextCompat.getMainExecutor(this))
        lifecycleScope.launch {
            delay(STRUGGLING_AFTER_MS)
            if (result == null && camera != null) show(R.string.scan_struggling, R.string.scan_struggling_text)
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyze(proxy: ImageProxy) {
        val image = proxy.image
        if (image == null || result != null) return proxy.close()
        recognizer.process(InputImage.fromMediaImage(image, proxy.imageInfo.rotationDegrees))
            .addOnSuccessListener(this) { onFrame(read(it)) }
            .addOnCompleteListener { proxy.close() }
    }

    private fun read(text: Text): LabelResult = reader.read(
        text.textBlocks.flatMap { it.lines }.map { TextLine(it.text, it.boundingBox?.height() ?: 0) },
    )

    private fun onFrame(frame: LabelResult) {
        if (result != null) return
        // The name and the date are rarely both in frame, so remember them from earlier frames.
        name = frame.name ?: name
        category = frame.categoryId ?: category
        val date = frame.expiry ?: return
        // Two frames have to agree, which filters out one-off misreads.
        if (date == lastDate) showFound(date) else lastDate = date
    }

    private fun toggleTorch() {
        val current = camera ?: return
        val on = current.cameraInfo.torchState.value != 1
        current.cameraControl.enableTorch(on)
        binding.torch.setImageResource(if (on) R.drawable.ic_flash else R.drawable.ic_flash_off)
        binding.torch.isSelected = on
    }

    // Photo

    private fun readPhoto(uri: Uri) {
        val image = try {
            InputImage.fromFilePath(this, uri)
        } catch (_: IOException) {
            return show(R.string.error_photo, R.string.scan_not_in_photo_text)
        }
        recognizer.process(image)
            .addOnSuccessListener(this) { text ->
                val read = read(text)
                name = read.name ?: name
                category = read.categoryId ?: category
                if (read.expiry == null) {
                    show(R.string.scan_not_in_photo, R.string.scan_not_in_photo_text)
                } else {
                    pickedPhoto = uri
                    showFound(read.expiry)
                }
            }
            .addOnFailureListener(this) { show(R.string.error_photo, R.string.scan_not_in_photo_text) }
    }

    // States

    private fun show(title: Int, text: Int) {
        binding.title.setText(title)
        binding.subtitle.setText(text)
        binding.accept.isVisible = false
    }

    private fun showLooking() {
        binding.accept.setText(R.string.use_date)
        show(R.string.scan_looking, R.string.scan_looking_text)
    }

    private fun showNoCamera() {
        show(R.string.scan_no_camera, R.string.scan_no_camera_text)
        if (!hasCameraPermission()) {
            binding.accept.setText(R.string.allow_camera)
            binding.accept.isVisible = true
        }
    }

    private fun showFound(date: LocalDate) {
        result = LabelResult(date, name, category)
        binding.title.text = getString(R.string.scan_found, ExpiryText.date(date))
        binding.subtitle.text = name ?: getString(R.string.scan_found_text)
        binding.accept.setText(R.string.use_date)
        binding.accept.isVisible = true
    }

    private fun accept() {
        val found = result
        if (found == null) {
            // Android stops showing the prompt after two refusals, so go to the app's settings then.
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) askCamera.launch(Manifest.permission.CAMERA)
            else startActivity(Permissions.appSettings(this))
            return
        }
        binding.accept.isEnabled = false
        val frame: Bitmap? = if (pickedPhoto == null) binding.preview.bitmap else null
        lifecycleScope.launch {
            val photo = pickedPhoto?.let { Photos.import(this@ScanActivity, it) }
                ?: frame?.let { Photos.save(this@ScanActivity, it) }
            setResult(
                RESULT_OK,
                Intent().putExtra(EXTRA_EXPIRY, found.expiry!!.toEpochDay())
                    .putExtra(EXTRA_NAME, found.name)
                    .putExtra(EXTRA_CATEGORY, found.categoryId ?: 0L)
                    .putExtra(EXTRA_PHOTO, photo),
            )
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        // First start, or back from a permission screen with the camera now allowed.
        if (camera == null && result == null && hasCameraPermission()) startCamera()
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
        if (lazyRecognizer.isInitialized()) recognizer.close()
    }

    companion object {
        const val EXTRA_EXPIRY = "expiry"
        const val EXTRA_NAME = "name"
        const val EXTRA_CATEGORY = "category"
        const val EXTRA_PHOTO = "photo"
        private const val STRUGGLING_AFTER_MS = 10_000L
    }
}
