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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/** A permissão pertence ao Pandora inteiro, não a um módulo ou pasta. */
class MainActivity : ComponentActivity() {
    private fun hasStoragePermission(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
             checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PandoraTheme {
                var accessGranted by remember { mutableStateOf(hasStoragePermission()) }
                val requestLegacy = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { accessGranted = hasStoragePermission() }
                val requestAllFiles = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { accessGranted = hasStoragePermission() }

                fun requestStorage() {
                    if (Build.VERSION.SDK_INT >= 30) {
                        try {
                            requestAllFiles.launch(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + packageName)
                                )
                            )
                        } catch (e: Exception) {
                            requestAllFiles.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    } else {
                        requestLegacy.launch(arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ))
                    }
                }

                if (!accessGranted) {
                    StorageWelcome(onGrant = { requestStorage() })
                } else {
                    PandoraDashboard(
                        openInternal = {
                            openStorage(Environment.getExternalStorageDirectory())
                        },
                        openSd = { openSdStorage() },
                        openTrash = {
                            startActivity(Intent(this@MainActivity, TrashActivity::class.java))
                        },
                        openVisual = {
                            startActivity(Intent(this@MainActivity, PandoraWebActivity::class.java))
                        }
                    )
                }
            }
        }
    }

    private fun openStorage(folder: File) {
        startActivity(
            Intent(this, LocalExplorerActivity::class.java)
                .putExtra(LocalExplorerActivity.EXTRA_ROOT, folder.absolutePath)
        )
    }

    private fun openSdStorage() {
        val removable = getExternalFilesDirs(null).drop(1).firstNotNullOfOrNull { dir ->
            dir?.absolutePath?.substringBefore("/Android/")?.let { File(it) }
        }
        if (removable != null && removable.exists() && removable.canRead()) {
            openStorage(removable)
        } else {
            android.widget.Toast.makeText(
                this, "Cartão SD não disponível ou sem permissão de leitura.", android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
}

@Composable
private fun StorageWelcome(onGrant: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("PANDORA", style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
        Spacer(Modifier.padding(12.dp))
        Text(
            "Gerencie seu armazenamento em um único aplicativo.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.padding(8.dp))
        Text(
            "Para explorar, organizar e converter arquivos em todos os módulos, " +
                "o Pandora precisa de acesso aos arquivos compartilhados do dispositivo. " +
                "O Android continua restringindo algumas pastas privadas de outros aplicativos.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.padding(12.dp))
        Button(onClick = onGrant) { Text("Permitir gerenciamento de arquivos") }
    }
}

private data class HomeModule(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val available: Boolean = false
)

private val homeModules = listOf(
    HomeModule("Músicas", Icons.Outlined.MusicNote),
    HomeModule("Vídeos", Icons.Outlined.PlayCircle),
    HomeModule("Galeria", Icons.Outlined.Image),
    HomeModule("Biblioteca", Icons.Outlined.Description),
    HomeModule("Documentos", Icons.Outlined.InsertDriveFile),
    HomeModule("Conversor", Icons.Outlined.SwapHoriz),
    HomeModule("Aplicativos", Icons.Outlined.Build),
    HomeModule("Compactar", Icons.Outlined.Archive),
    HomeModule("Editores", Icons.Outlined.Code),
    HomeModule("Arquivos", Icons.Outlined.Folder, true),
    HomeModule("Nuvem", Icons.Outlined.Storage),
    HomeModule("Redes", Icons.Outlined.Wifi),
    HomeModule("Cofre", Icons.Outlined.Lock),
    HomeModule("Lixeira", Icons.Outlined.DeleteOutline),
    HomeModule("Utilidades", Icons.Outlined.Settings)
)

@Composable
private fun PandoraDashboard(
    openInternal: () -> Unit,
    openSd: () -> Unit,
    openTrash: () -> Unit,
    openVisual: () -> Unit
) {
    var notice by remember { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    if (notice != null) {
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text(notice ?: "") },
            text = { Text("Este módulo será integrado ao núcleo de arquivos nas próximas etapas.") },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("Entendi") } }
        )
    }
    Scaffold(
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf(
                    "Lixeira" to Icons.Outlined.DeleteOutline,
                    "Backup" to Icons.Outlined.Backup,
                    "Config." to Icons.Outlined.Settings,
                    "Utilidades" to Icons.Outlined.Build
                ).forEach { (label, icon) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            if (label == "Lixeira") openTrash() else notice = label
                        }.padding(4.dp)
                    ) {
                        Icon(icon, contentDescription = null)
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp)) {
            Text(
                "PANDORA",
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp),
                textAlign = TextAlign.Center,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineLarge
            )
            Button(
                onClick = openVisual,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            ) {
                Icon(Icons.Outlined.Image, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Novo visual Hatchable · Android")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                StorageTile(
                    "Armazenamento interno",
                    Environment.getExternalStorageDirectory(),
                    modifier = Modifier.weight(1f),
                    onClick = openInternal
                )
                val sd = ctx.getExternalFilesDirs(null).drop(1).firstNotNullOfOrNull { dir ->
                    dir?.absolutePath?.substringBefore("/Android/")?.let { File(it) }
                }
                StorageTile("Cartão SD", sd, modifier = Modifier.weight(1f), onClick = openSd)
            }
            Text(
                "Ferramentas",
                modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 10.dp),
                style = MaterialTheme.typography.titleMedium
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(homeModules) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth().aspectRatio(0.84f).clickable {
                            when {
                                item.available -> openInternal()
                                item.label == "Lixeira" -> openTrash()
                                else -> notice = item.label
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(item.icon, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text(
                                item.label,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageTile(title: String, folder: File?, modifier: Modifier, onClick: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val capacity = remember(folder?.absolutePath) {
        if (folder == null || !folder.exists()) "Não detectado"
        else runCatching {
            val stat = StatFs(folder.absolutePath)
            Formatter.formatShortFileSize(ctx, stat.totalBytes - stat.availableBytes) +
                " / " + Formatter.formatShortFileSize(ctx, stat.totalBytes)
        }.getOrDefault("Capacidade indisponível")
    }
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Serif)
            Text(
                capacity,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
    }
}
