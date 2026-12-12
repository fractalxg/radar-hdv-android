package com.example.rpgoverlay.service.capture

import android.annotation.SuppressLint
import com.example.rpgoverlay.domain.Box
import com.example.rpgoverlay.domain.Word
import com.example.rpgoverlay.domain.Recognition
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ScreenCaptureManager(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val onStopCallback: () -> Unit = {}
) {
    companion object {
        private const val TAG = "ScreenCaptureManager"
        private const val VIRTUAL_DISPLAY_NAME = "RPGOverlayScreenCapture"
    }

    @Volatile private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private val isAlive = AtomicBoolean(true)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private var screenWidth = 1920
    private var screenHeight = 1080
    private var screenDensity = 320

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            super.onStop()
            Log.w(TAG, "MediaProjection parada pelo sistema ou pelo usuário")
            isAlive.set(false)
            release()
            onStopCallback()
        }
    }

    init {
        try {
            mediaProjection.registerCallback(projectionCallback, mainHandler)
            calculateScreenDimensions()
            setupImageReader()
        } catch (e: Exception) {
            Log.e(TAG, "Falha crítica ao inicializar ScreenCaptureManager", e)
            isAlive.set(false)
        }
    }

    fun isManagerAlive(): Boolean = isAlive.get()

    /**
     * Descarta quadros antigos em fila no ImageReader (útil após ocultar o DebugOverlay).
     */
    fun drainFrames() {
        val reader = imageReader ?: return
        try {
            reader.acquireLatestImage()?.close()
        } catch (_: Exception) {}
    }

    private fun calculateScreenDimensions() {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            screenWidth = bounds.width().coerceAtLeast(1)
            screenHeight = bounds.height().coerceAtLeast(1)
            screenDensity = context.resources.displayMetrics.densityDpi
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            screenWidth = metrics.widthPixels.coerceAtLeast(1)
            screenHeight = metrics.heightPixels.coerceAtLeast(1)
            screenDensity = metrics.densityDpi
        }
    }

    @SuppressLint("WrongConstant")
    private fun setupImageReader() {
        imageReader?.close()
        virtualDisplay?.release()

        imageReader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )

        virtualDisplay = mediaProjection.createVirtualDisplay(
            VIRTUAL_DISPLAY_NAME,
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            mainHandler
        )
    }

    // A projection token can only create one virtual display on Android 14+.
    fun resize() {
        val display = virtualDisplay ?: return
        val previous = imageReader ?: return
        calculateScreenDimensions()
        if (previous.width == screenWidth && previous.height == screenHeight) return
        val next = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        display.resize(screenWidth, screenHeight, screenDensity)
        display.surface = next.surface
        imageReader = next
        previous.close()
    }

    suspend fun frame(): Bitmap? = withContext(Dispatchers.Default) {
        acquireFrameWithRetry(3, 35)
    }

    suspend fun read(bitmap: Bitmap): Recognition {
        val result = recognizeTextFromBitmap(bitmap)
        val text = StringBuilder()
        val words = mutableListOf<Word>()
        for (block in result.textBlocks) for (line in block.lines) {
            if (text.isNotEmpty()) text.append('\n')
            val offset = text.length
            text.append(line.text)
            var cursor = 0
            for (element in line.elements) {
                val start = line.text.indexOf(element.text,cursor)
                if (start < 0) continue
                cursor = start + element.text.length
                val r = element.boundingBox ?: continue
                words.add(Word(offset+start,offset+cursor,Box(r.left,r.top,r.width(),r.height())))
            }
        }
        return Recognition(text.toString(),words)
    }

    private suspend fun acquireFrameWithRetry(maxAttempts: Int, delayMs: Long): Bitmap? {
        for (i in 0 until maxAttempts) {
            val bitmap = extractSingleFrame()
            if (bitmap != null) return bitmap
            if (i < maxAttempts - 1) delay(delayMs)
        }
        return null
    }

    private fun extractSingleFrame(): Bitmap? {
        val reader = imageReader ?: return null
        var image: Image? = null
        var rawBitmap: Bitmap? = null

        try {
            image = reader.acquireLatestImage() ?: return null
            val planes = image.planes
            if (planes.isEmpty()) return null

            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val bitmapWidth = image.width + rowPadding / pixelStride
            val bitmapHeight = image.height

            rawBitmap = Bitmap.createBitmap(
                bitmapWidth,
                bitmapHeight,
                Bitmap.Config.ARGB_8888
            )
            rawBitmap.copyPixelsFromBuffer(buffer)

            return if (bitmapWidth > image.width) {
                val corrected = Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height)
                rawBitmap.recycle()
                corrected
            } else {
                rawBitmap
            }
        } catch (e: Exception) {
            rawBitmap?.let { if (!it.isRecycled) it.recycle() }
            return null
        } finally {
            try {
                image?.close()
            } catch (_: Exception) {}
        }
    }

    private suspend fun recognizeTextFromBitmap(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { continuation ->
            try {
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                textRecognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        if (continuation.isActive) continuation.resume(visionText)
                    }
                    .addOnFailureListener { exception ->
                        if (continuation.isActive) continuation.resumeWithException(exception)
                    }
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }

    fun release() {
        try {
            isAlive.set(false)
            textRecognizer.close()
            virtualDisplay?.release()
            virtualDisplay = null
            imageReader?.close()
            imageReader = null
            try {
                mediaProjection.unregisterCallback(projectionCallback)
            } catch (_: Exception) {}
            mediaProjection.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao liberar recursos de captura", e)
        }
    }
}