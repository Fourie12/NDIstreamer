// MainActivity.kt - Camera2 Implementation
package com.example.ndimonitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
        private const val REQUEST_CAMERA_PERMISSION = 200
    }

    private lateinit var textureView: TextureView
    private lateinit var sourceNameEdit: EditText
    private lateinit var startStreamButton: Button
    private lateinit var stopStreamButton: Button
    private var ndiStreamer: NDIStreamer? = null
    private var isStreaming = false
    private var isCameraReady = false

    // Camera2 variables
    private var cameraDevice: CameraDevice? = null
    private var imageReader: ImageReader? = null
    private var captureSession: CameraCaptureSession? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var cameraManager: CameraManager? = null
    private var cameraId: String = ""
    private val yuvConverter = YUVConverter()

    // Screen dimming variables (Option 3 additions)
    private var dimTimer: CountDownTimer? = null
    private var originalBrightness: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            Log.d(TAG, "Starting MainActivity")
            setContentView(R.layout.activity_main)

            initializeViews()
            setupEventHandlers()
            checkCameraPermission()
            setupCamera2()

            Log.d(TAG, "MainActivity created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
            Toast.makeText(this, "Failed to initialize app: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun initializeViews() {
        try {
            textureView = findViewById(R.id.textureView)
            sourceNameEdit = findViewById(R.id.sourceNameEdit)
            startStreamButton = findViewById(R.id.startStreamButton)
            stopStreamButton = findViewById(R.id.stopStreamButton)

            sourceNameEdit.setText("Android Camera")

            Log.d(TAG, "Views initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing views", e)
            throw e
        }
    }

    private fun setupEventHandlers() {
        startStreamButton.setOnClickListener {
            Log.d(TAG, "Start streaming button clicked")
            CoroutineScope(Dispatchers.Main).launch {
                startStreaming()
            }
        }
        stopStreamButton.setOnClickListener {
            Log.d(TAG, "Stop streaming button clicked")
            CoroutineScope(Dispatchers.Main).launch {
                stopStreaming()
            }
        }
    }

    private fun checkCameraPermission() {
        Log.d(TAG, "Checking camera permission")
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED) {
            Log.d(TAG, "Requesting camera permission")
            ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.CAMERA),
                REQUEST_CAMERA_PERMISSION)
        } else {
            Log.d(TAG, "Camera permission already granted")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Log.d(TAG, "Permission result: requestCode=$requestCode, results=${grantResults.contentToString()}")

        if (requestCode == REQUEST_CAMERA_PERMISSION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Camera permission granted")
                Toast.makeText(this, "Camera permission granted", Toast.LENGTH_SHORT).show()
                startBackgroundThread()
                openCamera()
            } else {
                Log.w(TAG, "Camera permission denied")
                Toast.makeText(this, "Camera permission required", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun setupCamera2() {
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        try {
            // Get back camera ID
            for (id in cameraManager!!.cameraIdList) {
                val characteristics = cameraManager!!.getCameraCharacteristics(id)
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id
                    Log.d(TAG, "Using back camera: $cameraId")
                    break
                }
            }
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error setting up camera2", e)
        }
    }

    private fun startBackgroundThread() {
        backgroundThread = HandlerThread("CameraBackground")
        backgroundThread?.start()
        backgroundHandler = Handler(backgroundThread?.looper!!)
        Log.d(TAG, "Background thread started")
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
            Log.d(TAG, "Background thread stopped")
        } catch (e: InterruptedException) {
            Log.e(TAG, "Error stopping background thread", e)
        }
    }

    private fun openCamera() {
        Log.d(TAG, "Opening Camera2")

        // Check if TextureView is ready
        if (textureView.surfaceTexture == null) {
            Log.w(TAG, "TextureView not ready yet, setting up listener")
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    Log.d(TAG, "TextureView surface available, opening camera")
                    textureView.surfaceTextureListener = null // Remove listener to avoid loops
                    openCamera()
                }
                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                    // Not needed for our use case
                }
                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    return false
                }
                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                    // Not needed for our use case
                }
            }
            return
        }

        try {
            // Setup ImageReader for capture
            imageReader = ImageReader.newInstance(1920, 1080, ImageFormat.YUV_420_888, 2)
            imageReader?.setOnImageAvailableListener(imageAvailableListener, backgroundHandler)

            // Open camera
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                cameraManager?.openCamera(cameraId, cameraStateCallback, backgroundHandler)
            }
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error opening camera", e)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Surface texture not ready: ${e.message}")
        }
    }

    private val cameraStateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            Log.d(TAG, "Camera opened")
            cameraDevice = camera
            createCaptureSession()
        }

        override fun onDisconnected(camera: CameraDevice) {
            Log.d(TAG, "Camera disconnected")
            camera.close()
            cameraDevice = null
        }

        override fun onError(camera: CameraDevice, error: Int) {
            Log.e(TAG, "Camera error: $error")
            camera.close()
            cameraDevice = null
        }
    }

    private fun createCaptureSession() {
        try {
            // Make sure TextureView surface is available
            if (textureView.surfaceTexture == null) {
                Log.e(TAG, "TextureView surface not available for capture session")
                return
            }

            val previewSurface = Surface(textureView.surfaceTexture)
            val surfaces = listOf(previewSurface, imageReader?.surface!!)

            cameraDevice?.createCaptureSession(surfaces, captureSessionCallback, backgroundHandler)
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error creating capture session", e)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Surface not ready for capture session: ${e.message}")
        }
    }

    private val captureSessionCallback = object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            Log.d(TAG, "Capture session configured")
            captureSession = session
            startPreview()
            isCameraReady = true
        }

        override fun onConfigureFailed(session: CameraCaptureSession) {
            Log.e(TAG, "Capture session configuration failed")
        }
    }

    private fun startPreview() {
        try {
            // Make sure TextureView surface is available
            if (textureView.surfaceTexture == null) {
                Log.e(TAG, "TextureView surface not available for preview")
                return
            }

            val previewSurface = Surface(textureView.surfaceTexture)
            val captureRequestBuilder = cameraDevice?.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            captureRequestBuilder?.addTarget(previewSurface)
            captureRequestBuilder?.addTarget(imageReader?.surface!!)

            // Set auto-exposure and auto-focus
            captureRequestBuilder?.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            captureRequestBuilder?.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            captureRequestBuilder?.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)

            captureSession?.setRepeatingRequest(captureRequestBuilder?.build()!!, null, backgroundHandler)
            Log.d(TAG, "Preview started")
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Error starting preview", e)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Surface not ready for preview: ${e.message}")
        }
    }

    private val imageAvailableListener = ImageReader.OnImageAvailableListener { reader ->
        if (isStreaming && ndiStreamer != null) {
            val image = reader.acquireLatestImage()
            if (image != null) {
                try {
                    // Use the ultra-fast converter
                    val rgbaData = yuvConverter.convertYUVToRGBA(image)
                    ndiStreamer?.sendFrameData(rgbaData, 1920, 1080)
                } catch (e: Exception) {
                    Log.e(TAG, "Error processing image", e)
                } finally {
                    image.close()
                }
            }
        } else {
            reader.acquireLatestImage()?.close()
        }
    }

    // Screen dimming functions (Option 3 additions)
    private fun startDimTimer() {
        dimTimer?.cancel()

        // Reset brightness to full
        val layoutParams = window.attributes
        layoutParams.screenBrightness = originalBrightness
        window.attributes = layoutParams

        Log.d(TAG, "Starting 30-second dim timer")

        // Start 30-second timer
        dimTimer = object : CountDownTimer(30000, 5000) { // Check every 5 seconds
            override fun onTick(millisUntilFinished: Long) {
                Log.d(TAG, "Dim timer: ${millisUntilFinished / 1000}s remaining")
            }

            override fun onFinish() {
                Log.d(TAG, "Dimming screen to 10% brightness")
                // Dim screen to 10% brightness
                val layoutParams = window.attributes
                layoutParams.screenBrightness = 0.1f // 10% brightness
                window.attributes = layoutParams
            }
        }.start()
    }

    private fun stopDimTimer() {
        dimTimer?.cancel()
        dimTimer = null

        // Restore normal screen brightness
        val layoutParams = window.attributes
        layoutParams.screenBrightness = originalBrightness
        window.attributes = layoutParams

        Log.d(TAG, "Dim timer stopped, brightness restored")
    }

    // Reset dim timer on user interaction (Option 3 addition)
    override fun onUserInteraction() {
        super.onUserInteraction()
        if (isStreaming) {
            Log.d(TAG, "User interaction detected, resetting dim timer")
            startDimTimer()
        }
    }

    class YUVConverter {
        companion object {
            // Pre-calculated conversion constants using fixed-point arithmetic (x1024)
            private const val RV_COEFF = 1436 // 1.402 * 1024
            private const val GU_COEFF = 352  // 0.34414 * 1024
            private const val GV_COEFF = 731  // 0.71414 * 1024
            private const val BU_COEFF = 1815 // 1.772 * 1024
        }

        fun convertYUVToRGBA(image: Image): ByteArray {
            val planes = image.planes
            val width = image.width
            val height = image.height
            val rgba = ByteArray(width * height * 4)

            val yPlane = planes[0]
            val uPlane = planes[1]
            val vPlane = planes[2]

            // Extract all pixel data first
            val yData = ByteArray(yPlane.buffer.remaining())
            val uData = ByteArray(uPlane.buffer.remaining())
            val vData = ByteArray(vPlane.buffer.remaining())

            yPlane.buffer.get(yData)
            uPlane.buffer.get(uData)
            vPlane.buffer.get(vData)

            val yRowStride = yPlane.rowStride
            val uRowStride = uPlane.rowStride
            val vRowStride = vPlane.rowStride
            val uPixelStride = uPlane.pixelStride
            val vPixelStride = vPlane.pixelStride

            // Process in 2x2 blocks to optimize UV access and reduce artifacts
            for (row in 0 until height step 2) {
                val uvRow = row shr 1

                for (col in 0 until width step 2) {
                    val uvCol = col shr 1

                    // Get UV values once for the entire 2x2 block
                    val uIndex = uvRow * uRowStride + uvCol * uPixelStride
                    val vIndex = uvRow * vRowStride + uvCol * vPixelStride

                    val uValue =
                        if (uIndex < uData.size) (uData[uIndex].toInt() and 0xFF) - 128 else 0
                    val vValue =
                        if (vIndex < vData.size) (vData[vIndex].toInt() and 0xFF) - 128 else 0

                    // Pre-calculate UV contributions for this block
                    val rFromV = RV_COEFF * vValue
                    val gFromUV = -(GU_COEFF * uValue + GV_COEFF * vValue)
                    val bFromU = BU_COEFF * uValue

                    // Process each pixel in the 2x2 block
                    for (blockRow in 0 until 2) {
                        val currentRow = row + blockRow
                        if (currentRow >= height) break

                        for (blockCol in 0 until 2) {
                            val currentCol = col + blockCol
                            if (currentCol >= width) break

                            // Get Y value for this specific pixel
                            val yIndex = currentRow * yRowStride + currentCol
                            val yValue =
                                if (yIndex < yData.size) (yData[yIndex].toInt() and 0xFF) else 0
                            val yScaled = yValue shl 10 // y * 1024

                            // Calculate RGB using pre-calculated UV contributions
                            val r = (yScaled + rFromV) shr 10
                            val g = (yScaled + gFromUV) shr 10
                            val b = (yScaled + bFromU) shr 10

                            // Fast clamping and store pixel
                            val pixelIndex = (currentRow * width + currentCol) * 4
                            rgba[pixelIndex] = r.coerceIn(0, 255).toByte()
                            rgba[pixelIndex + 1] = g.coerceIn(0, 255).toByte()
                            rgba[pixelIndex + 2] = b.coerceIn(0, 255).toByte()
                            rgba[pixelIndex + 3] = 255.toByte()
                        }
                    }
                }
            }

            return rgba
        }
    }

    private suspend fun startStreaming() {
        if (!isStreaming && isCameraReady) {
            val sourceName = sourceNameEdit.text.toString().trim().ifEmpty { "Android Camera" }

            try {
                Log.d(TAG, "Starting NDI streaming with source: $sourceName")
                ndiStreamer = NDIStreamer(sourceName).apply {
                    if (initialize()) {
                        isStreaming = true
                        startStreamButton.isEnabled = false
                        stopStreamButton.isEnabled = true

                        // Store original brightness and keep screen on (Option 3 updates)
                        originalBrightness = window.attributes.screenBrightness
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                        // Start dim timer (Option 3 addition)
                        startDimTimer()

                        Toast.makeText(this@MainActivity, "NDI streaming started", Toast.LENGTH_SHORT).show()
                        Log.d(TAG, "NDI streaming started successfully")
                    } else {
                        Toast.makeText(this@MainActivity, "Failed to start NDI streaming", Toast.LENGTH_SHORT).show()
                        Log.e(TAG, "Failed to initialize NDI streamer")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error starting NDI stream", e)
                Toast.makeText(this, "Error starting NDI stream: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            val message = if (!isCameraReady) "Camera not ready yet" else "Already streaming"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            Log.w(TAG, "Cannot start streaming: isStreaming=$isStreaming, isCameraReady=$isCameraReady")
        }
    }

    private suspend fun stopStreaming() {
        if (isStreaming && ndiStreamer != null) {
            try {
                Log.d(TAG, "Stopping NDI streaming")

                isStreaming = false
                kotlinx.coroutines.delay(100)

                ndiStreamer?.stop()
                ndiStreamer = null

                startStreamButton.isEnabled = true
                stopStreamButton.isEnabled = false

                // Stop dim timer and restore normal screen behavior (Option 3 updates)
                stopDimTimer()
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                Toast.makeText(this, "NDI streaming stopped", Toast.LENGTH_SHORT).show()
                Log.d(TAG, "NDI streaming stopped successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping NDI stream", e)
                Toast.makeText(this, "Error stopping NDI stream: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun closeCamera() {
        captureSession?.close()
        captureSession = null

        cameraDevice?.close()
        cameraDevice = null

        imageReader?.close()
        imageReader = null

        isCameraReady = false
        Log.d(TAG, "Camera closed")
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "Activity resumed")
        startBackgroundThread()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera()
        }
    }

    override fun onPause() {
        super.onPause()
        Log.d(TAG, "Activity paused")
        closeCamera()
        stopBackgroundThread()

        // Stop dim timer when pausing (Option 3 addition)
        stopDimTimer()
    }

    override fun onDestroy() {
        Log.d(TAG, "Activity destroyed")
        super.onDestroy()

        // Clean up dim timer (Option 3 addition)
        dimTimer?.cancel()

        CoroutineScope(Dispatchers.Main).launch {
            stopStreaming()
            closeCamera()
        }
    }
}