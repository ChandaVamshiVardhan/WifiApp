package com.example.wifitriggerapp

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.*
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.Socket
import java.text.SimpleDateFormat
import androidx.lifecycle.lifecycleScope
import java.util.*

class MainActivity : ComponentActivity() {
    private val SERVER_IP = "10.200.0.21" // Change to your PC's IP
    private val SERVER_PORT = 5000

    private lateinit var textureView: TextureView
    private lateinit var cameraManager: CameraManager
    private var cameraDevice: CameraDevice? = null
    private var captureRequestBuilder: CaptureRequest.Builder? = null
    private var imageReader: ImageReader? = null
    private var cameraSession: CameraCaptureSession? = null

    private var isListening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        textureView = findViewById(R.id.textureView)
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager

        if (allPermissionsGranted()) {
            textureView.surfaceTextureListener = textureListener
        } else {
            requestPermissions()
        }

        if (!isListening) {
            isListening = true
            lifecycleScope.launch(Dispatchers.IO) {
                listenForTrigger()
            }
        }
    }

    // TextureView Listener
    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            openCamera()
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = false
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
    }

    // Open Camera
    private fun openCamera() {
        try {
            val cameraId = cameraManager.cameraIdList[0]
            val cameraCharacteristics = cameraManager.getCameraCharacteristics(cameraId)
            val streamConfigMap = cameraCharacteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

            val imageSize = streamConfigMap?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.height * it.width }
            imageReader = ImageReader.newInstance(imageSize!!.width, imageSize.height, ImageFormat.JPEG, 1)
            imageReader?.setOnImageAvailableListener(imageAvailableListener, Handler(Looper.getMainLooper()))

            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                cameraManager.openCamera(cameraId, stateCallback, null)
            }
        } catch (e: Exception) {
            Log.e("Camera2", "Error opening camera: ${e.message}")
        }
    }

    // Camera Device Callback
    private val stateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            cameraDevice = camera
            createCameraPreview()
        }

        override fun onDisconnected(camera: CameraDevice) {
            cameraDevice?.close()
        }

        override fun onError(camera: CameraDevice, error: Int) {
            cameraDevice?.close()
            cameraDevice = null
        }
    }

    // Create Camera Preview
    private fun createCameraPreview() {
        try {
            val texture = textureView.surfaceTexture!!
            val surface = Surface(texture)
            captureRequestBuilder = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            captureRequestBuilder!!.addTarget(surface)

            cameraDevice!!.createCaptureSession(
                listOf(surface, imageReader!!.surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        cameraSession = session
                        captureRequestBuilder!!.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                        cameraSession!!.setRepeatingRequest(captureRequestBuilder!!.build(), null, null)
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Toast.makeText(this@MainActivity, "Camera configuration failed", Toast.LENGTH_SHORT).show()
                    }
                }, null
            )
        } catch (e: Exception) {
            Log.e("Camera2", "Error creating preview: ${e.message}")
        }
    }

    // Image Capture Listener
    private val imageAvailableListener = ImageReader.OnImageAvailableListener { reader ->
        val image = reader.acquireLatestImage()
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(getExternalFilesDir(null), "IMG_$timestamp.jpg")

        try {
            val outputStream: OutputStream = FileOutputStream(file)
            outputStream.write(bytes)
            outputStream.close()
            image.close()

            Log.d("Camera2", "Image saved: ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e("Camera2", "Error saving image: ${e.message}")
        }
    }

    // Listen for TCP Trigger from PC
    private suspend fun listenForTrigger() {
        while (true) {
            try {
                Log.d("TCP_Client", "Attempting to connect to server...")

                Socket(SERVER_IP, SERVER_PORT).use { socket ->
                    val inputStream = socket.getInputStream()
                    val outputStream = socket.getOutputStream()
                    val buffer = ByteArray(1024)

                    while (true) {
                        val bytesRead = inputStream.read(buffer)
                        if (bytesRead == -1) break
                        val receivedMessage = String(buffer, 0, bytesRead).trim()
                        Log.d("TCP_Client", "Received trigger: $receivedMessage")

                        // ✅ Capture Immediately upon receiving the trigger
                        withContext(Dispatchers.Main) {
                            captureImage()
                        }

                        // ✅ Send ACK **after** capturing image
                        outputStream.write("ACK\n".toByteArray())
                        outputStream.flush()
                        Log.d("TCP_Client", "ACK sent for $receivedMessage")
                    }
                }
            } catch (e: Exception) {
                Log.e("TCP_Client", "Error: ${e.message}")
                delay(5000) // Retry after 5 seconds if connection fails
            }
        }
    }

    // Capture Image
    // Capture Image
    private fun captureImage() {
        try {
            val captureRequest = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            captureRequest.addTarget(imageReader!!.surface)
            captureRequest.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)

            cameraSession!!.capture(captureRequest.build(), null, null)
            Log.d("Camera2", "Captured Image!")

            // ✅ Send "CAPTURED" confirmation back to PC
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Socket(SERVER_IP, SERVER_PORT).use { socket ->
                        val outputStream = socket.getOutputStream()
                        outputStream.write("CAPTURED\n".toByteArray())
                        outputStream.flush()
                        Log.d("TCP_Client", "Sent CAPTURED confirmation")
                    }
                } catch (e: Exception) {
                    Log.e("TCP_Client", "Error sending CAPTURED: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e("Camera2", "Error capturing image: ${e.message}")
        }
    }


    // Permission Handling
    private fun allPermissionsGranted(): Boolean {
        return REQUIRED_PERMISSIONS.all {
            ContextCompat.checkSelfPermission(baseContext, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissions() {
        ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS)
    }

    companion object {
        private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        private const val REQUEST_CODE_PERMISSIONS = 10
    }
}
