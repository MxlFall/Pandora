package com.mxlfall.pandora

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.FileObserver
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.ViewCompact
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.FilePresent
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.window.Popup
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * O Pandora navega diretamente no armazenamento compartilhado autorizado.
 * Nunca abre uma página intermediária de dispositivos: a Home escolhe a raiz.
 */
class LocalExplorerActivity : ComponentActivity() {
    private var foregroundRevision by mutableIntStateOf(0)
    override fun onResume() {
        super.onResume()
        foregroundRevision++
    }
    companion object {
        const val EXTRA_ROOT = "storageRoot"
    }

    private fun canManageFiles(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PandoraTheme { ExplorerScreen() } }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ExplorerScreen() {
        val initialRoot = remember {
            intent.getStringExtra(EXTRA_ROOT)?.let(::File)
                ?.takeIf { it.isDirectory && it.canRead() }
                ?: Environment.getExternalStorageDirectory()
        }
        val settings = remember { ExplorerSettings(this@LocalExplorerActivity) }
        var allowed by remember { mutableStateOf(canManageFiles()) }
        var tabs by remember { mutableStateOf(listOf(ExplorerWindowTab(0, initialRoot, initialRoot))) }
        var activeTabId by remember { mutableIntStateOf(0) }
        var nextTabId by remember { mutableIntStateOf(1) }
        val activeWindow = tabs.first { it.id == activeTabId }
        val current = activeWindow.folder
        var files by remember { mutableStateOf<List<File>>(emptyList()) }
        var visible by remember { mutableStateOf<List<File>>(emptyList()) }
        var fileMeta by remember { mutableStateOf<Map<String, ExplorerFileMeta>>(emptyMap()) }
        var refresh by remember { mutableIntStateOf(0) }
        var refreshJob by remember { mutableStateOf<Job?>(null) }
        var options by remember { mutableStateOf(settings.load(initialRoot)) }
        var applyAll by remember { mutableStateOf(settings.applyToAll) }
        var topMenu by remember { mutableStateOf(false) }
        var viewMenu by remember { mutableStateOf(false) }
        var newMenu by remember { mutableStateOf(false) }
        var moreMenu by remember { mutableStateOf(false) }
        var bottomNewMenu by remember { mutableStateOf(false) }
        var selectionMode by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
        var selectionAnchor by remember { mutableStateOf<String?>(null) }
        var rangeMode by remember { mutableStateOf(false) }
        val itemBounds = remember { HashMap<String, Rect>() }
        val containerOrigin = remember { arrayOfNulls<Offset>(1) }
        val containerHeight = remember { arrayOfNulls<Int>(1) }
        var selectionDragActive by remember { mutableStateOf(false) }
        val listState = rememberLazyListState()
        val gridState = rememberLazyGridState()
        var pending by remember { mutableStateOf<TransferRequest?>(null) }
        var busy by remember { mutableStateOf(false) }
        var searchMode by remember { mutableStateOf(false) }
        var searchTerm by remember { mutableStateOf("") }
        var dialog by remember { mutableStateOf<String?>(null) }
        var inputName by remember { mutableStateOf("") }
        var target by remember { mutableStateOf<File?>(null) }
        var infoTargets by remember { mutableStateOf<List<File>>(emptyList()) }
        var trashCandidates by remember { mutableStateOf<List<File>>(emptyList()) }
        var batchFiles by remember { mutableStateOf<List<File>>(emptyList()) }
        var batchMode by remember { mutableStateOf(RenameMode.NAME_NUMBER) }
        var batchText by remember { mutableStateOf("Arquivo") }
        var batchStart by remember { mutableStateOf("1") }
        val trash = remember { PandoraTrash(this@LocalExplorerActivity) }
        var notice by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()

        val legacyPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { allowed = canManageFiles() }
        val specialPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { allowed = canManageFiles() }

        fun askPermission() {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    specialPermission.launch(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + packageName))
                    )
                } catch (_: Exception) {
                    specialPermission.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                legacyPermission.launch(arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE
                ))
            }
        }

        fun navigateTo(folder: File) {
            tabs = tabs.map { if (it.id == activeTabId) it.copy(folder = folder) else it }
        }

        fun openTab(folder: File = current, root: File = activeWindow.root) {
            if (tabs.size >= 8) {
                notice = "Limite de oito janelas abertas."
                return
            }
            val id = nextTabId++
            tabs = tabs + ExplorerWindowTab(id, root, folder)
            activeTabId = id
            selected = emptySet()
            selectionMode = false
        }

        fun closeTab(id: Int) {
            if (tabs.size == 1) {
                finish()
                return
            }
            val remaining = tabs.filterNot { it.id == id }
            tabs = remaining
            if (activeTabId == id) activeTabId = remaining.last().id
            selected = emptySet()
            selectionMode = false
        }

        fun switchTab(id: Int) {
            if (tabs.any { it.id == id }) {
                activeTabId = id
                selected = emptySet()
                selectionMode = false
            }
        }

        fun saveOptions(next: ExplorerOptions) {
            options = next
            settings.save(current, next)
        }

        fun goBack() {
            if (busy) return
            when {
                dialog != null -> dialog = null
                searchMode -> { searchMode = false; searchTerm = "" }
                selectionMode -> { selectionMode = false; selected = emptySet() }
                current.absolutePath == activeWindow.root.absolutePath -> finish()
                else -> navigateTo(current.parentFile?.takeIf {
                    it.absolutePath.startsWith(activeWindow.root.absolutePath + File.separator)
                        || it.absolutePath == activeWindow.root.absolutePath
                } ?: activeWindow.root)
            }
        }
        BackHandler { goBack() }

        LaunchedEffect(activeTabId, current.absolutePath) {
            options = settings.load(current)
            selectionMode = false
            selected = emptySet()
            searchMode = false
            searchTerm = ""
        }
        LaunchedEffect(activeTabId, current.absolutePath, refresh, allowed, foregroundRevision) {
            val result: Pair<List<File>, Map<String, ExplorerFileMeta>> = if (allowed) withContext(Dispatchers.IO) {
                val list = current.listFiles()?.toList() ?: emptyList()
                val meta = list.associate { item ->
                    item.absolutePath to ExplorerFileMeta(
                        size = if (item.isDirectory) 0L else item.length(),
                        directory = item.isDirectory,
                        lastModified = item.lastModified()
                    )
                }
                list to meta
            } else emptyList<File>() to emptyMap()
            files = result.first
            fileMeta = result.second
        }

        LaunchedEffect(files, options, searchTerm) {
            visible = withContext(Dispatchers.IO) {
                options.visibleAndSorted(files).filter {
                    it.name.contains(searchTerm, ignoreCase = true)
                }
            }
        }

        DisposableEffect(activeTabId, current.absolutePath, allowed) {
            val observer = if (allowed && current.isDirectory) {
                object : FileObserver(
                    current.absolutePath,
                    CREATE or DELETE or MOVED_TO or MOVED_FROM or CLOSE_WRITE
                ) {
                    override fun onEvent(event: Int, path: String?) {
                        runOnUiThread {
                            refreshJob?.cancel()
                            refreshJob = scope.launch {
                                delay(350)
                                refresh++
                            }
                        }
                    }
                }.also { it.startWatching() }
            } else null
            onDispose {
                observer?.stopWatching()
                refreshJob?.cancel()
            }
        }

        val visiblePaths = rememberUpdatedState(visible.map { it.absolutePath }.toSet())

        LaunchedEffect(selectionMode) {
            if (!selectionMode) {
                selectionAnchor = null
                rangeMode = false
            }
        }

        LaunchedEffect(visible) {
            val anchor = selectionAnchor
            if (anchor != null && visible.none { it.absolutePath == anchor }) {
                selectionAnchor = null
            }
        }

        fun toggleSelected(path: String) {
            if (rangeMode) {
                val anchor = selectionAnchor
                if (anchor == null) {
                    selectionAnchor = path
                    selected = selected + path
                } else {
                    selected = ExplorerSelection.rangeUnion(
                        selected, visible.map { it.absolutePath }, anchor, path
                    )
                    selectionAnchor = null
                }
            } else {
                selected = if (path in selected) selected - path else selected + path
            }
        }

        fun trackItemBounds(path: String): Modifier = Modifier
            .onGloballyPositioned { coords -> itemBounds[path] = coords.boundsInRoot() }

        fun itemAt(position: Offset): String? {
            val paths = visiblePaths.value
            return itemBounds.entries.firstOrNull { (other, bounds) ->
                other in paths &&
                    position.x >= bounds.left && position.x <= bounds.right &&
                    position.y >= bounds.top && position.y <= bounds.bottom
            }?.key
        }

        fun selectionDragModifier(onScroll: suspend (Float) -> Unit): Modifier = Modifier.pointerInput(Unit) {
            val slop = with(density) { 12.dp.toPx() }
            val edge = with(density) { 48.dp.toPx() }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var activated = false
                var addMode = true
                var lastHit: String? = null
                var autoScroll: Job? = null
                var autoDirection = 0f
                val updateAutoScroll: (Offset) -> Unit = { position ->
                    val origin = containerOrigin[0]
                    val height = containerHeight[0]
                    if (origin != null && height != null) {
                        val direction = when {
                            position.y < origin.y + edge -> -1f
                            position.y > origin.y + height - edge -> 1f
                            else -> 0f
                        }
                        if (direction != autoDirection) {
                            autoScroll?.cancel()
                            autoScroll = null
                            autoDirection = direction
                            if (direction != 0f) {
                                autoScroll = scope.launch {
                                    while (true) {
                                        onScroll(direction)
                                        delay(70)
                                    }
                                }
                            }
                        }
                    }
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val origin = containerOrigin[0]
                        val position = if (origin == null) change.position
                        else Offset(origin.x + change.position.x, origin.y + change.position.y)
                        if (!activated) {
                            if (selectionDragActive) {
                                val firstHit = itemAt(position) ?: break
                                activated = true
                                selectionMode = true
                                addMode = firstHit !in selected
                                if (addMode) selected = selected + firstHit
                                lastHit = firstHit
                                updateAutoScroll(position)
                            } else {
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (dx * dx + dy * dy > slop * slop) break
                            }
                        } else {
                            change.consume()
                            val hit = itemAt(position)
                            if (hit != null && hit != lastHit) {
                                lastHit = hit
                                selected = if (addMode) selected + hit else selected - hit
                            }
                            updateAutoScroll(position)
                        }
                    }
                } finally {
                    autoScroll?.cancel()
                    selectionDragActive = false
                }
            }
        }

        fun chooseFiles(move: Boolean) {
            val chosen = visible.filter { it.absolutePath in selected }
            if (chosen.isEmpty()) return
            pending = TransferRequest(chosen, move)
            selectionMode = false
            selected = emptySet()
        }

        fun pasteFiles() {
            val task = pending ?: return
            if (busy) return
            busy = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        LocalFileOperations.transfer(task.items, current, task.move)
                    }
                    notice = result.summary()
                    pending = null
                    refresh++
                } catch (e: Exception) {
                    notice = e.message ?: "Não foi possível transferir os arquivos."
                } finally {
                    busy = false
                }
            }
        }

        fun shareSelected() {
            val chosen = visible.filter { it.absolutePath in selected }
            if (chosen.isEmpty() || chosen.any { !it.isFile }) {
                notice = "Compartilhamento disponível apenas para arquivos."
                return
            }
            try {
                val uris = ArrayList(chosen.map {
                    FileProvider.getUriForFile(this@LocalExplorerActivity, packageName + ".files", it)
                })
                val share = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(share, "Compartilhar arquivo"))
                moreMenu = false
                selected = emptySet()
                selectionMode = false
            } catch (e: Exception) {
                notice = "Não foi possível compartilhar: " + (e.message ?: "erro de acesso")
            }
        }

        if (dialog != null) {
            val action = dialog!!
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = {
                    Text(when (action) {
                        "newFolder" -> "Nova pasta"
                        "newText" -> "Novo arquivo de texto"
                        "newFile" -> "Novo arquivo"
                        "rename" -> "Renomear"
                        else -> "Confirmar movimentação"
                    })
                },
                text = {
                    if (action == "move") Text(
                        "O Pandora verificará a cópia antes de remover a origem, incluindo pastas. " +
                            "Confirme o destino antes de continuar."
                    ) else OutlinedTextField(
                        value = inputName,
                        onValueChange = { inputName = it },
                        label = { Text("Nome") }, singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (action == "move") {
                            dialog = null
                            pasteFiles()
                        } else if (!busy) {
                            val name = inputName.trim()
                            val filename = if (action == "newText" && !name.endsWith(".txt", true))
                                name + ".txt" else name
                            if (name.isEmpty() || '/' in name || name == "." || name == "..") {
                                notice = "Nome inválido."
                                dialog = null
                            } else {
                                busy = true
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            if (action == "rename") {
                                                val original = target ?: error("Selecione um arquivo.")
                                                val destination = File(original.parentFile, name)
                                                require(!destination.exists() || destination == original) {
                                                    "Já existe outro arquivo com esse nome."
                                                }
                                                require(destination == original || original.renameTo(destination)) {
                                                    "Não foi possível renomear."
                                                }
                                            } else {
                                                val created = File(current, filename)
                                                require(!created.exists()) { "Esse nome já existe." }
                                                val ok = if (action == "newFolder") created.mkdir() else created.createNewFile()
                                                require(ok) { "Não foi possível criar o item." }
                                            }
                                        }
                                        notice = if (action == "rename") "Nome atualizado." else "Criado: $filename"
                                        refresh++
                                        dialog = null
                                        target = null
                                    } catch (e: Exception) {
                                        notice = e.message ?: "Operação não permitida."
                                        dialog = null
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        }
                    }) { Text(if (action == "move") "Mover" else "Salvar") }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = null }) { Text("Cancelar") }
                }
            )
        }

        if (infoTargets.isNotEmpty()) {
            FilePropertiesDialog(targets = infoTargets, onDismiss = { infoTargets = emptyList() })
        }

        if (trashCandidates.isNotEmpty()) {
            val chosen = trashCandidates
            var recoverable by remember(chosen){mutableStateOf(true)}
            var summary by remember(chosen){mutableStateOf("Calculando tamanho…")}
            LaunchedEffect(chosen){
                val stats=withContext(Dispatchers.IO){FileStatistics.calculate(chosen)}
                val bytes=android.text.format.Formatter.formatFileSize(this@LocalExplorerActivity,stats.bytes)
                val qualifier=if(stats.truncated||stats.inaccessible>0)"≥ " else ""
                summary="${stats.files} arquivo(s) · ${stats.folders+chosen.count{it.isDirectory}} pasta(s) · $qualifier$bytes"
            }
            AlertDialog(
                onDismissRequest = { trashCandidates = emptyList() },
                title = { Text("Apagar") },
                text = { Column {
                    Text(summary)
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Checkbox(checked=recoverable,onCheckedChange={recoverable=it})
                        Text("Mover para a lixeira")
                    }
                    if(!recoverable)Text("A exclusão será permanente. Não será possível recuperar os itens.")
                } },
                confirmButton = {
                    TextButton(onClick = {
                        trashCandidates = emptyList()
                        busy = true
                        scope.launch {
                            try {
                                val report = withContext(Dispatchers.IO) {
                                    val saf=PandoraSafStorage(this@LocalExplorerActivity){
                                        getExternalFilesDirs(null).drop(1).mapNotNull{it?.parentFile?.parentFile?.parentFile?.parentFile}
                                    }
                                    PandoraFileTasks.locks.withPaths(chosen.map{it.canonicalPath}){
                                        trash.deleteSelection(chosen,!recoverable,saf::delete){saf.useSaf(requireNotNull(it.parentFile))}
                                    }
                                }
                                notice = report.summary(if(recoverable)"movido(s) para a lixeira" else "excluído(s) definitivamente")
                                refresh++
                                selected = emptySet()
                                selectionMode = false
                            } catch (e: Exception) {
                                notice = e.message ?: "Falha ao mover para a lixeira."
                            } finally { busy = false }
                        }
                    }) { Text(if(recoverable)"Mover para a lixeira" else "Excluir definitivamente") }
                },
                dismissButton = {
                    TextButton(onClick = { trashCandidates = emptyList() }) { Text("Cancelar") }
                }
            )
        }

        if (batchFiles.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { batchFiles = emptyList() },
                title = { Text("Renomear em lote") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Selecionados: " + batchFiles.size)
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            TextButton(onClick = { batchMode = RenameMode.NAME_NUMBER }) {
                                Text(if (batchMode == RenameMode.NAME_NUMBER) "✓ Nome + número" else "Nome + número")
                            }
                            TextButton(onClick = { batchMode = RenameMode.PREFIX_ORIGINAL }) {
                                Text(if (batchMode == RenameMode.PREFIX_ORIGINAL) "✓ Prefixo" else "Prefixo")
                            }
                        }
                        OutlinedTextField(
                            value = batchText, onValueChange = { batchText = it },
                            label = { Text(if (batchMode == RenameMode.NAME_NUMBER) "Nome base" else "Prefixo") },
                            singleLine = true
                        )
                        if (batchMode == RenameMode.NAME_NUMBER) {
                            OutlinedTextField(
                                value = batchStart, onValueChange = { batchStart = it },
                                label = { Text("Número inicial") }, singleLine = true
                            )
                        }
                        val preview = runCatching {
                            BatchRename.plan(batchFiles, batchMode, batchText, batchStart.toInt())
                        }.getOrNull()
                        if (preview != null) {
                            preview.take(3).forEach { Text(it.source.name + " → " + it.target.name,
                                style = MaterialTheme.typography.bodySmall) }
                        } else {
                            Text("Confira nome, número e possíveis duplicidades.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val chosen = batchFiles
                        batchFiles = emptyList()
                        busy = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    BatchRename.apply(BatchRename.plan(
                                        chosen, batchMode, batchText,
                                        batchStart.toIntOrNull() ?: -1
                                    ))
                                }
                                notice = result
                                refresh++
                            } catch (e: Exception) {
                                notice = e.message ?: "Falha na renomeação em lote."
                            } finally {
                                busy = false
                                selected = emptySet()
                                selectionMode = false
                            }
                        }
                    }) { Text("Renomear") }
                },
                dismissButton = {
                    TextButton(onClick = { batchFiles = emptyList() }) { Text("Cancelar") }
                }
            )
        }

        val tabSwipe = Modifier.pointerInput(activeTabId, tabs.size, selectionMode) {
            var traveled = 0f
            detectHorizontalDragGestures(
                onDragEnd = {
                    if (!selectionMode && kotlin.math.abs(traveled) >= 100f && tabs.size > 1) {
                        val position = tabs.indexOfFirst { it.id == activeTabId }
                        val next = if (traveled < 0) position + 1 else position - 1
                        if (next in tabs.indices) switchTab(tabs[next].id)
                    }
                    traveled = 0f
                },
                onHorizontalDrag = { change, distance ->
                    traveled += distance
                    change.consume()
                }
            )
        }

        Scaffold(
            topBar = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { goBack() }) {
                            Icon(
                                if (selectionMode) Icons.Outlined.Close else Icons.Outlined.ArrowBack,
                                contentDescription = if (selectionMode) "Cancelar seleção" else "Voltar"
                            )
                        }
                        if (searchMode && !selectionMode) {
                            TextField(
                                value = searchTerm,
                                onValueChange = { searchTerm = it },
                                placeholder = { Text("Pesquisar") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent
                                )
                            )
                            IconButton(onClick = { searchMode = false; searchTerm = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Fechar pesquisa")
                            }
                        } else if (selectionMode) {
                            Text(
                                selected.size.toString() + "/" + visible.size,
                                modifier = Modifier.weight(1f).padding(start = 5.dp),
                                style = MaterialTheme.typography.titleLarge
                            )
                            if (rangeMode) {
                                Text(
                                    if (selectionAnchor == null) "intervalo" else "escolha o fim",
                                    modifier = Modifier.padding(start = 5.dp),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            val allSelected = visible.isNotEmpty() &&
                                selected.size == visible.size
                            IconButton(onClick = {
                                selected = if (allSelected) emptySet()
                                    else visible.map { it.absolutePath }.toSet()
                            }) {
                                Icon(
                                    Icons.Outlined.SelectAll,
                                    contentDescription = if (allSelected) "Desmarcar todos" else "Selecionar todos"
                                )
                            }
                        } else {
                            WindowTabs(
                                tabs = tabs,
                                active = activeTabId,
                                onSwitch = { switchTab(it) },
                                onClose = { closeTab(it) },
                                onAdd = { openTab() },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { searchMode = true }) {
                                Icon(Icons.Outlined.Search, contentDescription = "Pesquisar")
                            }
                        }
                        Box {
                            IconButton(onClick = { topMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Opções")
                            }
                            DropdownMenu(
                                expanded = topMenu,
                                onDismissRequest = { topMenu = false }
                            ) {
                                if (!selectionMode) {
                                    DropdownMenuItem(
                                        text = { Text("Novo") },
                                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                                        onClick = { topMenu = false; newMenu = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Visualizar") },
                                        leadingIcon = { Icon(Icons.Outlined.List, contentDescription = null) },
                                        onClick = { topMenu = false; viewMenu = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Selecionar") },
                                        leadingIcon = { Icon(Icons.Outlined.CheckBox, contentDescription = null) },
                                        onClick = { topMenu = false; selectionMode = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Nova janela") },
                                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                                        onClick = { topMenu = false; openTab() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Armazenamento interno em janela") },
                                        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                                        onClick = {
                                            topMenu = false
                                            val root = Environment.getExternalStorageDirectory()
                                            openTab(root, root)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Cartão SD em janela") },
                                        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                                        onClick = {
                                            topMenu = false
                                            val removable = getExternalFilesDirs(null).drop(1)
                                                .firstNotNullOfOrNull { appDir ->
                                                    appDir?.absolutePath
                                                        ?.substringBefore("/Android/")
                                                        ?.let(::File)
                                                }
                                            if (removable != null && removable.isDirectory && removable.canRead()) {
                                                openTab(removable, removable)
                                            } else notice = "Cartão SD indisponível."
                                        }
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text(if (rangeMode) "Intervalo: ativado" else "Selecionar por intervalo") },
                                        leadingIcon = { Icon(Icons.Outlined.DateRange, contentDescription = null) },
                                        onClick = {
                                            rangeMode = !rangeMode
                                            selectionAnchor = null
                                            topMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Inverter seleção") },
                                        leadingIcon = { Icon(Icons.Outlined.InvertColors, contentDescription = null) },
                                        enabled = visible.isNotEmpty(),
                                        onClick = {
                                            selected = ExplorerSelection.invert(visible.map { it.absolutePath }, selected)
                                            topMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Limpar seleção") },
                                        leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                                        enabled = selected.isNotEmpty(),
                                        onClick = {
                                            selected = emptySet()
                                            topMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Propriedades") },
                                        leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                        enabled = selected.isNotEmpty(),
                                        onClick = {
                                            infoTargets = visible.filter { it.absolutePath in selected }
                                            topMenu = false
                                            selectionMode = false
                                            selected = emptySet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Compartilhar") },
                                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                        enabled = selected.isNotEmpty(),
                                        onClick = { topMenu = false; shareSelected() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Renomear em lote") },
                                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                                        enabled = selected.size > 1,
                                        onClick = {
                                            batchFiles = visible.filter { it.absolutePath in selected }
                                            topMenu = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Compactar (em desenvolvimento)") },
                                    leadingIcon = { Icon(Icons.Outlined.FolderCopy, contentDescription = null) },
                                    onClick = {
                                        topMenu = false
                                        notice = "Compactação estará disponível no módulo Compactador."
                                    }
                                )
                            }
                            DropdownMenu(
                                expanded = newMenu,
                                onDismissRequest = { newMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Pasta") },
                                    leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                                    onClick = { newMenu = false; dialog = "newFolder"; inputName = "" }
                                )
                                DropdownMenuItem(
                                    text = { Text("Arquivo de texto") },
                                    leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                                    onClick = { newMenu = false; dialog = "newText"; inputName = "" }
                                )
                                DropdownMenuItem(
                                    text = { Text("Arquivo") },
                                    leadingIcon = { Icon(Icons.Outlined.FilePresent, contentDescription = null) },
                                    onClick = { newMenu = false; dialog = "newFile"; inputName = "" }
                                )
                            }
                            DropdownMenu(
                                expanded = viewMenu,
                                onDismissRequest = { viewMenu = false }
                            ) {
                                ExplorerViewMenu(
                                    options = options,
                                    applyToAll = applyAll,
                                    onOptions = { saveOptions(it) },
                                    onApplyAll = {
                                        settings.enableForAll(current, options, it)
                                        applyAll = it
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val segments = current.absolutePath.trim('/').split('/')
                        Text("/", style = MaterialTheme.typography.bodyMedium)
                        segments.forEachIndexed { index, part ->
                            val candidate = File("/" + segments.take(index + 1).joinToString("/"))
                            Text("  >  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                part,
                                modifier = Modifier.clickable {
                                    if (candidate.absolutePath.startsWith(initialRoot.absolutePath)) {
                                        navigateTo(candidate)
                                    } else if (candidate.absolutePath == initialRoot.absolutePath) {
                                        navigateTo(activeWindow.root)
                                    }
                                },
                                maxLines = 1,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Divider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            },
            bottomBar = {
                if (pending != null) {
                    val operation = pending!!
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (operation.move) dialog = "move" else pasteFiles()
                            },
                            enabled = !busy
                        ) { Text(if (busy) "Aguarde" else "Colar") }
                        Box {
                            TextButton(onClick = { bottomNewMenu = true }, enabled = !busy) {
                                Icon(Icons.Outlined.Add, contentDescription = null)
                                Text("Novo")
                            }
                            DropdownMenu(
                                expanded = bottomNewMenu,
                                onDismissRequest = { bottomNewMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Pasta") },
                                    onClick = {
                                        bottomNewMenu = false
                                        inputName = ""
                                        dialog = "newFolder"
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Arquivo de texto") },
                                    onClick = {
                                        bottomNewMenu = false
                                        inputName = ""
                                        dialog = "newText"
                                    }
                                )
                            }
                        }
                        TextButton(onClick = { pending = null }, enabled = !busy) {
                            Icon(Icons.Outlined.Close, contentDescription = null)
                            Text("Cancelar")
                        }
                    }
                } else if (selectionMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomAction("Copiar", Icons.Outlined.ContentCopy, Modifier.weight(1f),
                            selected.isNotEmpty() && !busy) { chooseFiles(false) }
                        BottomAction("Cortar", Icons.Outlined.ContentCut, Modifier.weight(1f),
                            selected.isNotEmpty() && !busy) { chooseFiles(true) }
                        BottomAction("Apagar", Icons.Outlined.DeleteOutline, Modifier.weight(1f),
                            selected.isNotEmpty() && !busy) {
                            trashCandidates = visible.filter { it.absolutePath in selected }
                        }
                        BottomAction("Renomear", Icons.Outlined.DriveFileRenameOutline, Modifier.weight(1f),
                            selected.isNotEmpty() && !busy) {
                            if (selected.size > 1) {
                                batchFiles = visible.filter { it.absolutePath in selected }
                            } else {
                                target = visible.firstOrNull { it.absolutePath in selected }
                                inputName = target?.name ?: ""
                                dialog = "rename"
                                selected = emptySet()
                                selectionMode = false
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            BottomAction("Mais", Icons.Outlined.MoreVert, Modifier.fillMaxWidth(),
                                selected.isNotEmpty() && !busy) { moreMenu = true }
                            DropdownMenu(
                                expanded = moreMenu,
                                onDismissRequest = { moreMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Compartilhar") },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                    onClick = { shareSelected() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Propriedades") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                    onClick = {
                                        infoTargets = visible.filter { it.absolutePath in selected }
                                        moreMenu = false
                                        selectionMode = false
                                        selected = emptySet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Renomear em lote") },
                                    leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                                    enabled = selected.size > 1,
                                    onClick = {
                                        batchFiles = visible.filter { it.absolutePath in selected }
                                        moreMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Compactar (em desenvolvimento)") },
                                    leadingIcon = { Icon(Icons.Outlined.FolderCopy, contentDescription = null) },
                                    onClick = {
                                        moreMenu = false
                                        notice = "Compactação estará disponível no módulo Compactador."
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Mover para") },
                                    leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                                    onClick = { moreMenu = false; chooseFiles(true) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copiar para") },
                                    leadingIcon = { Icon(Icons.Outlined.FolderCopy, contentDescription = null) },
                                    onClick = { moreMenu = false; chooseFiles(false) }
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (!allowed) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("O Pandora precisa de acesso ao armazenamento compartilhado.")
                        Button(onClick = { askPermission() }) {
                            Text("Autorizar gerenciamento de arquivos")
                        }
                    }
                } else {
                    if (options.layout == ExplorerLayout.GRID) {
                        val size = when (options.previewSize) {
                            PreviewSize.LARGE -> 82.dp
                            PreviewSize.MEDIUM -> 64.dp
                            PreviewSize.SMALL -> 46.dp
                        }
                        val cols = when (options.previewSize) {
                            PreviewSize.LARGE -> 3
                            PreviewSize.MEDIUM -> 4
                            PreviewSize.SMALL -> 5
                        }
                        LazyVerticalGrid(
                            modifier = Modifier.fillMaxSize().then(tabSwipe)
                                .onGloballyPositioned {
                                    containerOrigin[0] = it.positionInRoot()
                                    containerHeight[0] = it.size.height
                                }
                                .then(selectionDragModifier(onScroll = { direction ->
                                    val info = gridState.layoutInfo
                                    val firstIndex = info.visibleItemsInfo.firstOrNull()?.index ?: 0
                                    val target = (firstIndex + if (direction < 0) -1 else 1)
                                        .coerceIn(0, info.totalItemsCount - 1)
                                    if (target != firstIndex) gridState.scrollToItem(target, 0)
                                })),
                            state = gridState,
                            columns = GridCells.Fixed(cols),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            gridItems(visible, key = { it.absolutePath }) { file ->
                                Column(
                                    modifier = trackItemBounds(file.absolutePath)
                                        .fillMaxWidth().combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                toggleSelected(file.absolutePath)
                                            } else if (file.isDirectory) {
                                                navigateTo(file)
                                            } else openFile(file) { notice = it }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selected = selected + file.absolutePath
                                            selectionDragActive = true
                                        }
                                    ).padding(horizontal = 2.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        FilePreview(
                                            file, size,
                                            lastModified = fileMeta[file.absolutePath]?.lastModified ?: 0L,
                                            fileSize = fileMeta[file.absolutePath]?.size ?: 0L,
                                            isDirectory = fileMeta[file.absolutePath]?.directory ?: false
                                        )
                                        if (selectionMode) {
                                            FileSelectionMark(
                                                checked = file.absolutePath in selected,
                                                modifier = Modifier.clickable {
                                                    toggleSelected(file.absolutePath)
                                                }
                                            )
                                        }
                                    }
                                    Text(
                                        file.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    } else {
                        val compact = options.layout == ExplorerLayout.COMPACT
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(tabSwipe)
                                .onGloballyPositioned {
                                    containerOrigin[0] = it.positionInRoot()
                                    containerHeight[0] = it.size.height
                                }
                                .then(selectionDragModifier(onScroll = { direction ->
                                    val info = listState.layoutInfo
                                    val firstIndex = info.visibleItemsInfo.firstOrNull()?.index ?: 0
                                    val target = (firstIndex + if (direction < 0) -1 else 1)
                                        .coerceIn(0, info.totalItemsCount - 1)
                                    if (target != firstIndex) listState.scrollToItem(target, 0)
                                })),
                            state = listState
                        ) {
                            items(visible, key = { it.absolutePath }) { file ->
                                val itemMeta = fileMeta[file.absolutePath]
                                Row(
                                    modifier = trackItemBounds(file.absolutePath)
                                        .fillMaxWidth().combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                toggleSelected(file.absolutePath)
                                            } else if (file.isDirectory) navigateTo(file)
                                            else openFile(file) { notice = it }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selected = selected + file.absolutePath
                                            selectionDragActive = true
                                        }
                                    ).padding(horizontal = 12.dp,
                                        vertical = if (compact) 5.dp else 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilePreview(
                                        file, if (compact) 30.dp else 48.dp,
                                        lastModified = itemMeta?.lastModified ?: 0L,
                                        fileSize = itemMeta?.size ?: 0L,
                                        isDirectory = itemMeta?.directory ?: false
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (!compact && itemMeta != null && !itemMeta.directory) Text(
                                            Formatter.formatShortFileSize(this@LocalExplorerActivity, itemMeta.size),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    if (selectionMode) {
                                        FileSelectionMark(
                                            checked = file.absolutePath in selected,
                                            modifier = Modifier.clickable {
                                                toggleSelected(file.absolutePath)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (notice != null) {
            Popup(alignment = Alignment.Center) {
                CenterNotice(notice, onExpired = { notice = null })
            }
        }
    }

    private fun openFile(file: File, onError: (String) -> Unit) {
        try {
            val uri = FileProvider.getUriForFile(this, packageName + ".files", file)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
                ?: "*/*"
            startActivity(Intent.createChooser(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Abrir com"
            ))
        } catch (e: Exception) {
            onError("Não foi possível abrir " + file.name + ": " + (e.message ?: "sem aplicativo"))
        }
    }
}

private data class TransferRequest(val items: List<File>, val move: Boolean)

private data class ExplorerFileMeta(
    val size: Long,
    val directory: Boolean,
    val lastModified: Long
)

@Composable
private fun BottomAction(
    label: String,
    image: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        val tint = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f)
        Icon(image, contentDescription = label, tint = tint)
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = tint, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun ExplorerViewMenu(
    options: ExplorerOptions,
    applyToAll: Boolean,
    onOptions: (ExplorerOptions) -> Unit,
    onApplyAll: (Boolean) -> Unit
) {
    Column(Modifier.width(308.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Visualizar", modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            Choice("Grade", Icons.Outlined.GridView, options.layout == ExplorerLayout.GRID) {
                onOptions(options.copy(layout = ExplorerLayout.GRID))
            }
            Choice("Compacto", Icons.Outlined.ViewCompact, options.layout == ExplorerLayout.COMPACT) {
                onOptions(options.copy(layout = ExplorerLayout.COMPACT))
            }
            Choice("Lista", Icons.Outlined.List, options.layout == ExplorerLayout.LIST) {
                onOptions(options.copy(layout = ExplorerLayout.LIST))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            Choice("Maior", Icons.Outlined.GridView, options.previewSize == PreviewSize.LARGE) {
                onOptions(options.copy(previewSize = PreviewSize.LARGE))
            }
            Choice("Médio", Icons.Outlined.GridView, options.previewSize == PreviewSize.MEDIUM) {
                onOptions(options.copy(previewSize = PreviewSize.MEDIUM))
            }
            Choice("Menor", Icons.Outlined.GridView, options.previewSize == PreviewSize.SMALL) {
                onOptions(options.copy(previewSize = PreviewSize.SMALL))
            }
        }
        Divider()
        Text("Ordenar", modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            Choice("Nome", Icons.Outlined.SortByAlpha, options.sort == ExplorerSort.NAME) {
                onOptions(options.copy(sort = ExplorerSort.NAME))
            }
            Choice("Tipo", Icons.Outlined.Description, options.sort == ExplorerSort.TYPE) {
                onOptions(options.copy(sort = ExplorerSort.TYPE))
            }
            Choice("Tamanho", Icons.Outlined.Straighten, options.sort == ExplorerSort.SIZE) {
                onOptions(options.copy(sort = ExplorerSort.SIZE))
            }
            Choice("Data", Icons.Outlined.CalendarToday, options.sort == ExplorerSort.DATE) {
                onOptions(options.copy(sort = ExplorerSort.DATE))
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Choice("Crescente", Icons.Outlined.ArrowUpward, options.ascending) {
                onOptions(options.copy(ascending = true))
            }
            Choice("Decrescente", Icons.Outlined.ArrowDownward, !options.ascending) {
                onOptions(options.copy(ascending = false))
            }
        }
        Divider()
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { onApplyAll(!applyToAll) }) {
            Checkbox(checked = applyToAll, onCheckedChange = onApplyAll)
            Text("Aplicar a todas as pastas", style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable {
                onOptions(options.copy(showHidden = !options.showHidden))
            }) {
            Checkbox(checked = options.showHidden, onCheckedChange = {
                onOptions(options.copy(showHidden = it))
            })
            Text("Mostrar ficheiros ocultos", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Choice(
    label: String,
    image: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.width(67.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(image, contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, textAlign = TextAlign.Center)
        Spacer(
            Modifier.width(30.dp).height(3.dp).background(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            )
        )
    }
}
