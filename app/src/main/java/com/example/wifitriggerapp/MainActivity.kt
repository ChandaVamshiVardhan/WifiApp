package com.example.wifitriggerapp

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


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize and register the broadcast receiver for WiFi state changes
        wifiReceiver = WifiReceiver()
        val filter = IntentFilter(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        registerReceiver(wifiReceiver, filter)

        // Start the server socket
        if (!isServerRunning) {
            isServerRunning = true
            lifecycleScope.launch(Dispatchers.IO) {
                startServer()
            }
        }
    }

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
            }
        }
    }

    private fun captureImage(imageFilename: String) {
        Toast.makeText(this, "Capturing image for: $imageFilename", Toast.LENGTH_SHORT).show()

        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        if (cameraIntent.resolveActivity(packageManager) != null) {
            startActivity(cameraIntent)
        } else {
            Toast.makeText(this, "Camera not available", Toast.LENGTH_SHORT).show()
        }
    }
}
