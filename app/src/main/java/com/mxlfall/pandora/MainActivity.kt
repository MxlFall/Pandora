package com.mxlfall.pandora

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Section(val name: String, val description: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private data class PendingTransfer(val files: List<DocumentFile>, val move: Boolean)

private val sections = listOf(
    Section("Arquivos", "Disponível", Icons.Outlined.Folder),
    Section("Galeria", "Em breve", Icons.Outlined.Image),
    Section("Biblioteca", "Em breve", Icons.Outlined.LibraryBooks),
    Section("Músicas", "Em breve", Icons.Outlined.MusicNote),
    Section("Vídeos", "Em breve", Icons.Outlined.PlayCircle),
    Section("Conversor", "Em breve", Icons.Outlined.SwapHoriz),
    Section("Compactador", "Em breve", Icons.Outlined.Archive),
    Section("Editores", "Em breve", Icons.Outlined.Code),
    Section("Visualizadores", "Em breve", Icons.Outlined.Visibility),
    Section("Aplicativos", "Em breve", Icons.Outlined.Apps),
    Section("Armazenamento", "Disponível", Icons.Outlined.Storage),
    Section("Redes", "Em breve", Icons.Outlined.Wifi),
    Section("Cofre", "Em breve", Icons.Outlined.Lock),
    Section("Lixeira", "Em breve", Icons.Outlined.DeleteOutline),
    Section("Configurações", "Em breve", Icons.Outlined.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PandoraTheme { PandoraApp() } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun PandoraApp() {
        var screen by remember { mutableStateOf(if (intent?.getBooleanExtra("openSafExplorer", false) == true) "explorer" else "home") }
        var rootUri by remember { mutableStateOf<Uri?>(null) }
        var folderStack by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
        var message by remember { mutableStateOf<String?>(null) }
        var revision by remember { mutableIntStateOf(0) }
        var createDialog by remember { mutableStateOf(false) }
        var newFolderName by remember { mutableStateOf("") }
        var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
        var renameText by remember { mutableStateOf("") }

        var detailsTarget by remember { mutableStateOf<DocumentFile?>(null) }
        var selectedUris by remember { mutableStateOf<Set<Uri>>(emptySet()) }
        var pending by remember { mutableStateOf<PendingTransfer?>(null) }
        var transferBusy by remember { mutableStateOf(false) }
        var confirmMove by remember { mutableStateOf(false) }
        val transferScope = rememberCoroutineScope()

        fun toggle(uri: Uri) {
            selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri
        }

        fun paste() {
            val clipboard = pending ?: return
            val targetFolder = folderStack.lastOrNull() ?: return
            if (transferBusy) return
            transferBusy = true
            val ancestry = folderStack.map { it.uri }.toSet()
            transferScope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        FileTransferEngine.execute(
                            contentResolver, clipboard.files, targetFolder, clipboard.move, ancestry
                        )
                    }
                    message = result.summary()
                } catch (e: Exception) {
                    message = e.message ?: "Falha inesperada ao transferir."
                } finally {
                    pending = null
                    transferBusy = false
                    revision++
                }
            }
        }


        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                    val root = DocumentFile.fromTreeUri(this, uri)
                    if (root != null) {
                        rootUri = uri
                        folderStack = listOf(root)
                        selectedUris = emptySet()
                        pending = null
                        message = null
                    } else message = "Não foi possível acessar essa pasta."
                } catch (e: SecurityException) {
                    message = "O Android não autorizou acesso a essa pasta."
                }
            }
        }

        fun goBack() {
            if (screen == "explorer" && folderStack.size > 1) {
                folderStack = folderStack.dropLast(1)
                selectedUris = emptySet()
            } else {
                screen = "home"
                selectedUris = emptySet()
                pending = null
            }
        }
        BackHandler(screen != "home") { goBack() }


        if (createDialog) {
            AlertDialog(
                onDismissRequest = { createDialog = false },
                title = { Text("Nova pasta") },
                text = {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("Nome da pasta") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val folder = folderStack.lastOrNull()
                        val name = newFolderName.trim()
                        try {
                            require(name.isNotEmpty() && '/' !in name && name != "." && name != "..") {
                                "Nome de pasta inválido."
                            }
                            require(folder != null) { "Selecione uma pasta primeiro." }
                            require(folder.findFile(name) == null) { "Esse nome já existe." }
                            require(folder.createDirectory(name) != null) { "Não foi possível criar a pasta." }
                            message = "Pasta criada."
                            revision++
                        } catch (e: Exception) {
                            message = e.message ?: "Erro ao criar pasta."
                        }
                        createDialog = false
                    }) { Text("Criar") }
                },
                dismissButton = {
                    TextButton(onClick = { createDialog = false }) { Text("Cancelar") }
                }
            )
        }

        if (renameTarget != null) {
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text("Renomear") },
                text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, label = { Text("Novo nome") }, singleLine = true) },
                confirmButton = { TextButton(onClick = {
                    val target = renameTarget
                    val parent = folderStack.lastOrNull()
                    val name = renameText.trim()
                    try {
                        require(name.isNotEmpty() && '/' !in name && name != "." && name != "..") { "Nome inválido." }
                        require(target != null && parent != null) { "Arquivo indisponível." }
                        require(name == target.name || parent.findFile(name) == null) { "Esse nome já existe." }
                        require(name == target.name || target.renameTo(name)) { "Falha ao renomear." }
                        message = "Nome atualizado."
                        revision++
                    } catch (e: Exception) { message = e.message ?: "Falha ao renomear." }
                    renameTarget = null
                }) { Text("Salvar") } },
                dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar") } }
            )
        }
        if (detailsTarget != null) {
            val target = detailsTarget!!
            AlertDialog(
                onDismissRequest = { detailsTarget = null },
                title = { Text("Propriedades") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nome: " + (target.name ?: "Desconhecido"))
                    Text("Tipo: " + (if (target.isDirectory) "Pasta" else (target.type ?: "Desconhecido")))
                    if (target.isFile) Text("Tamanho: " + target.length() + " bytes")
                    Text("Modificado: " + (if (target.lastModified() > 0L) java.text.DateFormat.getDateTimeInstance().format(java.util.Date(target.lastModified())) else "Indisponível"))
                    Text("Pode escrever: " + (if (target.canWrite()) "Sim" else "Não"))
                } },
                confirmButton = { TextButton(onClick = { detailsTarget = null }) { Text("Fechar") } }
            )
        }

        if (confirmMove) {
            AlertDialog(
                onDismissRequest = { confirmMove = false },
                title = { Text("Confirmar movimentação") },
                text = { Text("O Pandora copia e verifica os arquivos antes de remover a origem. Faça o primeiro teste com arquivos descartáveis.") },
                confirmButton = {
                    TextButton(onClick = { confirmMove = false; paste() }) { Text("Mover") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmMove = false }) { Text("Cancelar") }
                }
            )
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (screen == "home") "Pandora" else "Arquivos", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        if (screen != "home") {
                            IconButton(onClick = { goBack() }) {
                                Icon(Icons.Outlined.ArrowBack, contentDescription = "Voltar")
                            }
                        }
                    }
                )
            }
        ) { padding ->
            if (screen == "home") {
                Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Seus arquivos, em um só lugar.",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Text(
                        "Versão inicial: explorador de pastas disponível",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        gridItems(sections) { section ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (section.name == "Arquivos" || section.name == "Armazenamento") startActivity(Intent(this@MainActivity, LocalExplorerActivity::class.java))
                                }
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(section.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(section.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(section.description, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(padding)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(folderStack.lastOrNull()?.name ?: "Nenhuma pasta selecionada", Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        if (folderStack.isNotEmpty()) {
                            TextButton(onClick = { newFolderName = ""; createDialog = true }) {
                                Text("Nova pasta")
                            }
                        }
                        Button(onClick = { folderPicker.launch(rootUri) }) {
                            Text("Escolher pasta")
                        }
                    }
                    if (message != null) {
                        Text(message ?: "", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                    }
                    if (pending != null) {
                        val clipboard = pending!!
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                (if (clipboard.move) "Mover " else "Copiar ") + clipboard.files.size + " itens: escolha destino",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = { pending = null }, enabled = !transferBusy) {
                                Text("Cancelar")
                            }
                            Button(
                                onClick = { if (clipboard.move) confirmMove = true else paste() },
                                enabled = !transferBusy && folderStack.isNotEmpty()
                            ) { Text(if (transferBusy) "Aguarde" else "Colar") }
                        }
                    }
                    val current = folderStack.lastOrNull()
                    if (current == null) {
                        Text(
                            "Escolha uma pasta para navegar pelos arquivos. O acesso é concedido pelo próprio Android.",
                            Modifier.padding(20.dp)
                        )
                    } else {
                        val entries = remember(current.uri, revision) {
                            try {
                                current.listFiles().sortedWith(
                                    compareByDescending<DocumentFile> { it.isDirectory }
                                        .thenBy { it.name?.lowercase() ?: "" }
                                )
                            } catch (e: Exception) {
                                emptyList()
                            }
                        }
                        if (selectedUris.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    selectedUris.size.toString() + "/" + entries.size + " selecionados",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                TextButton(onClick = { selectedUris = emptySet() }) { Text("Cancelar") }
                                TextButton(onClick = {
                                    pending = PendingTransfer(entries.filter { it.uri in selectedUris }, false)
                                    selectedUris = emptySet()
                                }) { Text("Copiar") }
                                TextButton(onClick = {
                                    pending = PendingTransfer(entries.filter { it.uri in selectedUris }, true)
                                    selectedUris = emptySet()
                                }) { Text("Recortar") }
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                            items(entries, key = { it.uri.toString() }) { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        if (selectedUris.isNotEmpty()) {
                                            toggle(entry.uri)
                                        } else if (entry.isDirectory) {
                                            folderStack = folderStack + entry
                                        } else {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(entry.uri, entry.type ?: "*/*")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                startActivity(Intent.createChooser(intent, "Abrir com"))
                                            } catch (e: Exception) {
                                                message = "Nenhum aplicativo disponível para abrir esse arquivo."
                                            }
                                        }
                                    }.padding(horizontal = 20.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                                        contentDescription = null
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Checkbox(
                                        checked = entry.uri in selectedUris,
                                        onCheckedChange = { toggle(entry.uri) }
                                    )
                                    Text(entry.name ?: "Arquivo sem nome", maxLines = 2, modifier = Modifier.weight(1f))
                                    var menuExpanded by remember { mutableStateOf(false) }
                                    TextButton(onClick = { menuExpanded = true }) { Text("⋮") }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(text = { Text("Renomear") }, onClick = {
                                            menuExpanded = false
                                            renameTarget = entry
                                            renameText = entry.name ?: ""
                                        })
                                        DropdownMenuItem(text = { Text("Propriedades") }, onClick = {
                                            menuExpanded = false
                                            detailsTarget = entry
                                        })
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
