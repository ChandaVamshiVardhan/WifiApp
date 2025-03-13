package com.example.wifitriggerapp

<<<<<<< HEAD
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
    private val SERVER_IP = "10.200.0.21" // Your PC IP
    private val SERVER_PORT = 5000

    private lateinit var textureView: TextureView
    private lateinit var cameraManager: CameraManager
    private var cameraDevice: CameraDevice? = null
    private var captureRequestBuilder: CaptureRequest.Builder? = null
    private var imageReader: ImageReader? = null
    private var cameraSession: CameraCaptureSession? = null

    private var isListening = false
=======
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket

class MainActivity : AppCompatActivity() {
    //private val SERVER_IP = "192.168.1.6" // Laptop IP
    private val SERVER_PORT = 5000
    private lateinit var wifiReceiver: WifiReceiver
    //private var isListening = false // Flag to prevent multiple listening threads
    private var isServerRunning = false

>>>>>>> 2e3a8af69f24b9a3cfa3c3c5c93e989f90230569

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

<<<<<<< HEAD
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
=======
        // Initialize and register the broadcast receiver for WiFi state changes
        wifiReceiver = WifiReceiver()
        val filter = IntentFilter(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        registerReceiver(wifiReceiver, filter)

        // Start the server socket
        if (!isServerRunning) {
            isServerRunning = true
            lifecycleScope.launch(Dispatchers.IO) {
                startServer()
>>>>>>> 2e3a8af69f24b9a3cfa3c3c5c93e989f90230569
            }
        }
    }

<<<<<<< HEAD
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

    // Image Capture Listener (Saves Image)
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
            Toast.makeText(this, "Image saved: ${file.absolutePath}", Toast.LENGTH_SHORT).show()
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
                    val buffer = ByteArray(1024)

                    while (true) {
                        val bytesRead = inputStream.read(buffer)
                        if (bytesRead == -1) break
                        val receivedMessage = String(buffer, 0, bytesRead).trim()
                        Log.d("TCP_Client", "Received trigger: $receivedMessage")

                        withContext(Dispatchers.Main) {
                            captureImage()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("TCP_Client", "Error: ${e.message}")
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Connection failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
                delay(5000) // Retry after 5 seconds if connection fails
=======
    private suspend fun startServer() {
        try {
            val serverSocket = ServerSocket(SERVER_PORT)
            Log.d("Server", "Server started on port $SERVER_PORT")

            while (true) {
                val clientSocket: Socket = serverSocket.accept()
                Log.d("Server", "Client connected: ${clientSocket.inetAddress.hostAddress}")

                handleClient(clientSocket)
            }
        } catch (e: Exception) {
            Log.e("Server", "Error: ${e.message}")
            withContext(Dispatchers.Main) {
                Toast.makeText(this@MainActivity, "Server error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(wifiReceiver) // Unregister to avoid memory leaks
    }

    private fun handleClient(clientSocket: Socket) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream: InputStream = clientSocket.getInputStream()
                val outputStream: OutputStream = clientSocket.getOutputStream()
                val buffer = ByteArray(1024)

                while (true) {
                    val bytesRead = inputStream.read(buffer)
                    if (bytesRead == -1) break
                    val receivedMessage = String(buffer, 0, bytesRead)
                    Log.d("Server", "Received: $receivedMessage")

                    // Echo the message back to the client
                    outputStream.write(receivedMessage.toByteArray())
                }
            } catch (e: Exception) {
                Log.e("Server", "Client handling error: ${e.message}")
            } finally {
                clientSocket.close()
>>>>>>> 2e3a8af69f24b9a3cfa3c3c5c93e989f90230569
            }
        }
    }

<<<<<<< HEAD
    // Capture Image
    private fun captureImage() {
        try {
            val captureRequest = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            captureRequest.addTarget(imageReader!!.surface)
            captureRequest.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)

            cameraSession!!.capture(captureRequest.build(), null, null)
            Log.d("Camera2", "Captured Image!")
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
=======
    private fun captureImage(imageFilename: String) {
        Toast.makeText(this, "Capturing image for: $imageFilename", Toast.LENGTH_SHORT).show()

        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        if (cameraIntent.resolveActivity(packageManager) != null) {
            startActivity(cameraIntent)
        } else {
            Toast.makeText(this, "Camera not available", Toast.LENGTH_SHORT).show()
        }
    }
>>>>>>> 2e3a8af69f24b9a3cfa3c3c5c93e989f90230569
}
