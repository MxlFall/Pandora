package com.mxlfall.pandora

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Popup
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class TrashActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PandoraTheme { TrashScreen() } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun TrashScreen() {
        val trash = remember { PandoraTrash(this@TrashActivity) }
        val scope = rememberCoroutineScope()
        var revision by remember { mutableIntStateOf(0) }
        var entries by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
        var confirmDelete by remember { mutableStateOf<TrashEntry?>(null) }
        var busy by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(revision) {
            entries = withContext(Dispatchers.IO) { trash.list() }
        }

        fun execute(item: TrashEntry, erase: Boolean) {
            if (busy) return
            busy = true
            scope.launch {
                try {
                    status = withContext(Dispatchers.IO) {
                        if (erase) trash.eraseForever(item) else trash.restore(item)
                    }
                    revision++
                } catch (e: Exception) {
                    status = e.message ?: "Não foi possível concluir a operação."
                } finally { busy = false }
            }
        }

        if (confirmDelete != null) {
            val target = confirmDelete!!
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                title = { Text("Excluir definitivamente?") },
                text = {
                    Text("O arquivo \"" + target.name +
                        "\" será eliminado da lixeira. Essa operação não poderá ser desfeita.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = null
                        execute(target, true)
                    }) { Text("Excluir definitivamente") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") }
                }
            )
        }

        Scaffold(topBar = {
            TopAppBar(
                title = { Text("Lixeira") },
                navigationIcon = {
                    IconButton(onClick = { finish() }) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Voltar")
                    }
                }
            )
        }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Os arquivos permanecem recuperáveis até serem apagados definitivamente. " +
                        "Não desinstale o Pandora antes de esvaziar ou restaurar sua lixeira.",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall
                )
                if (entries.isEmpty()) {
                    Text("A lixeira está vazia.", modifier = Modifier.padding(16.dp))
                } else {
                    LazyColumn {
                        items(entries, key = { it.id }) { item ->
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium)
                                Text(item.originalPath, style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    DateFormat.getDateTimeInstance().format(Date(item.deletedAt)),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        enabled = !busy,
                                        onClick = { execute(item, false) }
                                    ) {
                                        Icon(Icons.Outlined.Restore, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Restaurar")
                                    }
                                    TextButton(
                                        enabled = !busy,
                                        onClick = { confirmDelete = item }
                                    ) {
                                        Icon(Icons.Outlined.DeleteForever, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Excluir")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (status != null) {
            Popup(alignment = Alignment.Center) {
                CenterNotice(status, onExpired = { status = null })
            }
        }
    }
}
