package com.example.ndimonitor

import android.hardware.Camera
import kotlin.math.abs

@Suppress("DEPRECATION")
object CameraHelper {

    fun getOptimalPreviewSize(
        supportedSizes: List<Camera.Size>,
        targetWidth: Int,
        targetHeight: Int
    ): Camera.Size? {
        val targetRatio = targetWidth.toDouble() / targetHeight
        var optimalSize: Camera.Size? = null
        var minDiff = Double.MAX_VALUE

        // Find size with aspect ratio closest to target
        for (size in supportedSizes) {
            val ratio = size.width.toDouble() / size.height
            if (abs(ratio - targetRatio) > 0.2) continue

            if (abs(size.height - targetHeight) < minDiff) {
                optimalSize = size
                minDiff = abs(size.height - targetHeight).toDouble()
            }
        }

        // If no good match found, return the one closest in size
        if (optimalSize == null) {
            minDiff = Double.MAX_VALUE
            for (size in supportedSizes) {
                if (abs(size.height - targetHeight) < minDiff) {
                    optimalSize = size
                    minDiff = abs(size.height - targetHeight).toDouble()
                }
            }
        }

        return optimalSize
    }

    fun getSupportedResolutions(camera: Camera): List<String> {
        return camera.parameters.supportedPreviewSizes.map { size ->
            "${size.width}x${size.height}"
        }.sorted().reversed()
    }

    fun getBestPreviewSize(
        parameters: Camera.Parameters,
        targetWidth: Int,
        targetHeight: Int
    ): Camera.Size {
        var bestSize: Camera.Size? = null
        var bestDiff = Int.MAX_VALUE

        for (size in parameters.supportedPreviewSizes) {
            val diff = abs(size.width - targetWidth) + abs(size.height - targetHeight)
            if (diff < bestDiff) {
                bestDiff = diff
                bestSize = size
            }
        }

        return bestSize ?: parameters.supportedPreviewSizes[0]
    }

    fun getSupportedFpsRanges(camera: Camera): List<String> {
        return camera.parameters.supportedPreviewFpsRange.map { range ->
            "${range[0] / 1000}-${range[1] / 1000} fps"
        }
    }

    fun isCameraAvailable(): Boolean {
        return try {
            val camera = Camera.open()
            camera.release()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun getNumberOfCameras(): Int {
        return Camera.getNumberOfCameras()
    }

    fun getCameraInfo(cameraId: Int): Camera.CameraInfo? {
        return try {
            val cameraInfo = Camera.CameraInfo()
            Camera.getCameraInfo(cameraId, cameraInfo)
            cameraInfo
        } catch (e: Exception) {
            null
        }
    }
}