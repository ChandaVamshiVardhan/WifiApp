package com.example.wifitriggerapp

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.*
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.net.Socket
import java.text.SimpleDateFormat
import androidx.lifecycle.lifecycleScope
import java.util.*

class MainActivity : ComponentActivity() {
    private val SERVER_IP = "10.200.0.167"
    private val SERVER_PORT = 5000

    private lateinit var textureView: TextureView
    private lateinit var cameraManager: CameraManager
    private var cameraDevice: CameraDevice? = null
    private var captureRequestBuilder: CaptureRequest.Builder? = null
    private var imageReader: ImageReader? = null
    private var cameraSession: CameraCaptureSession? = null

    private var isListening = false
    private var isCameraReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        textureView = findViewById(R.id.textureView)
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager

        Log.d("MainActivity", "Checking permissions...")
        if (allPermissionsGranted()) {
            Log.d("MainActivity", "All permissions already granted")
            textureView.surfaceTextureListener = textureListener
            if (textureView.isAvailable) {
                Log.d("Camera2", "TextureView already available — opening camera manually")
                openCamera()
            }
        } else {
            Log.d("MainActivity", "Requesting permissions...")
            requestPermissions()
        }
    }

    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            Log.d("Camera2", "Surface texture is available — opening camera")
            openCamera()
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = false
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
    }

    private fun openCamera() {
        try {
            val cameraId = cameraManager.cameraIdList[0]
            val characteristics = cameraManager.getCameraCharacteristics(cameraId)
            val streamConfig = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val imageSize = streamConfig?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width * it.height }
            imageReader = ImageReader.newInstance(imageSize!!.width, imageSize.height, ImageFormat.JPEG, 1)
            imageReader?.setOnImageAvailableListener(imageAvailableListener, Handler(Looper.getMainLooper()))

            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                cameraManager.openCamera(cameraId, stateCallback, null)
            }
        } catch (e: Exception) {
            Log.e("Camera2", "Error opening camera: ${e.message}")
        }
    }

    private val stateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            cameraDevice = camera
            createCameraPreview()
        }

        override fun onDisconnected(camera: CameraDevice) {
            cameraDevice?.close()
            isCameraReady = false
        }

        override fun onError(camera: CameraDevice, error: Int) {
            cameraDevice?.close()
            cameraDevice = null
            isCameraReady = false
        }
    }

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

                        isCameraReady = true
                        Log.d("Camera2", "Camera is ready for capture")

                        if (!isListening) {
                            lifecycleScope.launch(Dispatchers.IO) {
                                startTcpListener()
                            }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Toast.makeText(this@MainActivity, "Camera configuration failed", Toast.LENGTH_SHORT).show()
                        isCameraReady = false
                    }
                }, null
            )
        } catch (e: Exception) {
            Log.e("Camera2", "Error creating preview: ${e.message}")
            isCameraReady = false
        }
    }

    private val imageAvailableListener = ImageReader.OnImageAvailableListener { reader ->
        val image = reader.acquireLatestImage() ?: return@OnImageAvailableListener
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        saveImageToMediaStore(bytes)
        image.close()
    }

    private fun saveImageToMediaStore(bytes: ByteArray) {
        val filename = "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        val resolver = contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        uri?.let {
            resolver.openOutputStream(it)?.use { outputStream ->
                outputStream.write(bytes)
            }
            Log.d("Camera2", "Image saved to MediaStore: $uri")
        } ?: Log.e("Camera2", "Failed to insert image into MediaStore")
    }

    private suspend fun startTcpListener() {
        if (isListening) return
        isListening = true

        while (true) {
            try {
                Log.d("TCP_Client", "Attempting to connect to server...")

                Socket(SERVER_IP, SERVER_PORT).use { socket ->
                    val input = socket.getInputStream()
                    val output = socket.getOutputStream()
                    val buffer = ByteArray(1024)

                    while (true) {
                        val bytesRead = input.read(buffer)
                        if (bytesRead == -1) break
                        val message = String(buffer, 0, bytesRead).trim()
                        Log.d("TCP_Client", "Received trigger: $message")

                        if (isCameraReady) {
                            withContext(Dispatchers.Main) {
                                captureImage()
                            }
                        } else {
                            Log.w("Camera2", "Camera not ready, skipping capture")
                        }

                        output.write("ACK\n".toByteArray())
                        output.flush()
                        Log.d("TCP_Client", "ACK sent for $message")
                    }
                }
            } catch (e: Exception) {
                Log.e("TCP_Client", "Error: ${e.message}")
                delay(5000)
            }
        }
    }

    private fun captureImage() {
        try {
            if (cameraDevice == null || cameraSession == null || imageReader == null) {
                Log.e("Camera2", "Camera not properly initialized")
                return
            }

            val captureRequest = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            captureRequest.addTarget(imageReader!!.surface)
            captureRequest.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)

            cameraSession!!.capture(captureRequest.build(), null, null)
            Log.d("Camera2", "Captured Image!")

            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Socket(SERVER_IP, SERVER_PORT).use { socket ->
                        val output = socket.getOutputStream()
                        output.write("CAPTURED\n".toByteArray())
                        output.flush()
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

    private fun allPermissionsGranted(): Boolean {
        val result = REQUIRED_PERMISSIONS.all {
            val granted = ContextCompat.checkSelfPermission(baseContext, it) == PackageManager.PERMISSION_GRANTED
            Log.d("MainActivity", "Permission $it: ${if (granted) "GRANTED" else "DENIED"}")
            granted
        }
        Log.d("MainActivity", "All permissions granted: $result")
        return result
    }

    private fun requestPermissions() {
        Log.d("MainActivity", "Requesting permissions: ${REQUIRED_PERMISSIONS.joinToString(", ")}")
        ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            Log.d("MainActivity", "Permission result received")
            for (i in permissions.indices) {
                Log.d("MainActivity", "Permission ${permissions[i]}: ${if (grantResults[i] == PackageManager.PERMISSION_GRANTED) "GRANTED" else "DENIED"}")
            }

            if (allPermissionsGranted()) {
                Log.d("MainActivity", "All permissions granted, setting up camera")
                textureView.surfaceTextureListener = textureListener
                if (textureView.isAvailable) {
                    Log.d("Camera2", "TextureView already available — opening camera manually")
                    openCamera()
                }
            } else {
                Log.e("MainActivity", "Permissions denied")
                Toast.makeText(this, "Camera permission is required for this app to work.", Toast.LENGTH_LONG).show()
                Handler(Looper.getMainLooper()).postDelayed({ requestPermissions() }, 2000)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraSession?.close()
        cameraDevice?.close()
        imageReader?.close()
    }

    companion object {
        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.CAMERA
        )
        private const val REQUEST_CODE_PERMISSIONS = 10
    }
}
