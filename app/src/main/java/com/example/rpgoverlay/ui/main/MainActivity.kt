package com.example.rpgoverlay.ui.main

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.*
import com.example.rpgoverlay.RPGOverlayApp
import com.example.rpgoverlay.service.capture.ScreenCaptureService
import com.example.rpgoverlay.service.overlay.FloatingOverlayService

class MainActivity : ComponentActivity() {
    private var notification by mutableLongStateOf(0)
    private val projection = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            startForegroundService(Intent(this, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data))
            FloatingOverlayService.start(this)
        }
    }
    private val overlay = registerForActivityResult(StartActivityForResult()) {
        if (Settings.canDrawOverlays(this)) startReading()
    }

    private fun startReading() {
        when {
            !Settings.canDrawOverlays(this) -> overlay.launch(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            !ScreenCaptureService.isReady -> projection.launch(
                getSystemService(MediaProjectionManager::class.java).let { manager ->
                    if (android.os.Build.VERSION.SDK_INT >= 34) manager.createScreenCaptureIntent(
                        android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                    else manager.createScreenCaptureIntent()
                })
            else -> FloatingOverlayService.start(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.isRadarUpdate(this)) notification = System.nanoTime()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.isRadarUpdate(this)) notification = System.nanoTime()
        val database = (application as RPGOverlayApp).database
        setContent {
            Radar(database, notification, ::startReading) {
                FloatingOverlayService.stop(this)
                stopService(Intent(this, ScreenCaptureService::class.java))
            }
        }
    }
}
