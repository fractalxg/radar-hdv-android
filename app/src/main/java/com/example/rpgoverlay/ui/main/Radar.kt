package com.example.rpgoverlay.ui.main

import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.withTransaction
import com.example.rpgoverlay.data.local.AppDatabase
import com.example.rpgoverlay.data.local.entity.*
import com.example.rpgoverlay.service.capture.ScreenCaptureService
import com.example.rpgoverlay.service.overlay.FloatingOverlayService
import com.google.gson.Gson
import com.example.rpgoverlay.service.overlay.AreaStore
import com.example.rpgoverlay.service.overlay.RecordStore
import com.example.rpgoverlay.service.overlay.SavedRecord
import com.example.rpgoverlay.domain.outputs
import kotlinx.coroutines.*
import java.io.File

private val mint = Color(0xFF70E6C2)
private val amber = Color(0xFFFFD59D)
private val ink = Color(0xFF091718)
private val panel = Color(0xFF152D2C)
private val gap = Arrangement.spacedBy(12.dp)
private fun Long.kamas() = if (this > 0) "%,d k".format(this) else "—"

@Composable
internal fun Radar(db: AppDatabase, notification: Long, start: () -> Unit, stop: () -> Unit) {
    val dao = db.marketDao()
    val records by remember { dao.getAllItemsFlow() }.collectAsState(emptyList())
    var page by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    val detail = records.find { it.id == selected }
    val pages = listOf("Início", "Histórico", "Catálogo", "Ajustes")
    BackHandler(page != 0 || selected != null) {
        if (selected != null) selected = null else page = 0
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = mint, onPrimary = ink,
        background = ink, surface = panel, secondaryContainer = Color(0xFF24514A),
        onSecondaryContainer = mint, onSurface = Color(0xFFE7F6F1))) {
        val updates = rememberRadarUpdates(notification)
        Scaffold(bottomBar = {
            NavigationBar(containerColor = panel) {
                pages.forEachIndexed { index, name ->
                    NavigationBarItem(page == index, { page = index; selected = null },
                        icon = { Text(listOf("◎", "◷", "▤", "⚙")[index], fontSize = 22.sp) },
                        label = { Text(name, fontSize = 11.sp, maxLines = 1) })
                }
            }
        }) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().widthIn(max = 880.dp)
                .padding(horizontal = 20.dp), verticalArrangement = gap) {
                Spacer(Modifier.height(4.dp))
                Text("RADAR   /   HDV", color = mint, letterSpacing = 3.sp, fontSize = 12.sp)
                if (detail != null) {
                    TextButton({ selected = null }) { Text("←  Catálogo") }
                    Details(db, detail) { selected = null }
                } else {
                    Text(listOf("Minhas áreas", "Histórico", "Catálogo", "Ajustes")[page],
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    when (page) {
                        0 -> Home(updates, start, stop)
                        1 -> History()
                        2 -> Catalog(db, records) { selected = it }
                        else -> Preferences(updates)
                    }
                }
            }
        }
    }
}

@Composable
private fun Block(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp), color = panel, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = gap, content = content)
    }
}

@Composable
private fun Home(updates: UpdateControls, start: () -> Unit, stop: () -> Unit) {
    val context = LocalContext.current
    val areas by remember(context) { AreaStore(context).changes }.collectAsState(emptyList())
    var reading by remember { mutableStateOf(false) }
    var floating by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (isActive) {
            reading = ScreenCaptureService.isReady
            floating = FloatingOverlayService.isRunning
            allowed = Settings.canDrawOverlays(context)
            delay(750)
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
        BoxWithConstraints {
            val wide = maxWidth >= 660.dp
            val session: @Composable () -> Unit = {
                Block {
                    Text(if (reading) "●  Leitura ativa" else "○  Leitura pausada", color = mint)
                    Text(if (!allowed) "Permita a janela flutuante e autorize a captura para começar."
                        else if (areas.isEmpty()) "Crie a primeira área no painel flutuante."
                        else "Confira a leitura na loja e registre os valores em Resultado. Consulte o Histórico para comparar preços.")
                    if (!reading || !floating) Button(start, Modifier.fillMaxWidth()) {
                        Text(if (reading) "Mostrar painel" else "Ativar Radar")
                    }
                    if (reading || floating) OutlinedButton(stop, Modifier.fillMaxWidth()) { Text("Encerrar sessão") }
                }
            }
            val summary: @Composable () -> Unit = {
                Block {
                    Text("Definições salvas", color = amber)
                    Text(areas.size.toString(), style = MaterialTheme.typography.displaySmall)
                    val fields = areas.flatMap { it.outputs() }
                    Text("Texto   " + fields.count { it.text && it.listMode == null } + "   Imagem   " + fields.count { !it.text } + "   Listas   " + fields.count { it.text && it.listMode != null }, color = mint)
                }
            }
            if (wide) Row(horizontalArrangement = gap) {
                Box(Modifier.weight(1f)) { session() }
                Box(Modifier.weight(1f)) { summary() }
            } else Column(verticalArrangement = gap) { session(); summary() }
        }
        if (areas.isEmpty()) {
            Text("Primeira leitura", style = MaterialTheme.typography.titleLarge)
            Text("Abra o painel, volte ao jogo e toque em Criar área. O modo de desenho intercepta os toques até você conferir ou cancelar.")
        } else {
            Text("Identificações", style = MaterialTheme.typography.titleLarge)
            areas.forEach { area ->
                Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(16.dp)).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                    Column(Modifier.weight(1f)) {
                        Text(area.name, fontWeight = FontWeight.Bold)
                        Text(area.box.w.toString() + " × " + area.box.h + " px   ·   " +
                            if (area.width > area.height) "Paisagem" else "Retrato", fontSize = 13.sp)
                    }
                    Text(if (area.grid != null) "Elementos · " + area.grid.count else if (!area.children.isNullOrEmpty()) "Campos · " + area.outputs().size else if (area.text) "Texto" else "Imagem", color = mint)
                }
            }
        }
        UpdateRow(updates)
        Text("Radar HDV   ·   v" + updates.version, Modifier.padding(vertical = 16.dp), color = mint)
    }
}

@Composable
private fun History() {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var records by remember { mutableStateOf<List<SavedRecord>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    LaunchedEffect(query,offset,refresh) {
        failed = false
        records = null
        delay(180)
        try {
            records = withContext(Dispatchers.IO) {
                RecordStore(context).use { it.search(query,offset) }
            }
            scroll.scrollToItem(0)
        } catch (error: android.database.SQLException) {
            failed = true
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(query,{ query = it; offset = 0 },Modifier.weight(1f),
            label = { Text("Item, área ou preço") },singleLine = true)
        TextButton({ refresh++ }) { Text("Atualizar") }
    }
    val data = records
    when {
        failed -> Text("Falha ao consultar registros. Toque em Atualizar.",color = amber)
        data == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        data.isEmpty() -> Text(if (query.isBlank()) "Abra Resultado, permita o registro de uma área e salve a primeira leitura."
            else "Nenhum registro encontrado.")
        else -> LazyColumn(state = scroll,verticalArrangement = gap,contentPadding = PaddingValues(bottom = 18.dp)) {
            items(data.take(5)) { record ->
                Block {
                    Text(record.body.substringBefore('\n'), color = mint, fontSize = 13.sp)
                    for (bytes in listOfNotNull(record.item,record.ingredients)) {
                        val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap() }
                        if (bitmap != null) Image(bitmap,"Recorte salvo",Modifier.heightIn(max=170.dp).widthIn(max=480.dp))
                    }
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(record.body.substringAfter('\n'))
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ offset -= 5 },enabled = offset > 0) { Text("Anterior") }
                    Text("Página " + (offset/5+1),Modifier.padding(top=12.dp))
                    TextButton({ offset += 5 },enabled = data.size > 5) { Text("Próxima") }
                }
            }
        }
    }
}

@Composable
private fun UpdateRow(updates: UpdateControls) {
    updates.available?.let { tag -> Button(updates.install) { Text("Atualizar para $tag") } }
}

@Composable
private fun Preferences(updates: UpdateControls) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("dev_config", 0) }
    var speed by remember { mutableLongStateOf(prefs.getLong("scan_interval_ms", 350)) }
    fun refresh() {
        if (FloatingOverlayService.isRunning && Settings.canDrawOverlays(context))
            context.startService(Intent(context, FloatingOverlayService::class.java)
                .setAction(FloatingOverlayService.ACTION_REFRESH_SETTINGS))
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
        Block {
            Text("Intervalo de leitura", color = mint)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = gap) {
                listOf(150L, 350L, 500L, 800L, 1200L).forEach { ms ->
                    FilterChip(speed == ms, {
                        speed = ms
                        prefs.edit().putLong("scan_interval_ms", ms).apply()
                        refresh()
                    }, { Text("$ms ms") })
                }
            }
            Text("As prévias ficam na memória. Registros, miniaturas selecionadas, áreas e correções ficam no aparelho.")
        }
        Block {
            Text("Atualizações", color = mint)
            Text("Versão instalada   " + updates.version)
            OutlinedButton(updates.check) { Text("Verificar agora") }
            UpdateRow(updates)
        }
    }
}

@Composable
private fun Product(record: MarketItemEntity, open: (() -> Unit)? = null) {
    val image by produceState<android.graphics.Bitmap?>(null, record.imagePath, record.atualizadoEm) {
        value = withContext(Dispatchers.IO) {
            record.imagePath.takeIf { it.isNotBlank() }?.let { BitmapFactory.decodeFile(it) }
        }
    }
    Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(18.dp))
        .then(if (open != null) Modifier.clickable(onClick = open) else Modifier).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.size(48.dp)) }
        Column(Modifier.weight(1f)) {
            Text(record.nome, fontWeight = FontWeight.Bold)
            Text("Nv. " + record.nivel + "  " + record.categoria, fontSize = 13.sp, color = mint)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(record.ultimoPrecoMinimo.kamas(), color = amber)
            Text("Média " + record.ultimoPrecoMedio.kamas(), fontSize = 12.sp)
        }
    }
}

@Composable
private fun Catalog(db: AppDatabase, records: List<MarketItemEntity>, open: (Long) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableIntStateOf(0) }
    val listed by remember { db.marketDao().listedItems() }.collectAsState(emptyList())
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("Buscar item") })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = gap) {
        listOf("Recentes", "Menor preço", "A–Z", "Com anúncios").forEachIndexed { i, s ->
            FilterChip(order == i, { order = i }, { Text(s) })
        }
    }
    val matches = records.filter { it.nome.contains(query.trim(), true) }
    val result = when (order) {
        1 -> matches.sortedBy { if (it.ultimoPrecoMinimo > 0) it.ultimoPrecoMinimo else Long.MAX_VALUE }
        2 -> matches.sortedBy { it.nome.lowercase() }
        3 -> matches.filter { it.id in listed }
        else -> matches
    }
    Text(if (result.isEmpty()) "Nenhum item encontrado" else result.size.toString() + " itens")
    LazyColumn(verticalArrangement = gap) {
        items(result, key = { it.id }) { record -> Product(record) { open(record.id) } }
    }
}

private inline fun <reified T> parse(json: String): List<T> =
    runCatching { Gson().fromJson(json, Array<T>::class.java)?.toList().orEmpty() }.getOrDefault(emptyList())

@Composable
private fun Details(db: AppDatabase, record: MarketItemEntity, close: () -> Unit) {
    val dao = db.marketDao()
    val listings by remember(record.id) { dao.listings(record.id) }.collectAsState(emptyList())
    val prices by remember(record.id) { dao.prices(record.id) }.collectAsState(emptyList())
    val stats = remember(record.baseStatsJson) { parse<BaseStatRange>(record.baseStatsJson) }
    var quality by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    pending?.let { (question, action) ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(question) },
            confirmButton = { TextButton({ pending = null; scope.launch { action() } }) { Text("Confirmar") } },
            dismissButton = { TextButton({ pending = null }) { Text("Cancelar") } })
    }
    LazyColumn(verticalArrangement = gap) {
        item {
            Product(record)
            Text("Atualizado em " + java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(record.atualizadoEm)), Modifier.padding(vertical = 10.dp))
        }
        item {
            Block {
                Text("Preços por lote", color = mint)
                if (prices.isEmpty()) Text("Sem registros")
                prices.distinctBy { it.quantidadeLote }.forEach {
                    Text("× " + it.quantidadeLote + "     " + it.precoKamas.kamas())
                }
            }
        }
        if (stats.isNotEmpty()) item {
            Block {
                Text("Características base", color = mint)
                stats.forEach { Text(it.nome + "    " + it.min + " – " + it.max) }
                TextButton({
                    pending = Pair("Limpar características base?", suspend {
                        dao.getItemById(record.id)?.let { dao.upsertItem(it.copy(baseStatsJson = "")) }
                        Unit
                    })
                }) { Text("Limpar base") }
            }
        }
        item {
            Text("Anúncios · " + listings.size, style = MaterialTheme.typography.titleLarge)
            TextButton({ quality = !quality }) { Text(if (quality) "Qualidade ↓" else "Preço ↑") }
        }
        items(if (quality) listings.sortedByDescending { it.qualidadePercentual } else listings,
            key = { it.id }) { offer ->
            Block {
                Text(offer.precoKamas.kamas() + "    %.0f%%".format(offer.qualidadePercentual), color = amber)
                parse<UniqueStatValue>(offer.statsJson).forEach { value ->
                    val base = stats.find { it.nome.trim().equals(value.nome.trim(), true) }
                    Text(value.nome + "   " + value.valor + (base?.let { "  (" + it.min + "–" + it.max + ")" } ?: ""),
                        color = if (base != null && value.valor >= base.max) mint else Color.White)
                }
                TextButton({
                    pending = Pair("Remover anúncio?", suspend { dao.deleteListingById(offer.id) })
                }) { Text("Remover anúncio") }
            }
        }
        item {
            TextButton({
                pending = Pair("Excluir item, preços e anúncios?", suspend {
                    db.withTransaction {
                        dao.deleteListingsForItem(record.id)
                        dao.deletePricesForItem(record.id)
                        dao.deleteItem(record)
                    }
                    if (record.imagePath.isNotBlank()) withContext(Dispatchers.IO) { File(record.imagePath).delete() }
                    close()
                })
            }) { Text("Excluir item", color = MaterialTheme.colorScheme.error) }
        }
    }
}
