package com.example.ndimonitor

import android.graphics.SurfaceTexture
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NDIStreamer(private val sourceName: String) {

    companion object {
        private const val TAG = "NDIStreamer"

        init {
            try {
                System.loadLibrary("ndimonitor")
                Log.d(TAG, "Native library loaded successfully")
            } catch (e: UnsatisfiedLinkError) {
                Log.e(TAG, "Failed to load native library", e)
            }
        }
    }

    // Native method declarations
    private external fun nativeInitialize(sourceName: String): Long
    private external fun nativeSendFrame(handle: Long, data: ByteArray, width: Int, height: Int): Boolean
    private external fun nativeDestroy(handle: Long)

    private var nativeHandle: Long = 0

    suspend fun initialize(): Boolean = withContext(Dispatchers.IO) {
        try {
            nativeHandle = nativeInitialize(sourceName)
            val success = nativeHandle != 0L
            Log.d(TAG, "NDI initialize result: $success (handle: $nativeHandle)")
            return@withContext success
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing NDI", e)
            return@withContext false
        }
    }

    fun sendFrameData(rgbaData: ByteArray, width: Int, height: Int) {
        if (nativeHandle != 0L) {
            try {
                nativeSendFrame(nativeHandle, rgbaData, width, height)
            } catch (e: Exception) {
                Log.e(TAG, "Error sending frame data", e)
            }
        }
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        if (nativeHandle != 0L) {
            try {
                nativeDestroy(nativeHandle)
                nativeHandle = 0
                Log.d(TAG, "NDI stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping NDI", e)
            }
        }
    }

    private fun convertTextureToByteArray(texture: SurfaceTexture, width: Int, height: Int): ByteArray {
        // This is the core challenge - reading OpenGL texture data requires:
        // 1. Creating an OpenGL context
        // 2. Using glReadPixels to read texture data
        // 3. Converting pixel formats

        // For now, let's create a simple implementation that will work
        val frameData = ByteArray(width * height * 4) // RGBA

        // The camera texture data isn't directly accessible from SurfaceTexture
        // You need to use OpenGL ES to read it

        // Placeholder: Create a moving pattern to show it's working
        val time = (System.currentTimeMillis() / 100) % 256

        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = (y * width + x) * 4

                // Create a moving pattern that changes over time
                val r = ((x + time.toInt()) % 256).toByte()
                val g = ((y + time.toInt() * 2) % 256).toByte()
                val b = ((x * y / 1000 + time.toInt()) % 256).toByte()

                frameData[index] = r     // R
                frameData[index + 1] = g // G
                frameData[index + 2] = b // B
                frameData[index + 3] = 255.toByte() // A
            }
        }

        return frameData
    }
}