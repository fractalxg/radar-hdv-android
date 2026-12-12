package com.example.rpgoverlay.service.overlay

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.view.WindowManager.LayoutParams
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.example.rpgoverlay.R
import com.example.rpgoverlay.RPGOverlayApp
import com.example.rpgoverlay.domain.Area
import com.example.rpgoverlay.domain.Box
import com.example.rpgoverlay.service.capture.ScreenCaptureService
import kotlinx.coroutines.*
import java.util.UUID
import kotlin.math.roundToInt

class FloatingOverlayService : Service() {
    companion object {
        const val ACTION_REFRESH_SETTINGS = "radar.settings"
        @Volatile var isRunning = false
            private set
        fun start(context: Context) {
            context.startForegroundService(Intent(context, FloatingOverlayService::class.java))
        }
        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }

    private val store by lazy { AreaStore(this) }
    private var snapshot = false
    private var frozen = false
    private val areas = mutableListOf<Area>()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val mint = 0xFF71F1C8.toInt()
    private val ink = 0xFF101D24.toInt()
    private val gray = 0xFFB6CAD0.toInt()
    private val slate = 0xFF233640.toInt()
    private val peach = 0xFFFFB990.toInt()
    private val params = LayoutParams(0, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
    }
    private lateinit var panel: LinearLayout
    private var editor: AreaEditor? = null
    private var screen = Point()
    private var draft: Area? = null
    private var reading = false
    private var mini = false
    private var paused = false
    private var deleting: String? = null
    private var revision = 0
    private var interval = 500L
    private val results = mutableListOf<ResultRow>()
    private data class ResultRow(val area: Area, val image: ImageView, val label: TextView)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun background(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        startForeground(1001, Notification.Builder(this, RPGOverlayApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Radar HDV · Painel flutuante")
            .setContentText("Abra o Radar para encerrar a sessão.")
            .setContentIntent(PendingIntent.getActivity(this, 11, packageManager.getLaunchIntentForPackage(packageName)!!,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        updateSize()
        areas.addAll(store.load())
        reading = areas.isNotEmpty()
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = background(ink,20)
            setPadding(dp(10),dp(6),dp(10),dp(10))
        }
        params.x = dp(12)
        params.y = dp(32)
        wm.addView(panel,params)
        isRunning = true
        render()
        scope.launch { scan() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        interval = getSharedPreferences("dev_config", MODE_PRIVATE).getLong("scan_interval_ms",500L)
            .coerceIn(150,3000)
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun updateSize() {
        if (Build.VERSION.SDK_INT >= 30) {
            val bounds = wm.maximumWindowMetrics.bounds
            screen = Point(bounds.width(),bounds.height())
        } else wm.defaultDisplay.getRealSize(screen)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val old = screen
        updateSize()
        if (old == screen) return
        removeEditor()
        params.x = dp(12)
        params.y = dp(24)
        draft = null
        render()
    }

    private fun LinearLayout.row(): LinearLayout = LinearLayout(context).also {
        it.gravity = Gravity.CENTER_VERTICAL
        addView(it, -1, -2)
    }

    private fun LinearLayout.caption(value: String, color: Int = gray, size: Int = 13): TextView =
        TextView(context).also {
            it.text = value
            it.setTextColor(color)
            it.textSize = size.toFloat()
            it.setPadding(dp(5),dp(5),dp(5),dp(5))
            addView(it, -1, -2)
        }

    private fun LinearLayout.action(value: String, active: Boolean = false, click: () -> Unit): TextView {
        val view = caption(value, if (active) ink else Color.WHITE, 14)
        view.background = background(if (active) mint else slate, 12)
        view.gravity = Gravity.CENTER
        view.minHeight = dp(42)
        view.layoutParams = LinearLayout.LayoutParams(if (orientation == LinearLayout.HORIZONTAL) 0 else -1,
            -2, if (orientation == LinearLayout.HORIZONTAL) 1f else 0f).apply { setMargins(dp(2),dp(3),dp(2),dp(3)) }
        view.setOnClickListener { click() }
        return view
    }

    private fun drag(view: View) {
        var x = 0f
        var y = 0f
        var moved = false
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = e.rawX - params.x
                    y = e.rawY - params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val nx = (e.rawX-x).toInt()
                    val ny = (e.rawY-y).toInt()
                    if (moved || kotlin.math.abs(nx-params.x)+kotlin.math.abs(ny-params.y) > dp(5)) {
                        moved = true
                        params.x = nx.coerceIn(0,(screen.x-panel.width).coerceAtLeast(0))
                        params.y = ny.coerceIn(0,(screen.y-panel.height).coerceAtLeast(0))
                        if (!frozen) revision++
                        wm.updateViewLayout(panel,params)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) v.performClick()
            }
            true
        }
    }

    private fun render(keepPosition: Boolean = false) {
        val offset = if (keepPosition) (panel.findViewWithTag<ScrollView>("body")?.scrollY ?: 0) else 0
        revision++
        frozen = false
        snapshot = false
        results.clear()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(panel.windowToken,0)
        params.flags = params.flags or LayoutParams.FLAG_NOT_FOCUSABLE
        panel.removeAllViews()
        params.width = minOf(dp(if (mini) 84 else if (editor != null) 265 else 322),screen.x-dp(8))
        params.height = LayoutParams.WRAP_CONTENT
        if (mini) {
            drag(panel.action("◎", true) { mini = false; render() })
        } else if (editor == null) {
            val bar = panel.row()
            val handle = bar.caption("⠿   RADAR  /  HDV",mint,15)
            handle.layoutParams = LinearLayout.LayoutParams(0,dp(44),3.5f)
            handle.gravity = Gravity.CENTER_VERTICAL
            drag(handle)
            bar.action("−") { mini = true; render() }.contentDescription = "Recolher"
            bar.action("×") { stopSelf() }.contentDescription = "Encerrar captura"
            val tabs = panel.row()
            tabs.action("Áreas",!reading) { reading = false; render() }
            tabs.action("Leitura",reading) { reading = true; render() }
            val scroll = ScrollView(this).apply { tag = "body" }
            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            scroll.addView(body)
            if (offset > 0) scroll.post { scroll.scrollTo(0,offset) }
            panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
            params.height = minOf(dp(546), (screen.y-dp(76)).coerceAtLeast(dp(220)))
            if (reading) {
                if (areas.isEmpty()) {
                    body.caption("Salve uma área para iniciar a leitura.")
                    body.action("Criar área",true) { reading = false; newArea() }
                } else {
                    body.action(if (paused) "Retomar leitura" else "Pausar leitura") { paused = !paused; render() }
                    areas.forEach { a ->
                        body.caption(a.name, mint, 17)
                        if (a.matches(screen.x,screen.y)) {
                            body.preview(a)
                            body.action("Calibrar") { edit(a) }
                        } else body.caption("Gire a tela para a orientação original.",peach)
                    }
                }
            } else {
                draft?.let { body.form(it) } ?: run {
                    body.action("+  Criar área",true) { newArea() }
                    if (areas.isEmpty()) body.caption("Dê um nome a cada informação e marque onde ela aparece na tela.")
                    areas.forEach { a ->
                        body.caption(a.name, mint,17)
                        body.caption((if (a.text) "Texto" else "Imagem") +
                            "  ·  " + a.box.w + " × " + a.box.h + " px  ·  " +
                            if (a.width > a.height) "Paisagem" else "Retrato")
                        val row = body.row()
                        if (deleting == a.id) {
                            row.action("Cancelar") { deleting = null; render() }
                            row.action("Excluir área") {
                                save(areas.filter { it.id != a.id })
                                deleting = null
                                render()
                            }.setTextColor(peach)
                        } else {
                            row.action("Editar") {
                                if (a.matches(screen.x,screen.y)) edit(a)
                                else notice("Gire a tela para editar esta área.")
                            }
                            row.action("Excluir") { deleting = a.id; render() }
                        }
                    }
                }
            }
        }
        params.x = params.x.coerceIn(0,(screen.x-params.width).coerceAtLeast(0))
        params.y = params.y.coerceIn(0,(screen.y-params.height.coerceAtLeast(dp(90))-dp(36)).coerceAtLeast(0))
        wm.updateViewLayout(panel,params)
    }

    private fun save(next: List<Area>) {
        store.save(next)
        areas.clear()
        areas.addAll(next)
    }
    private fun notice(s: String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun newArea() {
        draft = Area(UUID.randomUUID().toString(),"",true,Box(0,0,0,0),screen.x,screen.y,false)
        deleting = null
        render()
    }
    private fun edit(a: Area) {
        draft = a.copy(box = a.bounds(screen.x,screen.y),width = screen.x,height = screen.y)
        reading = false
        deleting = null
        render()
    }

    private fun LinearLayout.form(a: Area) {
        val name = EditText(context).apply {
            hint = "Nome da área, ex. Preço"
            setHintTextColor(gray)
            setTextColor(Color.WHITE)
            textSize = 16f
            setSingleLine()
            setText(a.name)
            setSelection(text.length)
            background = background(slate,10)
            setPadding(dp(12),dp(12),dp(12),dp(12))
            isFocusableInTouchMode = false
            isFocusable = false
            setOnClickListener {
                params.flags = params.flags and LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                params.softInputMode = LayoutParams.SOFT_INPUT_ADJUST_PAN
                wm.updateViewLayout(panel,params)
                isFocusableInTouchMode = true
                requestFocus()
                postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(this,0) },150)
            }
            setOnEditorActionListener { _,_,_ -> render(); true }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    draft = draft?.copy(name = s.toString())
                }
            })
        }
        addView(name,-1,-2)
        fun change(value: Area) {
            draft = value.copy(name = name.text.toString())
            render(keepPosition = true)
        }
        row().apply {
            action("Texto OCR",a.text) { change(a.copy(text = true)) }
            action("Imagem",!a.text) { change(a.copy(text = false)) }
        }
        row().apply {
            action("Retângulo",!a.square) { change(a.copy(square = false)) }
            action("Quadrado",a.square) {
                val edge = minOf(a.box.w,a.box.h)
                change(a.copy(square = true, box = a.box.copy(w=edge,h=edge)))
            }
        }
        val b = a.box
        action(if (b.w == 0) "Desenhar na tela" else "Ajustar na tela",b.w == 0) { drawArea() }
        if (b.w > 0) {
            preview(a)
            caption("X " + b.x + "   Y " + b.y + "      " + b.w + " × " + b.h + " px", mint)
            fun adjust(x: Int = 0, y: Int = 0, w: Int = 0, h: Int = 0) {
                val maxW = screen.x-b.x
                val maxH = screen.y-b.y
                val edge = (b.w+w+h).coerceIn(8,minOf(maxW,maxH))
                val box = Box(b.x+x,b.y+y, if (a.square) edge else (b.w+w).coerceIn(8,maxW),
                    if (a.square) edge else (b.h+h).coerceIn(8,maxH))
                change(a.copy(box = box.fit(screen.x,screen.y)))
            }
            row().apply {
                action("←") { adjust(x=-1) }
                action("↑") { adjust(y=-1) }
                action("↓") { adjust(y=1) }
                action("→") { adjust(x=1) }
            }
            row().apply {
                action(if (a.square) "Lado −" else "L −") { adjust(w=-1) }
                action(if (a.square) "Lado +" else "L +") { adjust(w=1) }
                if (!a.square) {
                    action("A −") { adjust(h=-1) }
                    action("A +") { adjust(h=1) }
                }
            }
        }
        row().apply {
            action("Cancelar") { draft = null; render() }
            action("Salvar",true) {
                val title = name.text.toString().trim()
                when {
                    title.isEmpty() -> notice("Informe o nome da área.")
                    b.w == 0 -> notice("Desenhe uma área primeiro.")
                    areas.any { it.id != a.id && it.name.equals(title,true) } -> notice("Escolha outro nome.")
                    else -> {
                        save(areas.filter { it.id != a.id } + a.copy(name = title))
                        draft = null
                        reading = true
                        paused = false
                        render()
                    }
                }
            }
        }
    }

    private fun drawArea() {
        val a = draft ?: return
        var selection = a.box.takeIf { it.w > 0 }
        val dimensions = TextView(this)
        val layer = AreaEditor(this,a.square,selection) {
            selection = it
            dimensions.text = "⠿   " + it.w + " × " + it.h + " px"
        }
        val full = LayoutParams(-1,-1,LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT)
        wm.removeViewImmediate(panel)
        wm.addView(layer,full)
        editor = layer
        panel.removeAllViews()
        wm.addView(panel,params)
        render()
        dimensions.text = "⠿   Arraste para desenhar"
        dimensions.setTextColor(mint)
        dimensions.gravity = Gravity.CENTER
        panel.addView(dimensions,-1,dp(38))
        drag(dimensions)
        panel.row().apply {
            action("Cancelar") { removeEditor(); render() }
            action("Conferir",true) {
                val box = selection
                if (box == null) notice("Arraste na tela para marcar uma área.")
                else {
                    val clipped = box.fit(screen.x,screen.y)
                    if (clipped.w < 8 || clipped.h < 8) {
                        notice("Desenhe uma região maior.")
                        return@action
                    }
                    draft = a.copy(box = clipped)
                    removeEditor()
                    render()
                }
            }
        }
    }

    private fun removeEditor() {
        editor?.let { wm.removeViewImmediate(it) }
        editor = null
    }

    private fun LinearLayout.preview(area: Area) {
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            contentDescription = "Recorte de " + area.name
        }
        addView(image,-1,dp(if (area.text) 60 else 96))
        val label = caption(if (reading && paused) "Leitura pausada" else "Aguardando recorte…")
        results.add(ResultRow(area,image,label))
        if (!reading || !paused) {
            val button = action("Conferir sem painel") {
                if (frozen) {
                    render(keepPosition = true)
                } else {
                    snapshot = true
                    revision++
                }
            }
            button.tag = "snapshot"
        }
    }

    private suspend fun scan() {
        var missing = 0
        while (scope.isActive) {
            delay(when {
                !ScreenCaptureService.isReady -> 250L
                mini || results.isEmpty() || (reading && paused) -> 350L
                else -> interval
            })
            val manager = ScreenCaptureService.instance?.captureManager
            if (manager == null || !manager.isManagerAlive()) {
                if (++missing >= 16) {
                    notice("Captura encerrada. Abra o Radar para iniciar outra sessão.")
                    stopSelf()
                    return
                }
                continue
            }
            missing = 0
            if (mini || results.isEmpty() || (reading && paused)) {
                manager.drainFrames()
                continue
            }
            if (frozen) {
                manager.drainFrames()
                continue
            }
            val current = revision
            val rows = results.toList()
            val point = IntArray(2)
            panel.getLocationOnScreen(point)
            val overlay = Rect(point[0],point[1],point[0]+panel.width,point[1]+panel.height)
            val single = snapshot
            snapshot = false
            if (single) {
                manager.drainFrames()
                panel.visibility = View.INVISIBLE
            }
            val frame = try {
                if (single) delay(220)
                manager.frame()
            } finally {
                if (single) panel.visibility = View.VISIBLE
            }
            if (frame == null) {
                if (single) notice("Sem quadro disponível. Tente novamente.")
                continue
            }
            try {
                if (current != revision || frame.width != screen.x || frame.height != screen.y) continue
                if (single) {
                    frozen = true
                    rows.firstOrNull()?.let { row ->
                        val parent = row.label.parent as LinearLayout
                        for (i in 0 until parent.childCount) {
                            val child = parent.getChildAt(i)
                            if (child.tag == "snapshot") (child as TextView).text = "Prévia fixa · Voltar ao vivo"
                        }
                    }
                }
                for (result in rows) {
                    if (current != revision) break
                    val area = result.area
                    val b = area.bounds(frame.width,frame.height)
                    if (!single && overlay.intersects(b.x,b.y,b.x+b.w,b.y+b.h)) {
                        result.label.text = "Mova o painel ou confira sem ele."
                        result.image.setImageDrawable(null)
                        continue
                    }
                    try {
                        val crop = withContext(Dispatchers.Default) {
                            val cut = Bitmap.createBitmap(frame,b.x,b.y,b.w,b.h)
                            if (cut === frame) frame.copy(Bitmap.Config.ARGB_8888,false) else cut
                        }
                        val text = if (area.text) {
                            manager.read(crop).ifBlank { "Nenhum texto reconhecido" }
                        } else "Imagem   ·   " + b.w + " × " + b.h + " px"
                        if (current != revision) break
                        result.image.setImageBitmap(crop)
                        if (result.label.text.toString() != text) result.label.text = text
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        result.label.text = "Falha na leitura. Tentando novamente…"
                    }
                }
            } finally {
                frame.recycle()
            }
        }
    }

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        removeEditor()
        if (::panel.isInitialized && panel.isAttachedToWindow) wm.removeViewImmediate(panel)
        stopService(Intent(this,ScreenCaptureService::class.java))
        super.onDestroy()
    }
}
