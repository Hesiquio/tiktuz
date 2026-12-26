package com.tiktuz.player.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.tiktuz.player.data.StorageStats
import com.tiktuz.player.data.prefs.AppSettings
import com.tiktuz.player.data.prefs.AudioFormat
import com.tiktuz.player.download.DownloadProgressState
import com.tiktuz.player.ui.formatBytes
import com.tiktuz.player.ui.theme.TiktuzAccent
import com.tiktuz.player.ui.theme.TiktuzGold
import com.tiktuz.player.ui.theme.TiktuzMint
import com.tiktuz.player.ui.theme.TiktuzSurface
import com.tiktuz.player.ui.theme.TiktuzSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    storageStats: StorageStats,
    downloadState: DownloadProgressState,
    isMovingFolder: Boolean,
    onBack: () -> Unit,
    onRefreshStats: () -> Unit,
    onScanDeviceMusic: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRemoveLocalMusic: () -> Unit,
    onOpenDownloadsFolder: () -> Unit,
    onChangeDownloadsFolder: () -> Unit,
    onOpenLogin: () -> Unit,
    onFormatChange: (AudioFormat) -> Unit,
    onBitrateChange: (Int) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onHideCoverArtChange: (Boolean) -> Unit,
    onDownloadAll: () -> Unit,
    onCancelDownloads: () -> Unit,
    onClearCoverCache: () -> Unit,
    onClearLyricsCache: () -> Unit,
    onClearAllCache: () -> Unit,
    onClearAllDownloads: () -> Unit,
    onDisconnectServer: () -> Unit
) {
    var confirmDeleteDownloads by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshStats()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = { Text("Configuración", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Local Device Music
            SettingsSection(title = "Música local del teléfono") {
                StorageStatRow(
                    label = "Canciones locales agregadas",
                    value = "${storageStats.localDeviceSongsCount} canciones",
                    accentColor = TiktuzGold
                )
                if (settings.localFolderUris.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${settings.localFolderUris.size} carpeta(s) seleccionada(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onScanDeviceMusic,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Escanear", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPickLocalFolder,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Carpeta", maxLines = 1)
                    }
                }
                if (storageStats.localDeviceSongsCount > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onRemoveLocalMusic,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Quitar música local de la lista (no borra tus archivos)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Server Info
            SettingsSection(title = "Servidor Navidrome / Subsonic") {
                if (settings.server.isConfigured) {
                    Text(
                        text = settings.server.url,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Usuario: ${settings.server.username}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { confirmDisconnect = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Desconectar servidor", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Text(
                        text = "No hay servidor conectado. Puedes usar Tiktuz solo con música local o conectar tu Navidrome cuando quieras.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onOpenLogin,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Conectar servidor Navidrome")
                    }
                }
            }

            // 3. Download & Audio Format
            SettingsSection(title = "Descargas y formato de audio") {
                Text(
                    text = "Formato de descarga",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Opus ocupa menos espacio manteniendo excelente calidad. Puedes cambiar a MP3 si prefieres compatibilidad clásica.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = settings.downloadFormat == fmt,
                            onClick = { onFormatChange(fmt) },
                            label = { Text(fmt.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Calidad (bitrate)",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                val bitrates = listOf(64, 96, 128, 192)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    bitrates.forEach { br ->
                        FilterChip(
                            selected = settings.downloadBitrate == br,
                            onClick = { onBitrateChange(br) },
                            label = { Text("${br}k") }
                        )
                    }
                }
                val mbPerMin = String.format("%.2f", settings.downloadBitrate * 60.0 / 8.0 / 1024.0)
                Text(
                    text = "Aproximadamente ~$mbPerMin MB por minuto de música (${settings.downloadFormat.apiValue.uppercase()} ${settings.downloadBitrate} kbps).",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = TiktuzSurfaceVariant
                )

                SwitchRow(
                    title = "Solo descargar con Wi-Fi",
                    subtitle = "Evita gastar datos móviles al descargar canciones del servidor",
                    checked = settings.wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyChange
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = TiktuzSurfaceVariant
                )

                Text(
                    text = "Carpeta de descargas",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Ubicación actual: ${settings.downloadFolderLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TiktuzMint,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tus canciones descargadas se conservan al actualizar la app y puedes abrir o mover esta carpeta cuando quieras.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenDownloadsFolder,
                        enabled = !isMovingFolder,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Abrir carpeta", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onChangeDownloadsFolder,
                        enabled = !isMovingFolder && !downloadState.isDownloading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isMovingFolder) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Rounded.DriveFileMove, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mover carpeta", maxLines = 1)
                        }
                    }
                }

                if (settings.server.isConfigured) {
                    Spacer(modifier = Modifier.height(12.dp))
                    if (downloadState.isDownloading) {
                        OutlinedButton(
                            onClick = onCancelDownloads,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Cancelar descarga (${downloadState.completedCount}/${downloadState.totalCount})",
                                color = TiktuzAccent
                            )
                        }
                    } else {
                        Button(
                            onClick = onDownloadAll,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Descargar toda la biblioteca")
                        }
                    }
                }
            }

            // 4. Appearance / Interface
            SettingsSection(title = "Interfaz") {
                SwitchRow(
                    title = "Ocultar portadas",
                    subtitle = "Oculta las carátulas en la lista y el reproductor. Ahorra datos, caché y hace la lista más compacta.",
                    checked = settings.hideCoverArt,
                    onCheckedChange = onHideCoverArtChange
                )
            }

            // 5. Storage & Cache management
            SettingsSection(title = "Almacenamiento y caché") {
                StorageStatRow(
                    label = "Descargadas del servidor",
                    value = "${storageStats.downloadedSongsCount} canciones · ${formatBytes(storageStats.downloadedBytes)}",
                    accentColor = TiktuzMint
                )
                Spacer(modifier = Modifier.height(8.dp))
                StorageStatRow(
                    label = "Caché de portadas",
                    value = formatBytes(storageStats.coverCacheBytes)
                )
                Spacer(modifier = Modifier.height(8.dp))
                StorageStatRow(
                    label = "Caché de letras",
                    value = "${storageStats.cachedLyricsCount} canciones"
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onClearCoverCache,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Limpiar portadas", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onClearLyricsCache,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Limpiar letras", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onClearAllCache,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TiktuzSurfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Eliminar caché (conserva tu música)")
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { confirmDeleteDownloads = true },
                    enabled = storageStats.downloadedSongsCount > 0 || storageStats.downloadedBytes > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Borrar descargas del servidor",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (confirmDeleteDownloads) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDownloads = false },
            title = { Text("¿Borrar descargas del servidor?") },
            text = {
                Text("Se eliminarán ${storageStats.downloadedSongsCount} canciones descargadas (${formatBytes(storageStats.downloadedBytes)}) de la app. Tu servidor y tus archivos locales del teléfono no se verán afectados.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteDownloads = false
                        onClearAllDownloads()
                    }
                ) {
                    Text("Borrar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDownloads = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("¿Desconectar servidor?") },
            text = {
                Text("Se quitarán las canciones y descargas de tu servidor Navidrome. Tu música local del teléfono se conservará.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDisconnect = false
                        onDisconnectServer()
                    }
                ) {
                    Text("Desconectar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = TiktuzSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = TiktuzAccent,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StorageStatRow(
    label: String,
    value: String,
    accentColor: androidx.compose.ui.graphics.Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = accentColor ?: MaterialTheme.colorScheme.onSurface
        )
    }
}
