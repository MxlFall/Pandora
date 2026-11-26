package com.mxlfall.pandora

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Deselect
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.FolderMove
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Explorador do armazenamento compartilhado, não dependente de escolher uma pasta.
 * O acesso especial é solicitado apenas quando o usuário pede para explorar.
 * Diretórios privados de outros apps podem continuar bloqueados pelo Android.
 */
class LocalExplorerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_ROOT = "storageRoot"
        const val EXTRA_SHOW_STORAGE_ROOTS = "showStorageRoots"
    }
    private fun canManageFiles(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun storageRoots(): List<Pair<String, File>> {
        val main = Environment.getExternalStorageDirectory()
        val results = mutableListOf("Armazenamento interno" to main)
        getExternalFilesDirs(null).drop(1).forEach { appDir ->
            if (appDir != null) {
                val path = appDir.absolutePath.substringBefore("/Android/")
                val root = File(path)
                if (path.startsWith("/storage/") && root.exists() &&
                    results.none { it.second.absolutePath == root.absolutePath }) {
                    results.add("Cartão SD / USB" to root)
                }
            }
        }
        return results
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PandoraTheme { ExplorerScreen() } }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
    @Composable
    private fun ExplorerScreen() {
        var allowed by remember { mutableStateOf(canManageFiles()) }
        var current by remember {
            mutableStateOf<File?>(
                intent.getStringExtra(EXTRA_ROOT)?.let(::File)?.takeIf { it.isDirectory && it.canRead() }
            )
        }
        var volumeRoot by remember { mutableStateOf<File?>(intent.getStringExtra(EXTRA_ROOT)?.let(::File)) }
        var revision by remember { mutableIntStateOf(0) }
        var entries by remember { mutableStateOf<List<File>>(emptyList()) }
        var grid by remember { mutableStateOf(true) }
        var selectionMode by remember { mutableStateOf(false) }
        var topMenu by remember { mutableStateOf(false) }
        var actionMenu by remember { mutableStateOf(false) }
        var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
        var pending by remember { mutableStateOf<LocalPending?>(null) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var prompt by remember { mutableStateOf<String?>(null) }
        var nameInput by remember { mutableStateOf("") }
        var targetItem by remember { mutableStateOf<File?>(null) }
        val scope = rememberCoroutineScope()

        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) {
            allowed = canManageFiles()
        }
        val specialPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            allowed = canManageFiles()
        }
        fun requestAccess() {
            if (Build.VERSION.SDK_INT >= 30) {
                val specific = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + packageName)
                )
                try {
                    specialPermissionLauncher.launch(specific)
                } catch (e: Exception) {
                    specialPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                )
            }
        }

        fun navigateBack() {
            if (busy) return
            val folder = current
            if (selectionMode) {
                selectionMode = false
                selected = emptySet()
            } else if (folder == null) {
                finish()
            } else if (folder.absolutePath == volumeRoot?.absolutePath) {
                finish()
            } else {
                current = folder.parentFile
                selected = emptySet()
                selectionMode = false
            }
        }

        fun transfer() {
            val task = pending ?: return
            val folder = current ?: return
            if (busy) return
            busy = true
            scope.launch {
                try {
                    val report = withContext(Dispatchers.IO) {
                        LocalFileOperations.transfer(task.items, folder, task.move)
                    }
                    message = report.summary()
                    pending = null
                    selected = emptySet()
                    revision++
                } catch (e: Exception) {
                    message = "Transferência interrompida: " + (e.message ?: "erro desconhecido")
                } finally {
                    busy = false
                }
            }
        }

        BackHandler { navigateBack() }

        LaunchedEffect(current?.absolutePath, allowed, revision) {
            val dir = current
            entries = if (allowed && dir != null) withContext(Dispatchers.IO) {
                dir.listFiles()?.sortedWith(
                    compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
                ) ?: emptyList()
            } else emptyList()
        }

        if (prompt != null) {
            val action = prompt!!
            AlertDialog(
                onDismissRequest = { prompt = null },
                title = { Text(if (action == "new") "Nova pasta" else if (action == "rename") "Renomear" else "Mover arquivo") },
                text = {
                    if (action == "move") {
                        Text("O original será removido somente depois de a cópia ser verificada. Use arquivos descartáveis durante os testes.")
                    } else {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            singleLine = true,
                            label = { Text("Nome") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        try {
                            if (action == "move") {
                                prompt = null
                                transfer()
                            } else {
                                val name = nameInput.trim()
                                require(name.isNotEmpty() && '/' !in name && name != "." && name != "..") { "Nome inválido." }
                                if (action == "new") {
                                    val folder = current ?: error("Nenhuma pasta aberta.")
                                    val created = File(folder, name)
                                    require(!created.exists()) { "Já existe um item com esse nome." }
                                    require(created.mkdir()) { "Não foi possível criar a pasta." }
                                    message = "Pasta criada."
                                } else {
                                    val source = targetItem ?: error("Nenhum arquivo selecionado.")
                                    val destination = File(source.parentFile, name)
                                    require(!destination.exists() || destination == source) { "O nome já existe." }
                                    require(destination == source || source.renameTo(destination)) { "Não foi possível renomear." }
                                    message = "Nome atualizado."
                                }
                                revision++
                                prompt = null
                            }
                        } catch (e: Exception) {
                            message = e.message ?: "Falha na operação."
                            prompt = null
                        }
                    }) { Text(if (action == "move") "Confirmar" else "Salvar") }
                },
                dismissButton = {
                    TextButton(onClick = { prompt = null }) { Text("Cancelar") }
                }
            )
        }
        if (prompt == null && targetItem != null && nameInput == "__details__") {
            val file = targetItem!!
            AlertDialog(
                onDismissRequest = { targetItem = null; nameInput = "" },
                title = { Text("Propriedades") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Nome: " + file.name)
                        Text("Local: " + file.absolutePath)
                        Text("Tipo: " + if (file.isDirectory) "Pasta" else "Arquivo")
                        if (file.isFile) Text("Tamanho: " + Formatter.formatShortFileSize(this@LocalExplorerActivity, file.length()))
                        Text("Alterado: " + DateFormat.getDateTimeInstance().format(Date(file.lastModified())))
                    }
                },
                confirmButton = {
                    TextButton(onClick = { targetItem = null; nameInput = "" }) { Text("Fechar") }
                }
            )
        }

        Scaffold(
            bottomBar = {
                if (selectionMode && current != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SelectionAction("Copiar", Icons.Outlined.ContentCopy, Modifier.weight(1f), selected.isNotEmpty() && !busy) {
                            pending = LocalPending(entries.filter { it.absolutePath in selected }, false)
                            selected = emptySet()
                            selectionMode = false
                        }
                        SelectionAction("Cortar", Icons.Outlined.ContentCut, Modifier.weight(1f), selected.isNotEmpty() && !busy) {
                            pending = LocalPending(entries.filter { it.absolutePath in selected }, true)
                            selected = emptySet()
                            selectionMode = false
                        }
                        SelectionAction("Apagar", Icons.Outlined.DeleteOutline, Modifier.weight(1f), selected.isNotEmpty() && !busy) {
                            message = "A exclusão ficará disponível com a lixeira e a opção Restaurar."
                            selected = emptySet()
                            selectionMode = false
                        }
                        SelectionAction("Renomear", Icons.Outlined.DriveFileRenameOutline, Modifier.weight(1f), selected.size == 1 && !busy) {
                            targetItem = entries.firstOrNull { it.absolutePath in selected }
                            nameInput = targetItem?.name ?: ""
                            prompt = "rename"
                            selected = emptySet()
                            selectionMode = false
                        }
                        Box(Modifier.weight(1f)) {
                            SelectionAction("Mais", Icons.Outlined.MoreVert, Modifier.fillMaxWidth(), selected.isNotEmpty() && !busy) {
                                actionMenu = true
                            }
                            DropdownMenu(
                                expanded = actionMenu,
                                onDismissRequest = { actionMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Propriedades") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                    enabled = selected.size == 1,
                                    onClick = {
                                        targetItem = entries.firstOrNull { it.absolutePath in selected }
                                        nameInput = "__details__"
                                        actionMenu = false
                                        selected = emptySet()
                                        selectionMode = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Mover para") },
                                    leadingIcon = { Icon(Icons.Outlined.FolderMove, contentDescription = null) },
                                    onClick = {
                                        pending = LocalPending(entries.filter { it.absolutePath in selected }, true)
                                        actionMenu = false
                                        selected = emptySet()
                                        selectionMode = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copiar para") },
                                    leadingIcon = { Icon(Icons.Outlined.FolderCopy, contentDescription = null) },
                                    onClick = {
                                        pending = LocalPending(entries.filter { it.absolutePath in selected }, false)
                                        actionMenu = false
                                        selected = emptySet()
                                        selectionMode = false
                                    }
                                )
                            }
                        }
                    }
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (selectionMode && current != null) selected.size.toString() + "/" + entries.size
                            else current?.name?.takeIf { it.isNotBlank() } ?: "Armazenamento",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { navigateBack() }) {
                            Icon(
                                if (selectionMode) Icons.Outlined.Close else Icons.Outlined.ArrowBack,
                                contentDescription = if (selectionMode) "Sair da seleção" else "Voltar"
                            )
                        }
                    },
                    actions = {
                        if (selectionMode && current != null) {
                            IconButton(onClick = { selected = entries.map { it.absolutePath }.toSet() }) {
                                Icon(Icons.Outlined.SelectAll, contentDescription = "Selecionar tudo")
                            }
                            IconButton(onClick = {
                                val all = entries.map { it.absolutePath }.toSet()
                                selected = all - selected
                            }) {
                                Icon(Icons.Outlined.Deselect, contentDescription = "Inverter seleção")
                            }
                        } else if (current != null) {
                            TextButton(onClick = { topMenu = true }) { Text("⋮") }
                            DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(if (grid) "Visualizar em lista" else "Grade média") },
                                    onClick = { grid = !grid; topMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Selecionar arquivos") },
                                    onClick = { selectionMode = true; topMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Atualizar") },
                                    onClick = { revision++; topMenu = false }
                                )
                            }
                        }
                    }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!allowed) {
                    Column(
                        Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Acesso ao armazenamento", style = MaterialTheme.typography.headlineSmall)
                        Text("Para funcionar como gerenciador real, o Pandora precisa de permissão para gerenciar os arquivos compartilhados do celular. O Android continuará protegendo pastas privadas de outros aplicativos.")
                        Button(onClick = { requestAccess() }) { Text("Permitir acesso aos arquivos") }

                    }
                } else if (current == null) {
                    Text(
                        "Dispositivos",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                    storageRoots().forEach { (title, location) ->
                        Card(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clickable {
                                if (location.canRead()) {
                                    current = location
                                    volumeRoot = location
                                    selected = emptySet()
                                    message = null
                                } else message = "Esse dispositivo exige autorização adicional."
                            }
                        ) {
                            Row(
                                Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (title.contains("SD")) Icons.Outlined.SdStorage else Icons.Outlined.Storage,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(title, fontWeight = FontWeight.SemiBold)
                                    val storage = remember(location.absolutePath) {
                                        runCatching {
                                            val stats = StatFs(location.absolutePath)
                                            val total = stats.totalBytes
                                            val free = stats.availableBytes
                                            Formatter.formatShortFileSize(this@LocalExplorerActivity, total - free) +
                                                " usados de " +
                                                Formatter.formatShortFileSize(this@LocalExplorerActivity, total)
                                        }.getOrDefault("Informação de capacidade indisponível")
                                    }
                                    Text(storage, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                } else {
                    Text(
                        current?.absolutePath ?: "",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(entries.size.toString() + " itens", modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { prompt = "new"; nameInput = ""; targetItem = null },
                            enabled = !busy
                        ) { Text("+ Pasta") }
                    }
                    if (message != null) {
                        Text(message ?: "", modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.primary)
                    }
                    if (selectionMode) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selected.size.toString() + " selecionados", modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                pending = LocalPending(entries.filter { it.absolutePath in selected }, false)
                                selected = emptySet()
                                selectionMode = false
                            }, enabled = selected.isNotEmpty()) { Text("Copiar") }
                            TextButton(onClick = {
                                pending = LocalPending(entries.filter { it.absolutePath in selected }, true)
                                selected = emptySet()
                                selectionMode = false
                            }, enabled = selected.isNotEmpty()) { Text("Cortar") }
                            TextButton(onClick = { actionMenu = true }) { Text("Mais") }
                            DropdownMenu(expanded = actionMenu, onDismissRequest = { actionMenu = false }) {
                                DropdownMenuItem(text = { Text("Renomear") }, onClick = {
                                    if (selected.size == 1) {
                                        targetItem = entries.firstOrNull { it.absolutePath in selected }
                                        nameInput = targetItem?.name ?: ""
                                        prompt = "rename"
                                        selectionMode = false
                                        selected = emptySet()
                                    } else message = "Selecione somente um arquivo para renomear."
                                    actionMenu = false
                                })
                                DropdownMenuItem(text = { Text("Propriedades") }, onClick = {
                                    if (selected.size == 1) {
                                        targetItem = entries.firstOrNull { it.absolutePath in selected }
                                        nameInput = "__details__"
                                        selectionMode = false
                                        selected = emptySet()
                                    } else message = "Selecione somente um arquivo para ver as propriedades."
                                    actionMenu = false
                                })
                            }
                            TextButton(onClick = { selectionMode = false; selected = emptySet() }) {
                                Text("Sair")
                            }
                        }
                    }
                    if (pending != null) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                pending!!.items.size.toString() + (if (pending!!.move) " para mover" else " para copiar"),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { pending = null }, enabled = !busy) { Text("Cancelar") }
                            Button(
                                onClick = {
                                    if (pending!!.move) prompt = "move" else transfer()
                                },
                                enabled = !busy
                            ) { Text(if (busy) "Processando" else "Colar") }
                        }
                    }
                    if (!grid) {
                        LazyColumn {
                            items(entries, key = { it.absolutePath }) { file ->
                                LocalFileRow(
                                    file = file,
                                    checked = file.absolutePath in selected,
                                    selectionMode = selectionMode,
                                    onLongClick = {
                                        selectionMode = true
                                        selected = selected + file.absolutePath
                                    },
                                    onSelect = {
                                        selected = if (file.absolutePath in selected)
                                            selected - file.absolutePath
                                        else selected + file.absolutePath
                                    },
                                    onOpen = {
                                        if (selectionMode) {
                                            selected = if (file.absolutePath in selected)
                                                selected - file.absolutePath
                                            else selected + file.absolutePath
                                        } else if (file.isDirectory) {
                                            current = file
                                            selectionMode = false
                                        } else openFile(file) { message = it }
                                    },
                                    onRename = {
                                        targetItem = file
                                        nameInput = file.name
                                        prompt = "rename"
                                    },
                                    onDetails = {
                                        targetItem = file
                                        nameInput = "__details__"
                                    }
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            gridItems(entries, key = { it.absolutePath }) { file ->
                                Card(
                                    modifier = Modifier.padding(2.dp).combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                selected = if (file.absolutePath in selected)
                                                    selected - file.absolutePath
                                                else selected + file.absolutePath
                                            } else if (file.isDirectory) {
                                                current = file
                                            } else openFile(file) { message = it }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selected = selected + file.absolutePath
                                        }
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        FilePreview(file, 62.dp)
                                        Text(
                                            file.name,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        if (selectionMode) {
                                            Checkbox(
                                                checked = file.absolutePath in selected,
                                                onCheckedChange = {
                                                    selected = if (file.absolutePath in selected)
                                                        selected - file.absolutePath
                                                    else selected + file.absolutePath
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
        }
    }

    private fun openFile(file: File, onError: (String) -> Unit) {
        try {
            val uri = FileProvider.getUriForFile(this, packageName + ".files", file)
            val ext = file.extension.lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Abrir com"))
        } catch (e: Exception) {
            onError("Não foi possível abrir " + file.name + ": " + (e.message ?: "sem aplicativo compatível"))
        }
    }
}

private data class LocalPending(val items: List<File>, val move: Boolean)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalFileRow(
    file: File,
    checked: Boolean,
    selectionMode: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDetails: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onOpen,
            onLongClick = onLongClick
        ).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) Checkbox(checked = checked, onCheckedChange = { onSelect() })
        FilePreview(file, 44.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (file.isFile) Text(
                Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current, file.length()),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
