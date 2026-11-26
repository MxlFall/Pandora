package com.mxlfall.pandora

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

internal data class ExplorerWindowTab(
    val id: Int, val root: File, val folder: File
)

@Composable
internal fun WindowTabs(
    tabs: List<ExplorerWindowTab>,
    active: Int,
    onSwitch: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        tabs.forEachIndexed { number, tab ->
            val selected = tab.id == active
            Surface(
                color = if (selected) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { onSwitch(tab.id) }.padding(start = 9.dp)
                ) {
                    Text(
                        "Local " + (number + 1),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                    IconButton(
                        onClick = { onClose(tab.id) },
                        modifier = Modifier.size(31.dp)
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Fechar janela",
                            modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        IconButton(onClick = onAdd, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Outlined.Add, contentDescription = "Nova janela")
        }
    }
}

@Composable
internal fun FileSelectionMark(checked: Boolean, modifier: Modifier = Modifier) {
    Icon(
        if (checked) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
        contentDescription = if (checked) "Selecionado" else "Não selecionado",
        tint = if (checked) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(19.dp)
    )
}

@Composable
internal fun CenterNotice(message: String?, onExpired: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(2400)
            onExpired()
        }
    }
    if (message != null) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 8.dp
            ) {
                Text(
                    message,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.inverseOnSurface
                )
            }
        }
    }
}

@Composable
internal fun FilePropertiesDialog(
    targets: List<File>,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var stats by remember(targets.map { it.absolutePath }) {
        mutableStateOf<ExplorerStatistics?>(null)
    }
    LaunchedEffect(targets.map { it.absolutePath }) {
        stats = withContext(Dispatchers.IO) { FileStatistics.calculate(targets) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (targets.size == 1) "Propriedades" else "Propriedades da seleção") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (targets.size == 1) {
                    Text("Nome: " + targets.first().name)
                    Text("Local: " + targets.first().absolutePath)
                } else Text("Itens selecionados: " + targets.size)
                if (stats == null) {
                    Text("Calculando tamanho e conteúdo...")
                } else {
                    val result = stats!!
                    Text("Tamanho total: " + Formatter.formatShortFileSize(context, result.bytes))
                    Text("Arquivos: " + result.files)
                    Text("Subpastas: " + result.folders)
                    if (result.inaccessible > 0) Text(
                        "Não foi possível examinar " + result.inaccessible + " item(ns)."
                    )
                    if (result.truncated) Text("Contagem limitada a 100 mil itens.")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}
