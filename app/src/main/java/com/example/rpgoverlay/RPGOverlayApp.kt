package com.example.rpgoverlay

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.rpgoverlay.data.local.AppDatabase

class RPGOverlayApp : Application() {

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(this)
    }

    override fun onCreate() {
        super.onCreate()
        setupCrashLogger()
        createNotificationChannels()
    }

    private fun setupCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val stackTrace = Log.getStackTraceString(throwable)
                getSharedPreferences("crash_log", MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", stackTrace)
                    .commit()
            } catch (_: Exception) {
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val captureChannel = NotificationChannel(
                CHANNEL_SCREEN_CAPTURE,
                "Captura de Tela (OCR)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Canal de serviço para captura e leitura de itens do mercado"
            }

            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY,
                "Janela Flutuante",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantém o catálogo flutuante ativo sobre o jogo"
            }

            notificationManager.createNotificationChannel(captureChannel)
            notificationManager.createNotificationChannel(overlayChannel)
        }
    }

    companion object {
        const val CHANNEL_SCREEN_CAPTURE = "channel_screen_capture"
        const val CHANNEL_OVERLAY = "channel_overlay"
    }
}