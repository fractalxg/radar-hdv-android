package com.example.rpgoverlay.service.overlay

import android.app.*
import androidx.core.widget.doAfterTextChanged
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
import com.example.rpgoverlay.domain.*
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
    private val ancestors = mutableListOf<Area>()
    private var selecting = false
    private val boundary get() = ancestors.lastOrNull()?.fieldBounds() ?: Box(0,0,screen.x,screen.y)
    private enum class Tab { AREAS, READ, TRAIN, SETTINGS }
    private var tab = Tab.AREAS
    private val reading get() = tab == Tab.READ
    private val training get() = tab == Tab.TRAIN
    private fun show(next: Tab) {
        learningId = null
        tab = next
        render()
    }
    private var mini = false
    private var paused = false
    private var deleting: String? = null
    private var revision = 0
    private var interval = 500L
    private val results = mutableListOf<ResultRow>()
    private data class ResultRow(val area: Area, val image: ImageView, val label: TextView, var recognition: Recognition? = null,
        var page: List<String> = emptyList(),
        var onPage: ((List<String>) -> Unit)? = null, var refresh: (() -> Unit)? = null)
    private data class ReadGroup(val root: Area, val status: TextView, val content: LinearLayout,
                                 val rows: List<ResultRow>)
    private val readGroups = mutableMapOf<String,ReadGroup>()
    private val sessions = mutableMapOf<String,ItemSession>()
    private val collections = mutableMapOf<String, ScrollList>()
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
        areas.addAll(store.load().map { it.editable() })
        outlines = GuideLayer(this).apply { visibility = View.GONE }
        wm.addView(outlines,LayoutParams(-1,-1,LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or
                LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
            alpha = 0.65f
        })
        if (areas.isNotEmpty()) tab = Tab.READ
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
        learningId = null
        removeEditor()
        params.x = dp(12)
        params.y = dp(24)
        draft = null
        ancestors.clear()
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
                        if (!frozen && !training) revision++
                        wm.updateViewLayout(panel,params)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) v.performClick()
            }
            true
        }
    }

    private val options by lazy { getSharedPreferences("radar_window",MODE_PRIVATE) }
    private lateinit var outlines: GuideLayer
    private val configuring get() = tab == Tab.SETTINGS
    private var snapshotButton: TextView? = null

    private fun visibilityList(): List<Guide> = areas.flatMap { area ->
        if (!area.matches(screen.x,screen.y)) emptyList()
        else area.reframe(area.bounds(screen.x,screen.y),screen.x,screen.y).guides()
    }

    private fun updateGuides() {
        val ids = options.getStringSet("visible",emptySet()).orEmpty()
        val all = options.getBoolean("all",false)
        outlines.guides = if (editor != null) emptyList()
            else areas.filter { it.matches(screen.x,screen.y) }.flatMap { root ->
                val location = positions[root.id]
                if (location != null && location.box == null) emptyList()
                else root.reframe(location?.box ?: root.bounds(screen.x,screen.y),screen.x,screen.y)
                    .guides().filter { all || it.area.id in ids || (training && location != null && it.depth == 0) }
            }
        outlines.visibility = if (outlines.guides.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun panelWidth() = dp(options.getInt("width",322)).coerceAtMost(screen.x-dp(8))
    private fun panelHeight() = minOf(dp(options.getInt("height",546)),(screen.y-dp(76)).coerceAtLeast(dp(220)))
    private fun panelAlpha() = 1f-options.getInt("transparency",0)/100f

    private fun LinearLayout.windowSettings() {
        fun slider(key: String, title: String, from: Int, to: Int, initial: Int, unit: String) {
            val end = maxOf(from,to)
            val start = options.getInt(key,initial).coerceIn(from,end)
            val value = caption("$title   $start$unit",mint)
            val seek = SeekBar(context).apply {
                max = end-from
                progress = start-from
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, position: Int, user: Boolean) {
                        val n = position+from
                        value.text = "$title   $n$unit"
                        when (key) {
                            "width" -> params.width = dp(n).coerceAtMost(screen.x-dp(8))
                            "height" -> params.height = dp(n).coerceAtMost((screen.y-dp(76)).coerceAtLeast(dp(220)))
                            else -> params.alpha = 1f-n/100f
                        }
                        params.x = params.x.coerceAtMost((screen.x-params.width).coerceAtLeast(0))
                        params.y = params.y.coerceAtMost((screen.y-params.height-dp(36)).coerceAtLeast(0))
                        wm.updateViewLayout(panel,params)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) {}
                    override fun onStopTrackingTouch(bar: SeekBar) {
                        options.edit().putInt(key,bar.progress+from).apply()
                    }
                })
            }
            // Keep the gesture range stable as the overlay changes size under the finger.
            if (key != "transparency") {
                var left = 0f
                var span = 1f
                seek.setOnTouchListener { view, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        val loc = IntArray(2)
                        view.getLocationOnScreen(loc)
                        left = (loc[0]+view.paddingLeft).toFloat()
                        span = (view.width-view.paddingLeft-view.paddingRight).coerceAtLeast(1).toFloat()
                        view.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (event.actionMasked != MotionEvent.ACTION_CANCEL)
                        seek.progress = (((event.rawX-left)/span).coerceIn(0f,1f)*seek.max).roundToInt()
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        options.edit().putInt(key,seek.progress+from).apply()
                        view.parent.requestDisallowInterceptTouchEvent(false)
                    }
                    true
                }
            }
            addView(seek,-1,dp(42))
        }
        val density = resources.displayMetrics.density
        slider("width","Largura",270,((screen.x-dp(8))/density).toInt(),322," dp")
        slider("height","Altura",280,((screen.y-dp(76))/density).toInt(),546," dp")
        slider("transparency","Transparência",0,75,0,"%")
        action("Restaurar tamanho e opacidade") {
            options.edit().remove("width").remove("height").remove("transparency").apply()
            render()
        }
        caption("Bordas e nomes",mint,16)
        val guides = visibilityList()
        if (guides.isEmpty()) {
            caption("Nenhuma área salva nesta orientação.")
            return
        }
        val ids = guides.map { it.area.id }.toSet()
        val visible = if (options.getBoolean("all",false))
            areas.flatMap { it.guides() }.map { it.area.id }.toMutableSet()
        else options.getStringSet("visible",emptySet()).orEmpty().toMutableSet()
        fun check(label: String, depth: Int, checked: Boolean, change: (Boolean) -> Unit) {
            val box = CheckBox(context).apply {
                text = label
                setTextColor(if (depth == 0) mint else Color.WHITE)
                isChecked = checked
                minHeight = dp(44)
                setOnCheckedChangeListener { _, on -> change(on) }
            }
            addView(box,LinearLayout.LayoutParams(-1,-2).apply { marginStart = dp(12*minOf(depth,5)) })
        }
        check("Mostrar todas",0,visible.containsAll(ids)) { on ->
            options.edit().putBoolean("all",on).remove("visible").apply()
            render(true)
        }
        guides.forEach { guide ->
            check(guide.label,guide.depth+1,guide.area.id in visible) { on ->
                if (on) visible.add(guide.area.id) else visible.remove(guide.area.id)
                options.edit().putBoolean("all",false).putStringSet("visible",visible.toSet()).apply()
                render(true)
            }
        }
    }

    private fun render(keepPosition: Boolean = false) {
        val offset = if (keepPosition) (panel.findViewWithTag<ScrollView>("body")?.scrollY ?: 0) else 0
        revision++
        frozen = false
        snapshot = false
        selecting = false
        results.clear()
        readGroups.clear()
        samples.clear()
        positions.clear()
        presence.clear()
        snapshotButton = null
        updateGuides()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(panel.windowToken,0)
        params.flags = params.flags or LayoutParams.FLAG_NOT_FOCUSABLE
        panel.removeAllViews()
        params.width = when {
            mini -> dp(84)
            editor != null -> dp(265)
            else -> panelWidth()
        }
        params.alpha = if (mini || editor != null) 1f else panelAlpha()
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
            tabs.action("Áreas",tab == Tab.AREAS) { show(Tab.AREAS) }
            tabs.action("Leitura",reading) { show(Tab.READ) }
            tabs.action("Treinar",training) { show(Tab.TRAIN) }
            tabs.action("⚙︎",configuring) { show(Tab.SETTINGS) }.apply {
                textSize = 20f
                contentDescription = "Configurações da janela"
                layoutParams = LinearLayout.LayoutParams(dp(42),dp(42))
            }
            if (training && areas.any { it.matches(screen.x,screen.y) }) {
                panel.action("Nova captura de teste") {
                    if (samples.values.any { it.output.text.toString() != it.initial }) {
                        notice("Aplique as correções antes de fazer outra captura.")
                    } else render()
                }
            }
            if (reading && areas.isNotEmpty()) {
                val controls = panel.row()
                controls.action(if (paused) "Retomar" else "Pausar") { paused = !paused; render() }
                if (!paused) controls.snapshotAction()
            }
            val scroll = ScrollView(this).apply { tag = "body" }
            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            scroll.addView(body)
            if (offset > 0) scroll.post { scroll.scrollTo(0,offset) }
            panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
            params.height = panelHeight()
            if (configuring) {
                body.windowSettings()
            } else if (training) {
                body.trainingPage()
                snapshot = results.isNotEmpty()
            } else if (reading) {
                if (areas.none { it.id == focusArea }) focusArea = null
                if (areas.size > 1) {
                    val strip = HorizontalScrollView(this)
                    val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    strip.addView(choices)
                    body.addView(strip,-1,-2)
                    fun choice(label: String, id: String?) {
                        val button = choices.action(label,focusArea == id) {
                            focusArea = id
                            render()
                        }
                        button.layoutParams = LinearLayout.LayoutParams(-2,-2).apply { setMargins(dp(2),0,dp(2),0) }
                        button.setPadding(dp(14),dp(6),dp(14),dp(6))
                        if (focusArea == id) strip.post { strip.scrollTo(button.left,0) }
                    }
                    choice("Todas",null)
                    areas.forEach { choice(it.name,it.id) }
                }
                if (areas.any { it.hasList() }) body.action("Novo item · limpar todas as listas") {
                    collections.clear()
                    render()
                }
                if (areas.isEmpty()) {
                    body.caption("Salve uma área para iniciar a leitura.")
                    body.action("Criar área",true) { tab = Tab.AREAS; newArea() }
                } else {
                    areas.filter { focusArea == null || it.id == focusArea }.forEach { a ->
                        body.caption(a.name, mint, 17)
                        if (a.matches(screen.x,screen.y)) {
                            val fields = a.reframe(a.bounds(screen.x,screen.y),screen.x,screen.y).namedOutputs()
                            val status = body.caption("Aguardando leitura…",peach)
                            val content = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                visibility = View.GONE
                            }
                            body.addView(content,-1,-2)
                            val start = results.size
                            fields.forEach { (path,field) ->
                                if (field.id != a.id) content.caption(path +
                                    if (field.text) "  ·  Texto" else "  ·  Imagem",gray)
                                content.preview(field)
                            }
                            readGroups[a.id] = ReadGroup(a,status,content,results.drop(start))
                            body.row().apply {
                                action("Calibrar") { edit(a) }
                                action("Treinar · " + a.name) { openTraining = a.id; show(Tab.TRAIN) }
                            }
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
        for (before in areas) {
            val after = next.find { it.id == before.id }
            if (after == null || after.box.w != before.box.w || after.box.h != before.box.h)
                references.put(before.id,null)
        }
        val previous = areas.flatMap { it.outputs() }.associateBy { it.id }
        val fields = next.flatMap { it.outputs() }
        collections.keys.retainAll(fields.filter { it.text && it.listMode != null && previous[it.id]?.listMode == it.listMode }.map { it.id }.toSet())
        store.save(next)
        areas.clear()
        areas.addAll(next)
    }
    private fun notice(s: String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun newArea() {
        ancestors.clear()
        draft = Area(UUID.randomUUID().toString(),"",true,Box(0,0,0,0),screen.x,screen.y,false)
        deleting = null
        render()
    }
    private fun edit(a: Area) {
        ancestors.clear()
        draft = a.reframe(a.bounds(screen.x,screen.y),screen.x,screen.y)
        tab = Tab.AREAS
        deleting = null
        render()
    }

    private fun enter(child: Area) {
        ancestors.add(draft ?: return)
        draft = child
        render()
    }

    private fun up(keep: Boolean) {
        val parent = ancestors.removeAt(ancestors.lastIndex)
        draft = if (keep) parent.withChild(requireNotNull(draft)) else parent
        render()
    }

    private fun addChild(selection: Box? = null) {
        val parent = draft ?: return
        if (parent.box.w < 8 || parent.box.h < 8) return notice("Amplie a área primeiro.")
        val initial = selection ?: Box(parent.box.x,parent.box.y,0,0)
        enter(Area(UUID.randomUUID().toString(),"",true,initial,screen.x,screen.y,false))
        if (selection != null) drawArea(discardOnCancel = true)
    }

    private fun commitDefinition() {
        var root = draft ?: return
        if (root.box.w == 0) return notice("Desenhe a área primeiro.")
        for (parent in ancestors.asReversed()) root = parent.withChild(root)
        root.elementError()?.let { return notice(it) }
        val key = root.name.trim()
        if (key.isEmpty()) {
            ancestors.clear()
            draft = root
            render()
            return notice("Nomeie a definição e toque em Salvar tudo.")
        }
        if (areas.any { it.id != root.id && it.name.equals(key,true) })
            return notice("Escolha outro nome para a definição.")
        save(areas.filter { it.id != root.id } + root.copy(name = key))
        ancestors.clear()
        draft = null
        paused = false
        if (focusArea != null) focusArea = root.id
        tab = Tab.READ
        render()
    }

    private val trainingStore by lazy { TrainingStore(this) }
    private val samples = mutableMapOf<String,TrainingEntry>()

    private fun LinearLayout.input(prompt: String, initial: String = "", multiline: Boolean = false,
                                   changed: (String) -> Unit = {}): EditText {
        val field = EditText(context).apply {
            hint = prompt
            setHintTextColor(gray)
            setTextColor(Color.WHITE)
            textSize = 15f
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                (if (multiline) android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            maxLines = if (multiline) 5 else 1
            if (!multiline) setSingleLine()
            setText(initial)
            setSelection(text.length)
            background = background(slate,10)
            setPadding(dp(12),dp(12),dp(12),dp(12))
            isFocusable = false
            setOnClickListener {
                params.flags = params.flags and LayoutParams.FLAG_NOT_FOCUSABLE.inv()
                params.softInputMode = LayoutParams.SOFT_INPUT_ADJUST_PAN
                wm.updateViewLayout(panel,params)
                isFocusableInTouchMode = true
                requestFocus()
                postDelayed({
                    if (isAttachedToWindow && hasFocus())
                        getSystemService(InputMethodManager::class.java).showSoftInput(this,0)
                },150)
            }
            setOnEditorActionListener { _,_,_ ->
                if (multiline) false else {
                    dismissKeyboard()
                    true
                }
            }
            doAfterTextChanged { changed(it.toString()) }
        }
        addView(field,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(5) })
        return field
    }

    private fun dismissKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(panel.windowToken,0)
        panel.findFocus()?.clearFocus()
        params.flags = params.flags or LayoutParams.FLAG_NOT_FOCUSABLE
        wm.updateViewLayout(panel,params)
    }

    private fun LinearLayout.rulePicker(area: Area) {
        val selected = trainingStore.rules.find { it.id == area.ruleId }
        val menu = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        action("Regex  ·  " + (selected?.name ?: "Sem filtro") + "  ▾") {
            menu.visibility = if (menu.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        if (selected != null) caption(selected.code,mint)
        addView(menu,-1,-2)
        fun choose(rule: TextRule?) {
            draft = draft?.copy(ruleId = rule?.id)
            render(true)
        }
        menu.apply {
            action("Sem filtro",selected == null) { choose(null) }
            for (rule in trainingStore.rules) {
                action(rule.name + "\n" + rule.code,rule == selected) { choose(rule) }
                val confirmation = LinearLayout(context).apply confirm@ {
                    orientation = LinearLayout.VERTICAL
                    visibility = View.GONE
                    caption("Excluir também remove este filtro de todas as áreas e apaga as correções dele.",peach)
                    row().apply {
                        action("Cancelar") { this@confirm.visibility = View.GONE }
                        action("Confirmar exclusão") {
                            save(areas.map { it.withoutRule(rule.id) })
                            draft = draft?.withoutRule(rule.id)
                            for (i in ancestors.indices) ancestors[i] = ancestors[i].withoutRule(rule.id)
                            trainingStore.remove(rule.id)
                            render(true)
                        }
                    }
                }
                action("Excluir · " + rule.name) { confirmation.visibility = View.VISIBLE }
                addView(confirmation,-1,-2)
            }
            caption("Nova regex",mint,16)
            val name = input("Nome, ex. Preço")
            val code = input("Código, ex. ([0-9.]+)")
            caption("Usa o primeiro grupo entre parênteses ou a primeira correspondência inteira. Sintaxe RE2.")
            val example = input("Texto para testar",multiline = true)
            if (area.box.w > 0) action("Usar texto da prévia") {
                val captured = results.find { it.area.id == area.id }?.recognition?.text
                if (captured.isNullOrBlank()) notice("Aguarde o OCR ou use Conferir sem painel.")
                else example.setText(captured)
            }
            val hint = caption("")
            action("Testar regex") {
                dismissKeyboard()
                try {
                    val rule = TextRule("test","",code.text.toString())
                    val output = Extraction(listOf(rule)).extract(area.copy(ruleId=rule.id),example.text.toString())
                    hint.text = output?.let { "Resultado · $it" } ?: "Sem correspondência"
                } catch (ex: IllegalArgumentException) {
                    hint.text = "Regex inválida · " + ex.message
                }
            }
            action("Salvar e usar regex",true) {
                try {
                    choose(trainingStore.add(name.text.toString(),code.text.toString()))
                } catch (ex: IllegalArgumentException) {
                    hint.text = ex.message
                }
            }
        }
    }

    private inner class TrainingEntry(val area: Area, parent: LinearLayout) {
        val original = parent.input("OCR ou exemplo manual",multiline = true)
        private val extracted = parent.caption("",peach)
        private val finalLabel = parent.caption("Valor para o banco",mint)
        val output = parent.input("Valor corrigido",multiline = true)
        private val reset = parent.action("Esquecer correção") {
            trainingStore.applyCorrections(listOf(Triple(area,original.text.toString(),null)))
            refresh()
            notice("Correção removida.")
        }
        var initial = ""
        private set
        init {
            original.doAfterTextChanged { refresh() }
            output.doAfterTextChanged {
                finalLabel.text = if (it.toString() == initial) "Valor para o banco" else "Valor para o banco · alterado"
            }
            refresh()
        }
        fun refresh() {
            val raw = original.text.toString()
            val value = trainingStore.evaluate(area,raw)
            val name = trainingStore.rules.find { it.id == area.ruleId }?.name ?: "Sem filtro"
            extracted.text = name + "  →  " + (value.extracted ?: "Sem resultado") +
                if (value.correction != null) "\nCorreção salva aplicada" else ""
            initial = value.finalValue.orEmpty()
            output.setText(initial)
            reset.visibility = if (value.correction == null) View.GONE else View.VISIBLE
        }
    }

    private fun applySamples() {
        dismissKeyboard()
        val edits = samples.values.filter { it.output.text.toString() != it.initial }
        if (edits.isEmpty()) return notice("Altere um valor para aplicar uma correção.")
        if (edits.any { it.original.text.isBlank() || it.output.text.isBlank() })
            return notice("Preencha o texto original e o valor corrigido.")
        trainingStore.applyCorrections(edits.map {
            Triple(it.area,it.original.text.toString(),it.output.text.toString())
        })
        edits.forEach { it.refresh() }
        notice("Correções salvas. Repita o teste com a mesma entrada.")
    }

    private val references by lazy { ReferenceStore(this) }
    private val positions = mutableMapOf<String,Location>()
    private val presence = mutableMapOf<String,TextView>()
    private var learningId: String? = null
    private var buffer = IntArray(0)

    private fun pendingEdits() = samples.values.any { it.output.text.toString() != it.initial }

    private fun Area.fixedList() = hasList() && !options.getBoolean("mobile_$id",false)

    private fun LinearLayout.locationControls(root: Area) {
        if (root.hasList()) {
            val fixed = root.fixedList()
            action(if (fixed) "Bordas fixas · permitir busca móvel" else "Fixar bordas durante a rolagem") {
                if (pendingEdits()) return@action notice("Aplique as correções primeiro.")
                options.edit().putBoolean("mobile_${root.id}",fixed).apply()
                render(true)
            }
        }
        val tracked = !root.fixedList() && references[root.id] != null
        val box = root.bounds(screen.x,screen.y)
        presence[root.id] = caption(if (tracked) "Procurando na tela…" else
            "Posição fixa · X " + box.x + "  Y " + box.y + "  ·  " + box.w + " × " + box.h,peach)
        if (!tracked && !root.fixedList()) caption("Posicione a área sobre o Item e memorize sua aparência. Prefira bordas e ícones estáveis.")
        row().apply {
            if (!tracked && !root.fixedList()) action("Memorizar") {
                if (pendingEdits()) return@action notice("Aplique as correções primeiro.")
                learningId = root.id
                render(true)
            } else if (tracked) action("Desativar busca") {
                if (pendingEdits()) return@action notice("Aplique as correções primeiro.")
                references.put(root.id,null)
                render(true)
            }
            action("Ajustar na tela") {
                if (pendingEdits()) return@action notice("Aplique as correções primeiro.")
                val current = positions[root.id]?.box ?: box
                drawArea(target = root.reframe(current,screen.x,screen.y))
            }
        }
        if (tracked) caption("Posição ao vivo. Use Nova captura para atualizar os dados fixos. Afaste o painel do alvo.")
    }

    private suspend fun locate(frame: Bitmap, excluded: Box?, current: Int): Map<String,Area>? {
        val roots = areas.filter { it.matches(frame.width,frame.height) && (!reading || it.id in readGroups) }
        val learn = if (excluded == null && training) learningId else null
        val targets = roots.filter { !it.fixedList() && (it.id == learn || references[it.id] != null) }
        if (targets.isEmpty()) {
            buffer = IntArray(0)
            return emptyMap()
        }
        val saved = targets.associate { it.id to references[it.id] }
        val (found, learned) = withContext(Dispatchers.Default) {
            val w = frame.width
            val h = frame.height
            if (buffer.size != w*h) buffer = IntArray(w*h)
            frame.getPixels(buffer,0,w,0,0,w,h)
            val finder = Locator(buffer,w,h)
            val template = targets.find { it.id == learn }?.let { finder.learn(it.bounds(w,h)) }
            val matches = targets.associate { a ->
                val ref = if (a.id == learn) template else saved[a.id]
                val b = a.bounds(w,h)
                a.id to if (ref == null || ref.width != b.w || ref.height != b.h) Location(null)
                    else finder.find(ref,excluded)
            }
            matches to template
        }
        if (current != revision) return null
        if (learn != null) {
            learningId = null
            if (learned == null) {
                notice("Pouco contraste. Inclua um ícone ou uma borda na área.")
                render(true)
                return null
            }
            references.put(learn,learned)
            notice("Referência salva. Mova o Item para testar.")
            render(true)
            return null
        }
        val moved = mutableMapOf<String,Area>()
        for (root in targets) {
            val location = found.getValue(root.id)
            val b = location.box
            val original = root.bounds(screen.x,screen.y)
            val ref = saved[root.id]
            val status = when {
                ref?.width != original.w || ref.height != original.h -> "Tamanho alterado · ajuste a referência"
                location.ambiguous -> "Mais de uma posição possível"
                b == null -> "Não encontrado na tela"
                else -> "Presente · X " + b.x + "  Y " + b.y + "  ·  " + b.w + " × " + b.h
            }
            presence[root.id]?.let {
                if (it.text != status) it.text = status
                it.setTextColor(if (b == null) peach else mint)
            }
            if (b != null) {
                root.reframe(b,screen.x,screen.y).outputs().forEach { moved[it.id] = it }
            }
        }
        if (positions != found) {
            positions.clear()
            positions.putAll(found)
            updateGuides()
        }
        return moved
    }

    private fun LinearLayout.historyPanel() {
        val history = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val search = history.input("Buscar por item, preço ou característica")
        val resultsView = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        var request = 0
        fun load(query: String, offset: Int) {
            val token = ++request
            scope.launch {
                val rows = try {
                    withContext(Dispatchers.IO) {
                        RecordStore(applicationContext).use { it.search(query,offset) }
                    }
                } catch (error: android.database.SQLException) {
                    notice("Não foi possível consultar os registros.")
                    return@launch
                }
                if (token != request) return@launch
                resultsView.removeAllViews()
                resultsView.row().apply {
                    if (offset > 0) action("Anterior") { load(query,offset-5) }
                    if (rows.size > 5) action("Próxima") { load(query,offset+5) }
                }
                if (rows.isEmpty()) resultsView.caption("Nenhum registro encontrado.")
                rows.take(5).forEach { record ->
                    resultsView.caption(record.body,mint)
                    for (bytes in listOfNotNull(record.item,record.ingredients)) {
                        val image = ImageView(context)
                        image.setImageBitmap(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
                        image.scaleType = ImageView.ScaleType.FIT_START
                        resultsView.addView(image,-1,dp(60))
                    }
                }
            }
        }
        history.action("Buscar") {
            dismissKeyboard()
            load(search.text.toString(),0)
        }
        history.addView(resultsView,-1,-2)
        action("Consultar registros  ▾") {
            if (history.visibility == View.VISIBLE) history.visibility = View.GONE
            else {
                history.visibility = View.VISIBLE
                load(search.text.toString(),0)
            }
        }
        addView(history,-1,-2)
    }

    private fun LinearLayout.recordControls(root: Area) {
        val fields = root.namedOutputs().filter { it.second.text }
        if (fields.isEmpty()) return
        val key = "register_${root.id}"
        val permission = CheckBox(context).apply {
            setTextColor(mint)
            text = "Permitir registro · " + root.name
            isChecked = options.getBoolean(key,false)
        }
        addView(permission,-1,-2)
        val save = action("Registrar " + root.name,true) {
            if (!permission.isChecked) return@action
            val recipe = fields.firstOrNull { it.second.listMode == ListMode.RECIPE || it.second.grid != null }?.second
            fun bitmap(id: String?) = (results.find { it.area.id == id }?.image?.drawable
                as? android.graphics.drawable.BitmapDrawable)?.bitmap
            val strip = bitmap(recipe?.id)
            val icon = if (recipe != null) bitmap(root.outputs().firstOrNull { !it.text }?.id) else null
            if (recipe != null && strip == null) return@action notice("Aguarde a captura da lista.")
            val data = fields.map { (path,field) ->
                val value = samples[field.id]?.output?.text?.toString().orEmpty().trim()
                if (value.isBlank()) return@action notice("Confira o campo " + path.ifBlank { root.name })
                if (field.grid != null && value.contains("= ?"))
                    return@action notice("Confira os campos com ? antes de registrar.")
                if (field.listMode == ListMode.RECIPE && !validRecipe(value))
                    return@action notice("Confira as quantidades. Use uma linha por ícone, como Recurso 1 × 22.")
                RecordedField(field.id,path.ifBlank { root.name },value,field.listMode != null)
            }
            dismissKeyboard()
            scope.launch {
                try {
                    val inserted = withContext(Dispatchers.IO) {
                        RecordStore(applicationContext).use { it.save(root,data,icon?.thumbnail(160),strip?.thumbnail(800)) }
                    }
                    notice(if (inserted) "Registro salvo no aparelho." else "Esses valores já estão registrados.")
                } catch (error: android.database.SQLException) {
                    notice("Falha ao gravar o registro.")
                }
            }
        }
        save.visibility = if (permission.isChecked) View.VISIBLE else View.GONE
        permission.setOnCheckedChangeListener { _,on ->
            options.edit().putBoolean(key,on).apply()
            save.visibility = if (on) View.VISIBLE else View.GONE
        }
    }

    private var focusArea: String? = null
    private var openTraining: String? = null

    private fun LinearLayout.trainingPage() {
        historyPanel()
        caption("Selecione uma área",mint,15)
        val compatible = areas.filter { it.matches(screen.x,screen.y) }
        if (compatible.isEmpty()) {
            caption("Salve uma área nesta orientação para começar.",peach)
            return
        }
        val sections = mutableMapOf<String,LinearLayout>()
        val buttons = mutableMapOf<String,TextView>()
        fun refreshSections() {
            for (area in compatible) {
                val active = openTraining == area.id
                sections[area.id]?.visibility = if (active) View.VISIBLE else View.GONE
                buttons[area.id]?.apply {
                    text = area.name + if (active) "  ▴" else "  ▾"
                    setTextColor(if (active) ink else Color.WHITE)
                    background = this@FloatingOverlayService.background(if (active) mint else slate,12)
                }
            }
        }
        for (root in compatible) {
            buttons[root.id] = action(root.name) {
                dismissKeyboard()
                openTraining = if (openTraining == root.id) null else root.id
                refreshSections()
            }
        }
        for (root in compatible) {
            val section = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            sections[root.id] = section
            addView(section,-1,-2)
            section.apply {
                locationControls(root)
                val fields = root.reframe(root.bounds(screen.x,screen.y),screen.x,screen.y).namedOutputs()
                for ((path,area) in fields) {
                    if (path.isNotEmpty()) caption(path,Color.WHITE,15)
                    val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                    addView(image,-1,dp(if (area.text) 52 else 100))
                    val status = caption("Aguardando captura…")
                    results.add(ResultRow(area,image,status))
                    if (area.text) {
                        if (area.grid != null) caption("Uma linha por elemento. Confira os campos com ? e os identificadores repetidos.",mint)
                        if (area.listMode == ListMode.RECIPE)
                            caption("Confira os ícones da esquerda para a direita. Substitua cada ? no valor final pela quantidade após a barra.",mint)
                        val entry = TrainingEntry(area,this)
                        samples[area.id] = entry
                    }
                }
                recordControls(root)
            }
        }
        refreshSections()
        if (samples.isNotEmpty()) {
            caption("As correções valem para este campo, regex e texto exato.")
            action("Testar novamente com as mesmas entradas") {
                if (samples.values.any { it.output.text.toString() != it.initial }) {
                    notice("Aplique as correções antes de repetir o teste.")
                } else {
                    dismissKeyboard()
                    samples.values.forEach { it.refresh() }
                    notice("Teste concluído com os valores salvos.")
                }
            }
            panel.action("Aplicar correções",true) { applySamples() }
        }
    }

    private fun LinearLayout.form(a: Area) {
        val nested = ancestors.isNotEmpty()
        if (nested) {
            caption(ancestors.first().name.ifBlank { "Definição" } + "  ›  Subárea " + ancestors.size,peach)
            action("←  Voltar e manter subárea") {
                if (a.box.w > 0) up(true) else notice("Desenhe a área primeiro.")
            }
        }
        val name = input(if (nested) "Nome da subárea, ex. Preço" else "Nome da definição, ex. Mercado",a.name) {
            draft = draft?.copy(name = it)
        }
        fun change(value: Area) {
            draft = if (value.box == a.box) value.copy(fallback=draft?.fallback)
                else value.reframe(value.box.inside(boundary))
            draft = draft?.copy(name = name.text.toString())
            render(keepPosition = true)
        }
        val inElement = ancestors.lastOrNull()?.grid != null
        val grid = a.grid
        if (grid == null || a.children.isNullOrEmpty()) {
            row().apply {
                action("Texto OCR",a.text && grid == null) {
                    change(a.copy(text=true,grid=null,listMode=if (grid == null) a.listMode else null))
                }
                action("Imagem",!a.text) { change(a.copy(text=false,grid=null,listMode=null)) }
            }
        }
        if (!inElement && grid == null && a.children.isNullOrEmpty()) {
            action("Lista de elementos") { change(a.configure(ElementGrid())) }
        }
        if (grid != null) {
            caption("Lista de elementos · desenhe a faixa inteira, incluindo os espaços vazios. Configure as posições antes dos campos.",mint)
            row().apply {
                action("Vertical",!grid.horizontal) { change(a.configure(grid.copy(horizontal=false))) }
                action("Horizontal",grid.horizontal) { change(a.configure(grid.copy(horizontal=true))) }
            }
            row().apply {
                action("−") { change(a.configure(grid.copy(count=maxOf(1,grid.count-1)))) }
                caption("${grid.count} posições",mint).layoutParams = LinearLayout.LayoutParams(0,-2,2f)
                action("+") { change(a.configure(grid.copy(count=minOf(24,grid.count+1)))) }
            }
            if (a.box.w > 0) {
                val first = a.fieldBounds()
                caption("Primeiro elemento · ${first.w} × ${first.h} px. Desenhe cada campo nele. Escolha um identificador único.")
            }
        } else if (a.text) {
            if (!inElement) {
                row().apply {
                    action("Simples",a.listMode == null) { change(a.copy(listMode = null)) }
                    action("Lista",a.listMode != null) { change(a.copy(listMode = ListMode.ROWS)) }
                }
                if (a.listMode == ListMode.RECIPE || a.listMode == ListMode.LOTS)
                    caption("Modo anterior preservado. Crie outra lista de elementos para configurar seus próprios campos.",peach)
            } else {
                input("Valor padrão se o OCR ficar vazio",a.fallback.orEmpty()) {
                    draft = draft?.copy(fallback=it.trim().ifBlank { null })
                }
            }
            rulePicker(a)
        }
        val b = a.box
        action("Desenhar na tela",b.w == 0) { drawArea() }
        if (b.w > 0) {
            if (!inElement) action(if (grid == null) "+  Criar subárea" else "+ Campo do primeiro elemento") {
                if (a.fieldBounds().w < 8 || a.fieldBounds().h < 8) notice("Amplie o elemento.") else addChild()
            }
            a.children.orEmpty().forEachIndexed { index, child ->
                if (grid != null) action("Identificador · " + child.name,grid.key == child.id) {
                    change(a.copy(grid=grid.copy(key=child.id)))
                }
                val line = row()
                line.action("Editar · " + child.name.ifBlank { "Campo " + (index+1) }) { enter(child) }
                line.action(if (deleting == child.id) "Confirmar" else "Remover") {
                    if (deleting == child.id) {
                        deleting = null
                        change(a.copy(children = a.children.orEmpty().filterNot { it.id == child.id }))
                    } else {
                        deleting = child.id
                        render(true)
                    }
                }
            }
            if (grid == null && !a.children.isNullOrEmpty()) caption("Somente os campos internos serão retornados.",peach)
            caption("X " + b.x + "   Y " + b.y + "      " + b.w + " × " + b.h + " px", mint)
            fun adjust(x: Int = 0, y: Int = 0, w: Int = 0, h: Int = 0) {
                val maxW = boundary.x+boundary.w-b.x
                val maxH = boundary.y+boundary.h-b.y
                val box = Box(b.x+x,b.y+y, (b.w+w).coerceIn(minOf(8,maxW),maxW),
                    (b.h+h).coerceIn(minOf(8,maxH),maxH))
                change(a.copy(box = box.fit(screen.x,screen.y)))
            }
            row().apply {
                action("←") { adjust(x=-1) }
                action("↑") { adjust(y=-1) }
                action("↓") { adjust(y=1) }
                action("→") { adjust(x=1) }
            }
            row().apply {
                action("L −") { adjust(w=-1) }
                action("L +") { adjust(w=1) }
                action("A −") { adjust(h=-1) }
                action("A +") { adjust(h=1) }
            }
            preview(a)
        }
        panel.row().apply {
            action(if (nested) "Descartar subárea" else "Cancelar") {
                if (nested) up(false) else { draft = null; render() }
            }
            action("Salvar tudo",true) { commitDefinition() }
        }
    }

    private fun drawArea(discardOnCancel: Boolean = false, target: Area? = null) {
        val a = target ?: draft ?: return
        var selection = a.box.takeIf { it.w > 0 }
        val dimensions = TextView(this)
        val layer = AreaEditor(this,selection,if (target != null) null else ancestors.lastOrNull()?.fieldBounds(),a.grid) {
            selection = it
            dimensions.text = "⠿   " + it.w + " × " + it.h + " px"
        }
        val full = LayoutParams(-1,-1,LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT)
        selection?.let { target ->
            // Place the compact toolbar on the opposite side of the selection.
            params.y = if (target.y + target.h/2 < screen.y/2) (screen.y-dp(165)).coerceAtLeast(0) else dp(12)
        }
        wm.removeViewImmediate(panel)
        wm.addView(layer,full)
        editor = layer
        panel.removeAllViews()
        wm.addView(panel,params)
        render()
        dimensions.text = selection?.let { "⠿   " + it.w + " × " + it.h + " px" }
            ?: "⠿   Arraste para desenhar"
        dimensions.setTextColor(mint)
        dimensions.gravity = Gravity.CENTER
        panel.addView(dimensions,-1,dp(38))
        drag(dimensions)
        panel.row().apply {
            action("Cancelar") {
                removeEditor()
                if (discardOnCancel) up(false) else render()
            }
            action(if (target != null) "Memorizar" else "Conferir",true) {
                val box = selection
                if (box == null) notice("Arraste na tela para marcar uma área.")
                else {
                    val clipped = box.fit(screen.x,screen.y)
                    if (clipped.w < 8 || clipped.h < 8) {
                        notice("Desenhe uma região maior.")
                        return@action
                    }
                    if (target != null) {
                        val adjusted = target.reframe(clipped)
                        save(areas.map { if (it.id == adjusted.id) adjusted else it })
                        learningId = adjusted.id
                    } else {
                        val adjusted = a.reframe(clipped.inside(boundary))
                        draft = adjusted
                    }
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
        if (!reading) {
            snapshotAction()
            if (area.text && area.listMode == null) caption("Toque na palavra ou arraste na horizontal. Deslize na vertical para rolar.",mint)
        }
        val label = caption(if (reading && paused) "Leitura pausada" else "Aguardando recorte…")
        val result = ResultRow(area,image,label)
        results.add(result)
        if (!reading && area.text && area.listMode == null) enableSelection(result)
        if (reading && area.text && area.listMode == ListMode.ROWS) {
            val list = collections.getOrPut(area.id) { ScrollList() }
            val details = ScrollView(context).apply {
                visibility = View.GONE
                setOnTouchListener { view, event ->
                    view.parent.requestDisallowInterceptTouchEvent(event.actionMasked != MotionEvent.ACTION_UP &&
                        event.actionMasked != MotionEvent.ACTION_CANCEL)
                    false
                }
            }
            val header = action("Coleta automática") {
                details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            val warning = caption("",peach).apply { visibility = View.GONE }
            val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            details.addView(content)
            addView(details,-1,dp(152))
            val total = content.caption("",mint)
            fun update() {
                header.text = "Coleta automática · ${list.size} linhas  ▾"
                total.text = if (list.size == 0) "Aguardando duas leituras iguais…"
                    else trainingStore.evaluate(area,list.raw).finalValue ?: "Sem correspondência"
            }
            result.refresh = { update() }
            result.onPage = { page ->
                if (list.observe(page)) update()
                warning.visibility = if (list.gap) View.VISIBLE else View.GONE
                if (list.gap) warning.text = "Sem linhas em comum. Volte um pouco ou inclua o trecho manualmente."
            }
            content.row().apply {
                action("+ Manual") {
                    val page = result.page
                    if (page.isEmpty()) notice("Aguarde a leitura de linhas completas.")
                    else {
                        warning.visibility = View.GONE
                        val added = list.append(page)
                        if (added == 0) notice("Trecho já incluído.")
                        else if (added == page.size && list.size > added)
                            notice("Sem linhas em comum. Confira se faltou algum trecho.")
                        update()
                    }
                }
                action("Desfazer") { list.undo(); update() }
                action("Limpar") { list.clear(); warning.visibility = View.GONE; update() }
            }
            update()
        }
    }

    private fun LinearLayout.snapshotAction() {
        snapshotButton = action("Conferir sem painel") {
            if (frozen) render(keepPosition = true)
            else {
                snapshot = true
                revision++
            }
        }
    }

    // getOffsetForPosition alone snaps blank space to the nearest character.
    private fun TextView.wordAt(event: MotionEvent, recognition: Recognition): Int? {
        val lines = layout ?: return null
        val x = event.x - totalPaddingLeft + scrollX
        val y = event.y - totalPaddingTop + scrollY
        if (x < 0 || y < 0 || y >= lines.height) return null
        val line = lines.getLineForVertical(y.toInt())
        val baseline = lines.getLineBaseline(line)
        if (y < baseline + paint.ascent() || y > baseline + paint.descent()) return null
        if (x < lines.getLineLeft(line) || x >= lines.getLineRight(line)) return null
        val cursor = lines.getOffsetForHorizontal(line,x)
        for (i in intArrayOf(cursor,cursor-1)) {
            if (i !in lines.getLineStart(line) until lines.getLineVisibleEnd(line)) continue
            val c = recognition.text.getOrNull(i) ?: continue
            if (c.isWhitespace()) continue
            val left = lines.getPrimaryHorizontal(i)
            val right = if (i+1 == lines.getLineVisibleEnd(line)) lines.getLineRight(line)
                else lines.getPrimaryHorizontal(i+1)
            if (x >= minOf(left,right) && x < maxOf(left,right) &&
                recognition.words.any { i >= it.start && i < it.end }) return i
        }
        return null
    }

    private fun enableSelection(row: ResultRow) {
        val label = row.label
        label.textSize = 15f
        label.setLineSpacing(dp(13).toFloat(),1f)
        label.setPadding(dp(6),dp(10),dp(24),dp(10))
        label.setTextColor(mint)
        var anchor = 0
        var end = 0
        var startX = 0f
        var startY = 0f
        var dragging = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        label.setOnTouchListener { _, event ->
            val recognition = row.recognition ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    anchor = label.wordAt(event,recognition) ?: return@setOnTouchListener false
                    end = anchor
                    startX = event.x
                    startY = event.y
                    selecting = true
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = kotlin.math.abs(event.x-startX)
                    val dy = kotlin.math.abs(event.y-startY)
                    if (!dragging && dx > slop && dx > dy) {
                        dragging = true
                        label.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) end = label.wordAt(event,recognition) ?: end
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                    selecting = false
                    label.parent.requestDisallowInterceptTouchEvent(false)
                    label.text = recognition.text
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) return@setOnTouchListener true
                    if (!dragging && kotlin.math.abs(event.y-startY) > slop) return@setOnTouchListener true
                    val selection = recognition.selection(anchor,end,row.area.box)
                    if (selection != null) label.post {
                        if (row in results && editor == null && isRunning) {
                            if (ancestors.lastOrNull()?.grid != null)
                                run {
                                    draft = draft?.copy(box=selection.inside(boundary))
                                    drawArea()
                                }
                            else addChild(selection)
                        }
                    }
                    return@setOnTouchListener true
                }
            }
            val highlight = android.text.SpannableString(recognition.text)
            for (word in recognition.words) {
                if (word.start <= maxOf(end,anchor) && word.end > minOf(end,anchor))
                    highlight.setSpan(android.text.style.BackgroundColorSpan(0xFF346B60.toInt()),
                        word.start,word.end,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            label.text = highlight
            true
        }
    }

    private fun finishReading(values: Map<String,String>, pages: Map<String,List<String>>,
                              show: Map<String,() -> Unit>, single: Boolean, blocked: Set<String>) {
        for ((id,group) in readGroups) {
            val fields = group.root.outputs()
            val texts = fields.filter { it.text }
            val identity = group.root.identityField()
            val name = if (identity == null) id else values[identity.id].orEmpty()
            val complete = texts.all { !values[it.id].isNullOrBlank() } && fields.all { it.id in show }
            val session = sessions.getOrPut(id) { ItemSession() }
            val state = session.accept(name,complete)
            val active = state == FrameState.SAME || state == FrameState.NEW
            group.content.visibility = if (active) View.VISIBLE else View.GONE
            group.status.visibility = if (active) View.GONE else View.VISIBLE
            if (!active) group.status.text = when {
                fields.any { it.id in blocked } -> "Área inativa · afaste o painel ou confira sem ele."
                state == FrameState.CHECKING -> "Conferindo novo item…"
                else -> "Área inativa · aguardando leitura completa"
            }
            for (row in group.rows) {
                val key = row.area.id
                if (state == FrameState.NEW) {
                    collections[key]?.clear()
                    row.refresh?.invoke()
                }
                if (active) show[key]?.invoke()
                row.page = if (active) pages[key].orEmpty() else emptyList()
                if (!single || !active) row.onPage?.invoke(row.page)
            }
        }
    }

    private fun fillTraining(raw: Map<String,String>, pages: Map<String,List<String>>) {
        for (root in areas) {
            val identity = root.identityField()
            val name = if (identity == null) root.id else
                trainingStore.evaluate(identity,raw[identity.id].orEmpty()).finalValue.orEmpty()
            val same = sessions[root.id]?.item == name.rowKey()
            for (field in root.outputs()) {
                val entry = samples[field.id] ?: continue
                if (entry.original.text.isNotEmpty() || entry.original.hasFocus()) continue
                val list = collections[field.id]
                val page = pages[field.id].orEmpty()
                val value = if (same && list != null && list.contains(page)) list.raw
                    else raw[field.id].orEmpty()
                entry.original.setText(value)
            }
        }
    }

    private suspend fun scan() {
        var missing = 0
        while (scope.isActive) {
            delay(when {
                !ScreenCaptureService.isReady -> 250L
                mini || results.isEmpty() || (reading && paused) -> 350L
                training && !snapshot -> maxOf(450L,interval)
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
            val trackingOnly = training && !snapshot && areas.any { !it.fixedList() && references[it.id] != null && it.matches(screen.x,screen.y) }
            if ((frozen && !trackingOnly) || selecting || (training && !snapshot && !trackingOnly)) {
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
                outlines.visibility = View.INVISIBLE
                panel.visibility = View.INVISIBLE
            }
            val frame = try {
                if (single) delay(220)
                manager.frame()
            } finally {
                if (single && isRunning) {
                    panel.visibility = View.VISIBLE
                    updateGuides()
                }
            }
            if (frame == null) {
                if (single) {
                    learningId = null
                    notice("Sem quadro disponível. Tente novamente.")
                    if (training) rows.forEach { it.label.text = "Sem captura. Tente novamente ou digite um exemplo." }
                }
                continue
            }
            try {
                if (current != revision || frame.width != screen.x || frame.height != screen.y) continue
                if (single) {
                    frozen = true
                    snapshotButton?.text = "Prévia fixa · Voltar ao vivo"
                }
                val excluded = if (single) null else Box(overlay.left,overlay.top,overlay.width(),overlay.height())
                val moved = if (training || reading) locate(frame,excluded,current) ?: continue else emptyMap()
                if (trackingOnly) continue
                val dynamicIds = areas.filter { positions.containsKey(it.id) }.flatMap { it.outputs() }.map { it.id }.toSet()
                val values = mutableMapOf<String,String>()
                val rawValues = mutableMapOf<String,String>()
                val pages = mutableMapOf<String,List<String>>()
                val show = mutableMapOf<String,() -> Unit>()
                val blocked = mutableSetOf<String>()
                for (result in rows) {
                    if (current != revision || selecting) break
                    if (result.area.id in dynamicIds && result.area.id !in moved) {
                        if (reading) continue
                        result.image.setImageDrawable(null)
                        result.label.text = "Sem posição confirmada"
                        continue
                    }
                    val area = moved[result.area.id] ?: result.area
                    val b = area.bounds(frame.width,frame.height)
                    if (!single && overlay.intersects(b.x,b.y,b.x+b.w,b.y+b.h)) {
                        blocked.add(area.id)
                        if (reading) continue
                        result.recognition = null
                        result.label.text = "Mova o painel ou confira sem ele."
                        result.image.setImageDrawable(null)
                        continue
                    }
                    try {
                        val crop = withContext(Dispatchers.Default) {
                            val cut = Bitmap.createBitmap(frame,b.x,b.y,b.w,b.h)
                            if (cut === frame) frame.copy(Bitmap.Config.ARGB_8888,false) else cut
                        }
                        val lots = area.text && area.listMode == ListMode.LOTS
                        val recipe = if (area.text && area.listMode == ListMode.RECIPE)
                            withContext(Dispatchers.Default) { crop.recipeLabels() } else null
                        val source = recipe?.first ?: if (lots && crop.width < 900 && crop.height < 1000)
                            withContext(Dispatchers.Default) {
                                Bitmap.createScaledBitmap(crop,crop.width*2,crop.height*2,true)
                            } else crop
                        val elements = if (area.grid != null)
                            readElements(area,crop,trainingStore) { manager.read(it) } else null
                        val recognized = if (area.text && elements == null) manager.read(source) else null
                        if (current != revision || selecting) break
                        val mode = area.listMode
                        val raw = elements ?: if (mode != null && recognized != null && (training || reading || lots || recipe != null)) {
                            val page = if (recipe != null) recognized.recipeRows(recipe.second)
                                else if (lots) recognized.lots(source.width)
                                else recognized.rows(crop.width,crop.height)
                            pages[area.id] = page
                            page.joinToString("\n")
                        } else recognized?.text.orEmpty()
                        rawValues[area.id] = raw
                        if (reading && area.text && raw.isNotBlank() &&
                            (recipe == null || raw.lines().any { !it.endsWith("?") })) {
                            values[area.id] = trainingStore.evaluate(area,raw).finalValue.orEmpty()
                        }
                        val text = when {
                            !area.text -> "Imagem   ·   " + b.w + " × " + b.h + " px"
                            training -> "OCR original ou exemplo"
                            lots && raw.isBlank() -> "Confira as três colunas e os números dos lotes."
                            raw.isBlank() -> "Nenhum texto reconhecido"
                            reading && area.grid != null && values[area.id].orEmpty().contains("= ?") ->
                                "Confira os campos com ? em Treinar\n" + values[area.id].orEmpty()
                            reading -> values[area.id].orEmpty()
                            else -> raw
                        }
                        if (current != revision || selecting) break
                        result.recognition = recognized?.takeIf { it.words.isNotEmpty() }
                        val display = {
                            result.image.setImageBitmap(crop)
                            if (result.label.text.toString() != text) result.label.text = text
                            Unit
                        }
                        if (reading) show[area.id] = display else display()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        if (reading) continue
                        result.recognition = null
                        result.label.text = "Falha na leitura. Tentando novamente…"
                    }
                }
                if (current == revision && !selecting) {
                    if (reading) finishReading(values,pages,show,single,blocked)
                    if (training) fillTraining(rawValues,pages)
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
        if (::outlines.isInitialized && outlines.isAttachedToWindow) wm.removeViewImmediate(outlines)
        if (::panel.isInitialized && panel.isAttachedToWindow) wm.removeViewImmediate(panel)
        stopService(Intent(this,ScreenCaptureService::class.java))
        super.onDestroy()
    }
}
