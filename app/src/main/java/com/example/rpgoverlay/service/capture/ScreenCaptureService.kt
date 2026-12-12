package com.example.rpgoverlay.service.capture

import android.app.Activity
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.rpgoverlay.R
import com.example.rpgoverlay.RPGOverlayApp

class ScreenCaptureService : Service() {

    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val NOTIFICATION_ID = 2001

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        @Volatile
        var instance: ScreenCaptureService? = null
            private set

        val isReady: Boolean
            get() = instance?.captureManager?.isManagerAlive() == true
    }

    private val binder = LocalBinder()
    private var mediaProjection: MediaProjection? = null
    var captureManager: ScreenCaptureManager? = null
        private set

    inner class LocalBinder : Binder() {
        fun getService(): ScreenCaptureService = this@ScreenCaptureService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val notification = createNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            if (intent == null) {
                stopSelf()
                return START_NOT_STICKY
            }

            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_RESULT_DATA)
            }

            if (resultCode == Activity.RESULT_OK && resultData != null) {
                setupMediaProjection(resultCode, resultData)
            } else {
                stopSelf()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erro fatal em onStartCommand", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun setupMediaProjection(resultCode: Int, resultData: Intent) {
        try {
            captureManager?.release()
            captureManager = null

            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val newProjection = projectionManager.getMediaProjection(resultCode, resultData)

            if (newProjection != null) {
                mediaProjection = newProjection
                var newManager: ScreenCaptureManager? = null
                newManager = ScreenCaptureManager(
                    context = this,
                    mediaProjection = newProjection,
                    onStopCallback = {
                        if (captureManager === newManager) {
                            captureManager = null
                            mediaProjection = null
                            stopSelf()
                        }
                    }
                )
                captureManager = newManager
            } else {
                stopSelf()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exceção ao configurar MediaProjection", e)
            stopSelf()
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        runCatching { captureManager?.resize() }.onFailure { stopSelf() }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, RPGOverlayApp.CHANNEL_SCREEN_CAPTURE)
            .setContentTitle("Radar HDV · Captura Ativa")
            .setContentText("Leitura visual passiva (OCR) operando em memória")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            captureManager?.release()
            captureManager = null
            mediaProjection?.stop()
            mediaProjection = null
        } catch (_: Exception) {
        } finally {
            instance = null
        }
    }
}