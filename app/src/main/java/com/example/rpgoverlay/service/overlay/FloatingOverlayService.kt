package com.example.rpgoverlay.service.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.rpgoverlay.R
import com.example.rpgoverlay.RPGOverlayApp
import com.example.rpgoverlay.data.local.entity.BaseStatRange
import com.example.rpgoverlay.data.local.entity.MarketItemEntity
import com.example.rpgoverlay.data.local.entity.MarketListingEntity
import com.example.rpgoverlay.data.local.entity.MarketPriceEntity
import com.example.rpgoverlay.data.local.entity.UniqueStatValue
import com.example.rpgoverlay.data.ocr.CalibrationConfig
import com.example.rpgoverlay.data.ocr.CalibrationTarget
import com.example.rpgoverlay.data.ocr.HdvCategoryListParser
import com.example.rpgoverlay.data.ocr.HdvCategoryListResult
import com.example.rpgoverlay.data.ocr.HdvItemCapture
import com.example.rpgoverlay.data.ocr.HdvPriceParser
import com.example.rpgoverlay.data.ocr.ParsedEffectStat
import com.example.rpgoverlay.data.ocr.WindowFrameDetector
import com.example.rpgoverlay.service.capture.ScreenCaptureService
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.mlkit.vision.text.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class FloatingOverlayService : Service() {

    companion object {
        private const val TAG = "FloatingOverlayService"
        private const val NOTIFICATION_ID = 1001
        const val DEFAULT_SCAN_INTERVAL_MS = 300L

        const val ACTION_REFRESH_DEV_MODE = "com.example.rpgoverlay.ACTION_REFRESH_DEV_MODE"
        const val ACTION_REFRESH_SETTINGS = "com.example.rpgoverlay.ACTION_REFRESH_SETTINGS"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var windowParams: WindowManager.LayoutParams
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val gson = Gson()

    private var isMinimized = false
    private var isScanningNow = false
    private var autoLoopJob: Job? = null
    private var scanIntervalMs: Long = DEFAULT_SCAN_INTERVAL_MS

    private val sessionRegisteredListKeys = HashSet<String>()

    private var activeItemId: Long? = null
    private val sessionCollectedPrices = LinkedHashSet<Pair<Int, Long>>()

    private var activeListingId: Long? = null
    private var activeListingPrice: Long? = null
    private val activeListingStatsMap = LinkedHashMap<String, UniqueStatValue>()

    private var debugHighlightView: DebugHighlightView? = null
    private var debugWindowParams: WindowManager.LayoutParams? = null
    private var devModeEnabled = false
    private var touchDragMode = false
    private var editTarget = CalibrationTarget.ICON
    private var calibration = CalibrationConfig()
    private var lastDevPreviewBitmap: Bitmap? = null

    private val database by lazy { (applicationContext as RPGOverlayApp).database }
    private val marketDao by lazy { database.marketDao() }

    private val windowFrameDetector = WindowFrameDetector()
    private val hdvPriceParser = HdvPriceParser()
    private val hdvCategoryListParser = HdvCategoryListParser()

    private var layoutMinimized: View? = null
    private var layoutExpanded: View? = null
    private var tvOverlayHeaderTitle: TextView? = null
    private var ivItemThumb: ImageView? = null
    private var tvItemName: TextView? = null
    private var tvItemLevel: TextView? = null
    private var tvPricesSummary: TextView? = null
    private var tvStatus: TextView? = null
    private var tvCatalogCount: TextView? = null

    private var layoutDevCalibration: View? = null
    private var btnTargetIcon: TextView? = null
    private var btnTargetHdv: TextView? = null
    private var btnTargetStats: TextView? = null
    private var btnTargetList: TextView? = null
    private var btnTargetPrices: TextView? = null
    private var btnToggleTouchDrag: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        isRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        calibration = CalibrationConfig.load(this)
        initOverlay()
        loadSettings()
        syncDebugOverlay()
        atualizarContadorCatalogo()
        startAutoScanLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (intent?.action == ACTION_REFRESH_DEV_MODE || intent?.action == ACTION_REFRESH_SETTINGS) {
            loadSettings()
            syncDebugOverlay()
        }

        return START_NOT_STICKY
    }

    private fun loadSettings() {
        val prefs = getSharedPreferences("dev_config", Context.MODE_PRIVATE)
        devModeEnabled = prefs.getBoolean("dev_mode_enabled", false)
        scanIntervalMs = prefs.getLong("scan_interval_ms", DEFAULT_SCAN_INTERVAL_MS).coerceIn(100L, 3000L)
        if (!devModeEnabled) touchDragMode = false
        updateDevUiState()
    }

    @SuppressLint("RtlHardcoded")
    private fun syncDebugOverlay() {
        if (devModeEnabled && debugHighlightView == null) {
            val view = DebugHighlightView(this).apply {
                isTouchEditMode = touchDragMode
                onCalibrationDrag = { target, dx, dy, isResize ->
                    applyCalibrationDelta(target, dx, dy, isResize, saveImmediately = false)
                }
                onCalibrationDragEnd = {
                    CalibrationConfig.save(this@FloatingOverlayService, calibration)
                    serviceScope.launch { if (!isScanningNow) executarCicloCaptura() }
                }
            }

            val params = buildDebugWindowParams(touchable = touchDragMode)
            try {
                windowManager.addView(view, params)
                debugHighlightView = view
                debugWindowParams = params
                bringMainOverlayToFront()
            } catch (e: Exception) {
                Log.e(TAG, "Erro ao adicionar DebugHighlightView", e)
            }
        } else if (!devModeEnabled && debugHighlightView != null) {
            try {
                windowManager.removeView(debugHighlightView)
            } catch (_: Exception) {}
            debugHighlightView = null
            debugWindowParams = null
        } else if (devModeEnabled && debugHighlightView != null) {
            debugHighlightView?.isTouchEditMode = touchDragMode
            debugWindowParams?.let { params ->
                val updated = buildDebugWindowParams(touchable = touchDragMode)
                params.flags = updated.flags
                try {
                    windowManager.updateViewLayout(debugHighlightView, params)
                    bringMainOverlayToFront()
                } catch (_: Exception) {}
            }
        }
    }

    private fun buildDebugWindowParams(touchable: Boolean): WindowManager.LayoutParams {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        var windowFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) {
            windowFlags = windowFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            flag,
            windowFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0.78f
        }
    }

    private fun bringMainOverlayToFront() {
        val ov = overlayView ?: return
        try {
            windowManager.removeViewImmediate(ov)
            windowManager.addView(ov, windowParams)
        } catch (_: Exception) {}
    }

    @SuppressLint("InflateParams")
    private fun initOverlay() {
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 80
        }

        val inflater = getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        overlayView = inflater.inflate(R.layout.overlay_window, null)

        setupViewBindings(overlayView!!)
        setupTouchAndDragListeners()

        windowManager.addView(overlayView, windowParams)
    }

    private fun setupViewBindings(root: View) {
        layoutMinimized = root.findViewById(R.id.layoutMinimized)
        layoutExpanded = root.findViewById(R.id.layoutExpanded)
        tvOverlayHeaderTitle = root.findViewById(R.id.tvOverlayHeaderTitle)
        ivItemThumb = root.findViewById(R.id.ivItemThumb)
        tvItemName = root.findViewById(R.id.tvItemName)
        tvItemLevel = root.findViewById(R.id.tvItemLevel)
        tvPricesSummary = root.findViewById(R.id.tvPricesSummary)
        tvStatus = root.findViewById(R.id.tvStatus)
        tvCatalogCount = root.findViewById(R.id.tvCatalogCount)

        layoutDevCalibration = root.findViewById(R.id.layoutDevCalibration)
        btnTargetIcon = root.findViewById(R.id.btnTargetIcon)
        btnTargetHdv = root.findViewById(R.id.btnTargetHdv)
        btnTargetStats = root.findViewById(R.id.btnTargetStats)
        btnTargetList = root.findViewById(R.id.btnTargetList)
        btnTargetPrices = root.findViewById(R.id.btnTargetPrices)
        btnToggleTouchDrag = root.findViewById(R.id.btnToggleTouchDrag)

        root.findViewById<View>(R.id.btnMinimize).setOnClickListener { toggleMinimize(true) }
        root.findViewById<View>(R.id.btnClose).setOnClickListener { stopSelf() }
        layoutMinimized?.setOnClickListener { toggleMinimize(false) }

        btnTargetIcon?.setOnClickListener { selectEditTarget(CalibrationTarget.ICON) }
        btnTargetHdv?.setOnClickListener { selectEditTarget(CalibrationTarget.HDV) }
        btnTargetStats?.setOnClickListener { selectEditTarget(CalibrationTarget.STATS) }
        btnTargetList?.setOnClickListener { selectEditTarget(CalibrationTarget.LIST) }
        btnTargetPrices?.setOnClickListener { selectEditTarget(CalibrationTarget.PRICES) }

        val step = 4
        root.findViewById<View>(R.id.btnNudgeLeft).setOnClickListener { nudgeCalibration(-step, 0, false) }
        root.findViewById<View>(R.id.btnNudgeRight).setOnClickListener { nudgeCalibration(step, 0, false) }
        root.findViewById<View>(R.id.btnNudgeUp).setOnClickListener { nudgeCalibration(0, -step, false) }
        root.findViewById<View>(R.id.btnNudgeDown).setOnClickListener { nudgeCalibration(0, step, false) }

        root.findViewById<View>(R.id.btnShrinkW).setOnClickListener { nudgeCalibration(-step, 0, true) }
        root.findViewById<View>(R.id.btnGrowW).setOnClickListener { nudgeCalibration(step, 0, true) }
        root.findViewById<View>(R.id.btnShrinkH).setOnClickListener { nudgeCalibration(0, -step, true) }
        root.findViewById<View>(R.id.btnGrowH).setOnClickListener { nudgeCalibration(0, step, true) }

        btnToggleTouchDrag?.setOnClickListener {
            touchDragMode = !touchDragMode
            syncDebugOverlay()
            updateDevUiState()
        }

        root.findViewById<View>(R.id.btnResetCalibration).setOnClickListener {
            calibration = CalibrationConfig.reset(this)
            tvStatus?.text = "↺ Calibração resetada para 0px."
            serviceScope.launch { if (!isScanningNow) executarCicloCaptura() }
        }
    }

    private fun selectEditTarget(target: CalibrationTarget) {
        editTarget = target
        updateDevUiState()
        serviceScope.launch { if (!isScanningNow) executarCicloCaptura() }
    }

    private fun nudgeCalibration(dx: Int, dy: Int, isResize: Boolean) {
        applyCalibrationDelta(editTarget, dx, dy, isResize, saveImmediately = true)
        serviceScope.launch { if (!isScanningNow) executarCicloCaptura() }
    }

    private fun applyCalibrationDelta(
        target: CalibrationTarget,
        dx: Int,
        dy: Int,
        isResize: Boolean,
        saveImmediately: Boolean
    ) {
        calibration = when (target) {
            CalibrationTarget.ICON -> {
                if (isResize) {
                    calibration.copy(
                        iconWidthOffset = calibration.iconWidthOffset + dx,
                        iconHeightOffset = calibration.iconHeightOffset + dy
                    )
                } else {
                    calibration.copy(
                        iconOffsetX = calibration.iconOffsetX + dx,
                        iconOffsetY = calibration.iconOffsetY + dy
                    )
                }
            }
            CalibrationTarget.HDV -> {
                if (isResize) {
                    calibration.copy(
                        hdvRightOffset = calibration.hdvRightOffset + dx,
                        hdvBottomOffset = calibration.hdvBottomOffset + dy
                    )
                } else {
                    calibration.copy(
                        hdvLeftOffset = calibration.hdvLeftOffset + dx,
                        hdvRightOffset = calibration.hdvRightOffset + dx,
                        hdvTopOffset = calibration.hdvTopOffset + dy,
                        hdvBottomOffset = calibration.hdvBottomOffset + dy
                    )
                }
            }
            CalibrationTarget.STATS -> {
                if (isResize) {
                    calibration.copy(
                        statsRightOffset = calibration.statsRightOffset + dx,
                        statsBottomOffset = calibration.statsBottomOffset + dy
                    )
                } else {
                    calibration.copy(
                        statsLeftOffset = calibration.statsLeftOffset + dx,
                        statsTopOffset = calibration.statsTopOffset + dy,
                        statsBottomOffset = calibration.statsBottomOffset + dy
                    )
                }
            }
            CalibrationTarget.LIST -> {
                if (isResize) {
                    calibration.copy(
                        listIconSizeOffset = calibration.listIconSizeOffset + dx,
                        listBottomOffset = calibration.listBottomOffset + dy
                    )
                } else {
                    calibration.copy(
                        listIconOffsetX = calibration.listIconOffsetX + dx,
                        listIconOffsetY = calibration.listIconOffsetY + dy
                    )
                }
            }
            CalibrationTarget.PRICES -> {
                if (isResize) {
                    calibration.copy(
                        pricesKamasMinXOffset = calibration.pricesKamasMinXOffset + dx,
                        pricesBottomOffset = calibration.pricesBottomOffset + dy
                    )
                } else {
                    calibration.copy(
                        pricesKamasMinXOffset = calibration.pricesKamasMinXOffset + dx,
                        pricesTopOffset = calibration.pricesTopOffset + dy,
                        pricesBottomOffset = calibration.pricesBottomOffset + dy
                    )
                }
            }
        }
        if (saveImmediately) {
            CalibrationConfig.save(this, calibration)
        }
    }

    private fun updateDevUiState() {
        layoutDevCalibration?.visibility = if (devModeEnabled) View.VISIBLE else View.GONE
        tvOverlayHeaderTitle?.text = if (devModeEnabled) "Calibração · sem salvar" else "RADAR   ·   HDV"
        tvOverlayHeaderTitle?.setTextColor(if (devModeEnabled) Color.parseColor("#FFB74D") else Color.parseColor("#70E6C2"))

        val chips = listOf(
            btnTargetIcon to Pair(CalibrationTarget.ICON, "#FF4DFF"),
            btnTargetHdv to Pair(CalibrationTarget.HDV, "#00E5FF"),
            btnTargetStats to Pair(CalibrationTarget.STATS, "#64FFDA"),
            btnTargetList to Pair(CalibrationTarget.LIST, "#82B1FF"),
            btnTargetPrices to Pair(CalibrationTarget.PRICES, "#70E6C2")
        )
        for ((view, pair) in chips) {
            val selected = (editTarget == pair.first)
            view?.setBackgroundColor(Color.parseColor(if (selected) "#2B324D" else "#22263A"))
            view?.setTextColor(Color.parseColor(if (selected) pair.second else "#B6CDC8"))
        }

        btnToggleTouchDrag?.text = if (touchDragMode) "🖐️ Arrastar: ON" else "🖐️ Arrastar: OFF"
        btnToggleTouchDrag?.setBackgroundColor(Color.parseColor(if (touchDragMode) "#2E7D32" else "#283048"))
        btnToggleTouchDrag?.setTextColor(Color.parseColor(if (touchDragMode) "#FFFFFF" else "#70E6C2"))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchAndDragListeners() {
        val dragBar = overlayView?.findViewById<View>(R.id.headerDragBar)
        val touchListener = object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = windowParams.x
                        initialY = windowParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        windowParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        windowParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        try {
                            windowManager.updateViewLayout(overlayView, windowParams)
                        } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = abs(event.rawX - initialTouchX)
                        val dy = abs(event.rawY - initialTouchY)
                        if (dx < 12 && dy < 12) v.performClick()
                        return true
                    }
                }
                return false
            }
        }

        dragBar?.setOnTouchListener(touchListener)
        layoutMinimized?.setOnTouchListener(touchListener)
    }

    private fun toggleMinimize(minimize: Boolean) {
        isMinimized = minimize
        if (minimize) {
            layoutExpanded?.visibility = View.GONE
            layoutMinimized?.visibility = View.VISIBLE
            debugHighlightView?.visibility = View.GONE
        } else {
            layoutMinimized?.visibility = View.GONE
            layoutExpanded?.visibility = View.VISIBLE
            if (devModeEnabled) debugHighlightView?.visibility = View.VISIBLE
        }
    }

    private fun atualizarContadorCatalogo() {
        serviceScope.launch(Dispatchers.IO) {
            val total = marketDao.countItems()
            withContext(Dispatchers.Main) {
                tvCatalogCount?.text = "Itens salvos · $total"
            }
        }
    }

    private fun startAutoScanLoop() {
        autoLoopJob?.cancel()
        autoLoopJob = serviceScope.launch {
            delay(300)
            while (isActive) {
                if (!isMinimized && !isScanningNow) {
                    executarCicloCaptura()
                }
                delay(scanIntervalMs)
            }
        }
    }

    private fun getOverlayScreenRect(): Rect? {
        val view = overlayView ?: return null
        if (view.visibility != View.VISIBLE || view.width <= 0 || view.height <= 0) return null
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return Rect(loc[0] - 10, loc[1] - 10, loc[0] + view.width + 10, loc[1] + view.height + 10)
    }

    private suspend fun executarCicloCaptura() {
        if (isScanningNow) return
        val captureService = ScreenCaptureService.instance
        if (captureService == null || !ScreenCaptureService.isReady) {
            tvStatus?.text = "⚠️ Captura inativa! Abra o app principal e autorize a captura."
            return
        }

        isScanningNow = true
        try {
            val ignoreRect = getOverlayScreenRect()
            captureService.captureWithBitmap(null) { bitmap, visionText ->
                if (visionText.text.isBlank()) return@captureWithBitmap false
                processarTelaHdv(bitmap, visionText, ignoreRect)
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Falha na captura de item", e)
            tvStatus?.text = "Erro: ${e.localizedMessage}"
        } finally {
            isScanningNow = false
        }
    }

    private suspend fun processarTelaHdv(
        bitmap: Bitmap,
        visionText: Text,
        ignoreRect: Rect?
    ) = withContext(Dispatchers.IO) {
        val listFrame = windowFrameDetector.detectListWindowFrame(bitmap, visionText, ignoreRect)
        val listResult = hdvCategoryListParser.parseLeftItemList(
            visionText = visionText,
            ignoreRect = ignoreRect,
            forcedListBounds = listFrame?.rect,
            calibration = calibration
        )

        val detectedFrame = windowFrameDetector.detectMarketWindowFrame(
            bitmap = bitmap,
            visionText = visionText,
            ignoreRect = ignoreRect,
            calibration = calibration
        )
        val capture = hdvPriceParser.parseMarketItem(
            visionText = visionText,
            ignoreRect = ignoreRect,
            forcedBounds = detectedFrame?.rect,
            calibration = calibration
        )

        if (devModeEnabled) {
            atualizarSomenteVisualizacaoDev(
                bitmap = bitmap,
                listFrameRect = listFrame?.rect,
                listResult = listResult,
                hdvRect = detectedFrame?.rect,
                capture = capture,
                ignoreRect = ignoreRect
            )
            return@withContext
        }

        var novosDaLista = 0
        val categoriaAtual = listResult.categoria.orEmpty()
        if (categoriaAtual.isNotBlank() && listResult.itens.isNotEmpty()) {
            for (row in listResult.itens) {
                val sessionKey = "$categoriaAtual|${row.nome.lowercase()}"
                if (sessionRegisteredListKeys.contains(sessionKey)) continue

                val itemExistente = buscarOuAproximarItemLista(row.nome)
                if (itemExistente == null) {
                    val newId = gerarItemIdPorNome(row.nome)
                    val thumbPath = salvarIconeRecortado(bitmap, row.iconRect, newId).orEmpty()
                    marketDao.upsertItem(
                        MarketItemEntity(
                            id = newId,
                            nome = row.nome,
                            categoria = categoriaAtual,
                            nivel = 1,
                            imagePath = thumbPath,
                            atualizadoEm = System.currentTimeMillis()
                        )
                    )
                    novosDaLista++
                } else {
                    val faltaCategoria = itemExistente.categoria.isBlank()
                    val faltaImagem = itemExistente.imagePath.isBlank() || !File(itemExistente.imagePath).exists()
                    if (faltaCategoria || faltaImagem) {
                        val updatedPath = if (faltaImagem) {
                            salvarIconeRecortado(bitmap, row.iconRect, itemExistente.id).orEmpty()
                        } else {
                            itemExistente.imagePath
                        }
                        marketDao.upsertItem(
                            itemExistente.copy(
                                categoria = if (faltaCategoria) categoriaAtual else itemExistente.categoria,
                                imagePath = updatedPath
                            )
                        )
                    }
                }
                sessionRegisteredListKeys.add(sessionKey)
            }
        }

        val nomeLido = capture.nomeItem
        if (nomeLido.isNullOrBlank()) {
            val totalItens = marketDao.countItems()
            withContext(Dispatchers.Main) {
                tvCatalogCount?.text = "Itens salvos · $totalItens"
                tvStatus?.text = when {
                    novosDaLista > 0 -> "✓ $categoriaAtual: +$novosDaLista item(ns) cadastrado(s)!"
                    categoriaAtual.isNotBlank() -> "⚡ Seção '$categoriaAtual' (role a lista ou abra um item)"
                    else -> "⚡ Abra uma seção do Mercado (HDV) (${scanIntervalMs}ms)."
                }
                if (categoriaAtual.isNotBlank() && tvItemName?.text == "Aguardando item...") {
                    tvItemName?.text = categoriaAtual
                    tvItemLevel?.text = "Seção do Mercado"
                }
            }
            return@withContext
        }

        val existente = buscarOuAproximarItem(nomeLido, capture.nivel)
        val nomeFinal = existente?.nome ?: nomeLido
        val itemId = existente?.id ?: gerarItemIdPorNome(nomeFinal)

        val switchedItem = (activeItemId != itemId)
        if (switchedItem) {
            activeItemId = itemId
            sessionCollectedPrices.clear()
            activeListingId = null
            activeListingPrice = null
            activeListingStatsMap.clear()
        }

        val novosPrecos = capture.precosLote
            .map { Pair(it.quantidadeLote, it.precoKamas) }
            .filter { pair -> sessionCollectedPrices.add(pair) }

        var imagePath = existente?.imagePath.orEmpty()
        if ((switchedItem || imagePath.isBlank() || !File(imagePath).exists()) && capture.iconRect != null) {
            val savedPath = salvarIconeRecortado(bitmap, capture.iconRect, itemId)
            if (!savedPath.isNullOrBlank()) {
                imagePath = savedPath
            }
        }

        var baseStatsList = parseBaseStatsJson(existente?.baseStatsJson.orEmpty())
        var baseStatsMudou = false
        if (!capture.isListingSelected && capture.stats.isNotEmpty()) {
            val merged = mergeBaseStats(baseStatsList, capture.stats)
            if (merged != baseStatsList) {
                baseStatsList = merged
                baseStatsMudou = true
            }
        }
        val baseStatsJsonFinal = if (baseStatsList.isNotEmpty()) gson.toJson(baseStatsList) else existente?.baseStatsJson.orEmpty()

        val pisoSessao = sessionCollectedPrices.minOfOrNull { it.second }
            ?: existente?.ultimoPrecoMinimo
            ?: 0L
        val mediaAtual = capture.precoMedioJogo
            ?: sessionCollectedPrices.firstOrNull { it.first == 1 }?.second
            ?: existente?.ultimoPrecoMedio
            ?: pisoSessao

        val categoriaFinal = categoriaAtual.ifBlank { existente?.categoria.orEmpty() }

        if (existente == null || switchedItem || novosPrecos.isNotEmpty() || baseStatsMudou ||
            (categoriaFinal.isNotBlank() && existente.categoria != categoriaFinal)
        ) {
            marketDao.upsertItem(
                MarketItemEntity(
                    id = itemId,
                    nome = nomeFinal,
                    categoria = categoriaFinal,
                    nivel = capture.nivel,
                    imagePath = imagePath,
                    baseStatsJson = baseStatsJsonFinal,
                    ultimoPrecoMinimo = pisoSessao,
                    ultimoPrecoMedio = mediaAtual,
                    atualizadoEm = System.currentTimeMillis()
                )
            )

            if (novosPrecos.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val priceEntities = novosPrecos.map { (lote, preco) ->
                    MarketPriceEntity(
                        itemId = itemId,
                        quantidadeLote = lote,
                        precoKamas = preco,
                        dataHora = now
                    )
                }
                marketDao.insertPrices(priceEntities)
            }
        }

        var listingSavedCount = 0
        var listingQuality = 0f
        if (capture.isListingSelected && capture.selectedListingPrice != null && capture.stats.isNotEmpty()) {
            val precoAnuncio = capture.selectedListingPrice

            val conflito = hasStatConflict(activeListingStatsMap, capture.stats)
            if (activeListingPrice != precoAnuncio || conflito) {
                activeListingId = null
                activeListingPrice = precoAnuncio
                activeListingStatsMap.clear()
            }

            for (st in capture.stats) {
                val key = st.nome.lowercase().trim()
                activeListingStatsMap[key] = UniqueStatValue(nome = st.nome, valor = st.max)
            }

            val statsSnapshot = activeListingStatsMap.values.toList()

            if (activeListingId == null) {
                val existentesDoItem = marketDao.getListingsForItem(itemId).filter { it.precoKamas == precoAnuncio }
                val jaCompativel = existentesDoItem.firstOrNull { existingListing ->
                    val existingStats = parseUniqueStatsJson(existingListing.statsJson)
                    isCompatibleSubset(existingStats, statsSnapshot)
                }
                if (jaCompativel != null) {
                    for (ex in parseUniqueStatsJson(jaCompativel.statsJson)) {
                        val key = ex.nome.lowercase().trim()
                        if (!activeListingStatsMap.containsKey(key)) {
                            activeListingStatsMap[key] = ex
                        }
                    }
                    activeListingId = jaCompativel.id
                }
            }

            val listaMescladaFinal = activeListingStatsMap.values.toList()
            listingQuality = calcularQualidadeAnuncio(listaMescladaFinal, baseStatsList)
            val jsonFinal = gson.toJson(listaMescladaFinal)
            listingSavedCount = listaMescladaFinal.size

            val entity = MarketListingEntity(
                id = activeListingId ?: 0L,
                itemId = itemId,
                nomeItem = nomeFinal,
                precoKamas = precoAnuncio,
                statsJson = jsonFinal,
                qualidadePercentual = listingQuality,
                atualizadoEm = System.currentTimeMillis()
            )
            activeListingId = marketDao.upsertListing(entity)
        } else if (!capture.isListingSelected) {
            activeListingId = null
            activeListingPrice = null
            activeListingStatsMap.clear()
        }

        val totalItens = marketDao.countItems()
        val totalAnunciosItem = marketDao.getListingsForItem(itemId).size
        val thumbBitmap = if (imagePath.isNotBlank() && File(imagePath).exists()) {
            BitmapFactory.decodeFile(imagePath)
        } else null

        val ordenadosSessao = sessionCollectedPrices
            .sortedWith(compareBy({ it.first }, { it.second }))

        val resumoPrecos = if (capture.isListingSelected && capture.selectedListingPrice != null) {
            val qualText = if (listingQuality > 0f) " • Qual.: %.0f%%".format(listingQuality) else ""
            "🏷️ Único: %,d k (%d caract.%s)".format(capture.selectedListingPrice, listingSavedCount, qualText)
        } else if (ordenadosSessao.isNotEmpty()) {
            val todosMesmoLote = ordenadosSessao.all { it.first == 1 }
            if (todosMesmoLote) {
                "x1: " + ordenadosSessao.joinToString(" | ") { "%,d k".format(it.second) }
            } else {
                ordenadosSessao.joinToString(" | ") { "x${it.first}: %,d k".format(it.second) }
            }
        } else if (pisoSessao > 0L) {
            "Último piso: %,d k | Média: %,d k".format(pisoSessao, mediaAtual)
        } else {
            "Sem preços na tela (salvo com imagem)"
        }

        val statusTexto = when {
            novosDaLista > 0 -> "✓ +$novosDaLista da lista | Base: ${baseStatsList.size} caract."
            capture.isListingSelected -> "✓ Anúncio único salvo ($listingSavedCount caract. | $totalAnunciosItem no item)"
            baseStatsMudou -> "✓ Base atualizada (${baseStatsList.size} caract.)!"
            novosPrecos.isNotEmpty() -> "✓ +${novosPrecos.size} preço(s) | Base: ${baseStatsList.size} caract."
            else -> "⚡ Base: ${baseStatsList.size} caract. | Únicos: $totalAnunciosItem | ${scanIntervalMs}ms"
        }

        withContext(Dispatchers.Main) {
            tvItemName?.text = nomeFinal
            tvItemLevel?.text = if (categoriaFinal.isNotBlank()) "Nív. ${capture.nivel} • $categoriaFinal" else "Nív. ${capture.nivel}"
            tvPricesSummary?.text = resumoPrecos
            tvCatalogCount?.text = "📦 Catálogo: $totalItens | Únicos: $totalAnunciosItem"
            tvStatus?.text = statusTexto
            if (thumbBitmap != null) {
                ivItemThumb?.setImageBitmap(thumbBitmap)
            }
        }
    }

    private suspend fun atualizarSomenteVisualizacaoDev(
        bitmap: Bitmap,
        listFrameRect: Rect?,
        listResult: HdvCategoryListResult,
        hdvRect: Rect?,
        capture: HdvItemCapture,
        ignoreRect: Rect?
    ) {
        val debugBoxes = mutableListOf<DebugBox>()
        if (ignoreRect != null) debugBoxes.add(DebugBox(ignoreRect, "", Color.RED))

        val listColor = Color.parseColor("#82B1FF")
        if (listFrameRect != null) debugBoxes.add(DebugBox(listFrameRect, "", Color.parseColor("#448AFF")))
        listResult.categoriaRect?.let { debugBoxes.add(DebugBox(it, "", listColor)) }
        if (editTarget == CalibrationTarget.LIST) {
            listResult.listRegionRect?.let { debugBoxes.add(DebugBox(it, "", Color.parseColor("#448AFF"))) }
        }
        listResult.itens.forEach { row ->
            debugBoxes.add(DebugBox(row.iconRect, "", listColor))
            debugBoxes.add(DebugBox(row.nomeRect, "", listColor))
        }

        if (hdvRect != null) debugBoxes.add(DebugBox(hdvRect, "", Color.CYAN))
        capture.nomeRect?.let { debugBoxes.add(DebugBox(it, "", Color.GREEN)) }
        capture.iconRect?.let { debugBoxes.add(DebugBox(it, "", Color.MAGENTA)) }
        if (editTarget == CalibrationTarget.STATS) {
            capture.statsRegionRect?.let { debugBoxes.add(DebugBox(it, "", Color.parseColor("#64FFDA"))) }
        }
        capture.stats.forEach { stat ->
            debugBoxes.add(DebugBox(stat.rect, "", Color.parseColor("#64FFDA")))
        }
        capture.unmatchedStatLines.forEach { (_, rect) ->
            debugBoxes.add(DebugBox(rect, "", Color.parseColor("#FFA500")))
        }
        if (editTarget == CalibrationTarget.PRICES) {
            capture.pricesRegionRect?.let { debugBoxes.add(DebugBox(it, "", Color.parseColor("#70E6C2"))) }
        }
        capture.precosRects.forEach { (_, rect) ->
            debugBoxes.add(DebugBox(rect, "", Color.YELLOW))
        }
        capture.selectedButtonRect?.let {
            debugBoxes.add(DebugBox(it, "", Color.GREEN))
        }

        val targetRect = when (editTarget) {
            CalibrationTarget.ICON -> capture.iconRect
            CalibrationTarget.HDV -> hdvRect
            CalibrationTarget.STATS -> capture.statsRegionRect
            CalibrationTarget.LIST -> listResult.itens.firstOrNull()?.iconRect ?: listResult.listRegionRect ?: listFrameRect
            CalibrationTarget.PRICES -> capture.pricesRegionRect
        }

        val previewRect = if (editTarget == CalibrationTarget.LIST) {
            listResult.itens.firstOrNull()?.iconRect ?: capture.iconRect
        } else {
            capture.iconRect ?: listResult.itens.firstOrNull()?.iconRect
        }
        val previewThumb = previewRect?.let { recortarPreviewEmMemoria(bitmap, it) }

        val totalBanco = marketDao.countItems()
        val secaoStr = listResult.categoria ?: "-"
        val nomeMostrar = capture.nomeItem ?: listResult.categoria ?: "Nenhum item válido aberto"
        val modoStr = if (capture.isListingSelected) "ÚNICO (${capture.selectedListingPrice}k)" else "BASE"
        val hud = "DEV (SEM SALVAR) | Seção: $secaoStr (${listResult.itens.size}) | $nomeMostrar [$modoStr] | ${scanIntervalMs}ms"

        val resumoPrecosDev = if (capture.precosLote.isNotEmpty()) {
            capture.precosLote.joinToString(" | ") { "x${it.quantidadeLote}: %,d k".format(it.precoKamas) }
        } else {
            "Lista: ${listResult.itens.size} itens | Caract: ${capture.stats.size}"
        }

        withContext(Dispatchers.Main) {
            debugHighlightView?.updateDebugState(debugBoxes, hud, editTarget, targetRect)
            tvItemName?.text = nomeMostrar
            tvItemLevel?.text = if (capture.nomeItem != null) {
                "Nív. ${capture.nivel} • $secaoStr • [DEV]"
            } else {
                "Seção: $secaoStr (${listResult.itens.size} na tela)"
            }
            tvPricesSummary?.text = resumoPrecosDev
            tvCatalogCount?.text = "📦 Catálogo (inalterado): $totalBanco"
            tvStatus?.text = "🛠️ Alvo: ${editTarget.label} | Modo Dev não grava registros."
            if (previewThumb != null) {
                val oldPreview = lastDevPreviewBitmap
                lastDevPreviewBitmap = previewThumb
                ivItemThumb?.setImageBitmap(previewThumb)
                oldPreview?.let { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    private fun recortarPreviewEmMemoria(screenBitmap: Bitmap, rect: Rect): Bitmap? {
        val left = rect.left.coerceIn(0, screenBitmap.width - 1)
        val top = rect.top.coerceIn(0, screenBitmap.height - 1)
        val right = rect.right.coerceIn(left + 1, screenBitmap.width)
        val bottom = rect.bottom.coerceIn(top + 1, screenBitmap.height)
        val w = right - left
        val h = bottom - top
        if (w < 24 || h < 24) return null

        var cropped: Bitmap? = null
        return try {
            cropped = Bitmap.createBitmap(screenBitmap, left, top, w, h)
            Bitmap.createScaledBitmap(cropped, 120, 120, true)
        } catch (_: Exception) {
            null
        } finally {
            cropped?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun mergeBaseStats(
        existing: List<BaseStatRange>,
        scanned: List<ParsedEffectStat>
    ): List<BaseStatRange> {
        val map = LinkedHashMap<String, BaseStatRange>()
        for (item in existing) {
            map[item.nome.lowercase().trim()] = item
        }
        for (st in scanned) {
            val key = st.nome.lowercase().trim()
            val cur = map[key]
            if (cur == null) {
                map[key] = BaseStatRange(nome = st.nome, min = st.min, max = st.max)
            } else {
                map[key] = BaseStatRange(
                    nome = cur.nome,
                    min = minOf(cur.min, st.min),
                    max = maxOf(cur.max, st.max)
                )
            }
        }
        return map.values.toList()
    }

    private fun hasStatConflict(
        currentMap: Map<String, UniqueStatValue>,
        scanned: List<ParsedEffectStat>
    ): Boolean {
        for (st in scanned) {
            val existing = currentMap[st.nome.lowercase().trim()]
            if (existing != null && existing.valor != st.max) {
                return true
            }
        }
        return false
    }

    private fun isCompatibleSubset(
        stored: List<UniqueStatValue>,
        current: List<UniqueStatValue>
    ): Boolean {
        if (stored.isEmpty() || current.isEmpty()) return false
        val storedMap = stored.associateBy { it.nome.lowercase().trim() }
        var matches = 0
        for (c in current) {
            val s = storedMap[c.nome.lowercase().trim()] ?: return false
            if (s.valor != c.valor) return false
            matches++
        }
        return matches == current.size && matches >= minOf(4, stored.size)
    }

    private fun calcularQualidadeAnuncio(
        uniqueStats: List<UniqueStatValue>,
        baseStats: List<BaseStatRange>
    ): Float {
        if (uniqueStats.isEmpty() || baseStats.isEmpty()) return 0f
        val baseMap = baseStats.associateBy { it.nome.lowercase().trim() }
        var sumRatio = 0.0
        var count = 0

        for (u in uniqueStats) {
            val base = baseMap[u.nome.lowercase().trim()] ?: continue
            if (base.max <= 0) continue
            val ratio = if (base.max > base.min) {
                (u.valor - base.min).toDouble() / (base.max - base.min).toDouble()
            } else {
                if (u.valor >= base.max) 1.0 else 0.0
            }
            sumRatio += ratio.coerceIn(0.0, 1.5)
            count++
        }

        return if (count > 0) ((sumRatio / count) * 100.0).toFloat() else 0f
    }

    private fun parseBaseStatsJson(json: String): List<BaseStatRange> {
        if (json.isBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<BaseStatRange>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseUniqueStatsJson(json: String): List<UniqueStatValue> {
        if (json.isBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<UniqueStatValue>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun salvarIconeRecortado(screenBitmap: Bitmap, rect: Rect, itemId: Long): String? {
        val left = rect.left.coerceIn(0, screenBitmap.width - 1)
        val top = rect.top.coerceIn(0, screenBitmap.height - 1)
        val right = rect.right.coerceIn(left + 1, screenBitmap.width)
        val bottom = rect.bottom.coerceIn(top + 1, screenBitmap.height)
        val w = right - left
        val h = bottom - top
        if (w < 24 || h < 24) return null

        var cropped: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            cropped = Bitmap.createBitmap(screenBitmap, left, top, w, h)
            scaled = Bitmap.createScaledBitmap(cropped, 160, 160, true)

            val dir = File(filesDir, "item_icons")
            if (!dir.exists()) dir.mkdirs()

            val file = File(dir, "$itemId.png")
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            file.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao salvar ícone do item $itemId", e)
            null
        } finally {
            scaled?.let { if (!it.isRecycled) it.recycle() }
            cropped?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private suspend fun buscarOuAproximarItemLista(nomeLido: String): MarketItemEntity? {
        marketDao.getItemByExactName(nomeLido)?.let { return it }
        if (nomeLido.length < 8) return null
        val alvo = nomeLido.lowercase().trim()
        return marketDao.getAllItems().firstOrNull {
            levenshtein(it.nome.lowercase().trim(), alvo) <= 1
        }
    }

    private suspend fun buscarOuAproximarItem(nomeLido: String, nivelLido: Int): MarketItemEntity? {
        marketDao.getItemByExactName(nomeLido)?.let { return it }
        if (nomeLido.length < 5) return null

        val alvo = nomeLido.lowercase().trim()
        val todos = marketDao.getAllItems()

        if (alvo.length >= 7) {
            todos.firstOrNull { levenshtein(it.nome.lowercase().trim(), alvo) <= 2 }?.let { return it }
        }

        if (alvo.length >= 6) {
            todos.firstOrNull { existing ->
                val exLower = existing.nome.lowercase().trim()
                existing.nivel == nivelLido && exLower.endsWith(alvo) && exLower.length > alvo.length
            }?.let { return it }
        }

        return null
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) prev else 1 + minOf(prev, dp[j], dp[j - 1])
                prev = temp
            }
        }
        return dp[b.length]
    }

    private fun gerarItemIdPorNome(nome: String): Long {
        return ((nome.lowercase().trim().hashCode().toLong()) and 0x7FFFFFFFL).coerceAtLeast(1L)
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, RPGOverlayApp.CHANNEL_OVERLAY)
            .setContentTitle("Radar HDV · Catálogo HDV")
            .setContentText("Registrando seções, itens, características e anúncios")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        autoLoopJob?.cancel()
        serviceScope.cancel()
        lastDevPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }
        lastDevPreviewBitmap = null
        debugHighlightView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        debugHighlightView = null
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        overlayView = null
    }
}