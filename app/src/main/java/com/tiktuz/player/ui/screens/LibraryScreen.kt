package com.tiktuz.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tiktuz.player.data.db.DownloadState
import com.tiktuz.player.data.db.PlaylistEntity
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.prefs.AppSettings
import com.tiktuz.player.data.prefs.SortOrder
import com.tiktuz.player.download.DownloadProgressState
import com.tiktuz.player.playback.PlayerUiState
import com.tiktuz.player.playback.SleepTimerState
import com.tiktuz.player.ui.LibraryTab
import com.tiktuz.player.ui.formatDurationSec
import com.tiktuz.player.ui.formatTimeMs
import com.tiktuz.player.ui.theme.TiktuzAccent
import com.tiktuz.player.ui.theme.TiktuzGold
import com.tiktuz.player.ui.theme.TiktuzMint
import com.tiktuz.player.ui.theme.TiktuzSurface
import com.tiktuz.player.ui.theme.TiktuzSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    allSongsCount: Int,
    downloadedSongsCount: Int,
    visibleSongs: List<SongEntity>,
    playlists: List<PlaylistEntity>,
    selectedTab: LibraryTab,
    selectedPlaylist: PlaylistEntity?,
    searchQuery: String,
    settings: AppSettings,
    isSyncing: Boolean,
    playerState: PlayerUiState,
    downloadState: DownloadProgressState,
    sleepTimerState: SleepTimerState,
    buildCoverUrl: (String?, Int) -> String?,
    onSelectTab: (LibraryTab) -> Unit,
    onOpenPlaylist: (PlaylistEntity) -> Unit,
    onClosePlaylist: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOrder) -> Unit,
    onSync: () -> Unit,
    onPlaySong: (SongEntity) -> Unit,
    onShufflePlay: () -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onDownloadAll: () -> Unit,
    onDownloadList: (List<SongEntity>) -> Unit,
    onDownloadSingle: (SongEntity) -> Unit,
    onDeleteLocalSong: (SongEntity) -> Unit,
    onCancelDownloads: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenCarMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    if (selectedPlaylist != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onClosePlaylist) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                            }
                            Text(
                                text = selectedPlaylist.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Column {
                            Text(
                                text = "Tiktuz",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$allSongsCount canciones · $downloadedSongsCount offline",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onSync, enabled = !isSyncing) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Sincronizar")
                        }
                    }
                    IconButton(onClick = onOpenCarMode) {
                        Icon(
                            imageVector = Icons.Rounded.DirectionsCar,
                            contentDescription = "Modo Coche",
                            tint = TiktuzGold
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Configuración")
                    }
                }
            )
        },
        bottomBar = {
            val current = playerState.currentSong
            if (current != null) {
                MiniPlayerBar(
                    song = current,
                    playerState = playerState,
                    sleepTimerState = sleepTimerState,
                    hideCoverArt = settings.hideCoverArt,
                    coverUrl = buildCoverUrl(current.coverArtId, 160),
                    onClick = onOpenNowPlaying,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Buscar canción o artista...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpiar")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TiktuzSurface,
                    unfocusedContainerColor = TiktuzSurface,
                    unfocusedBorderColor = TiktuzSurfaceVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Filter tabs
            if (selectedPlaylist == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryTab.entries.forEach { tab ->
                        val label = when (tab) {
                            LibraryTab.ALL -> "${tab.label} ($allSongsCount)"
                            LibraryTab.DOWNLOADED -> "${tab.label} ($downloadedSongsCount)"
                            else -> tab.label
                        }
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { onSelectTab(tab) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Live download banner
            if (downloadState.isDownloading) {
                DownloadBanner(
                    state = downloadState,
                    onCancel = onCancelDownloads
                )
            }

            // Show playlists list if on PLAYLISTS tab and no playlist selected
            if (selectedTab == LibraryTab.PLAYLISTS && selectedPlaylist == null) {
                if (playlists.isEmpty()) {
                    EmptyStateBox(
                        title = "Sin playlists todavía",
                        subtitle = "Crea playlists en Navidrome y pulsa sincronizar arriba."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = TiktuzSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenPlaylist(pl) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(TiktuzAccent.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                            contentDescription = null,
                                            tint = TiktuzAccent
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pl.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pl.songCount} canciones · ${formatDurationSec(pl.durationSec)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Action row: Shuffle + Download All / List + Sort
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onShufflePlay,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Aleatorio", maxLines = 1)
                    }

                    val pendingCount = visibleSongs.count { !it.isDownloaded }
                    FilledTonalButton(
                        onClick = {
                            if (selectedPlaylist != null || selectedTab == LibraryTab.FAVORITES) {
                                onDownloadList(visibleSongs)
                            } else {
                                onDownloadAll()
                            }
                        },
                        enabled = !downloadState.isDownloading && pendingCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = TiktuzSurfaceVariant
                        ),
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Icon(
                            imageVector = if (pendingCount == 0) {
                                Icons.Rounded.DownloadDone
                            } else {
                                Icons.Rounded.CloudDownload
                            },
                            contentDescription = null,
                            tint = if (pendingCount == 0) TiktuzMint else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (pendingCount == 0) "Todo offline" else "Bajar ($pendingCount)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (selectedPlaylist == null) {
                        Box {
                            IconButton(onClick = { sortMenuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Ordenar"
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = order.label,
                                                fontWeight = if (settings.sortOrder == order) {
                                                    FontWeight.Bold
                                                } else {
                                                    FontWeight.Normal
                                                },
                                                color = if (settings.sortOrder == order) {
                                                    TiktuzAccent
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                        },
                                        onClick = {
                                            sortMenuExpanded = false
                                            onSortChange(order)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Song list
                if (visibleSongs.isEmpty()) {
                    EmptyStateBox(
                        title = if (searchQuery.isNotBlank()) {
                            "Sin resultados"
                        } else if (selectedTab == LibraryTab.DOWNLOADED) {
                            "Aún no descargas canciones"
                        } else if (selectedTab == LibraryTab.FAVORITES) {
                            "Sin favoritas todavía"
                        } else {
                            "Biblioteca vacía"
                        },
                        subtitle = if (selectedTab == LibraryTab.DOWNLOADED) {
                            "Pulsa \"Bajar\" en la pestaña Todas para guardar tu música en ${settings.downloadFormat.apiValue.uppercase()} ligero."
                        } else {
                            "Toca el botón de actualizar arriba para traer tus canciones."
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(visibleSongs, key = { it.id }) { song ->
                            SongRow(
                                song = song,
                                isPlaying = playerState.currentSong?.id == song.id,
                                hideCoverArt = settings.hideCoverArt,
                                coverUrl = buildCoverUrl(song.coverArtId, 140),
                                onClick = { onPlaySong(song) },
                                onToggleFavorite = { onToggleFavorite(song) },
                                onDownload = { onDownloadSingle(song) },
                                onDeleteLocal = { onDeleteLocalSong(song) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadBanner(
    state: DownloadProgressState,
    onCancel: () -> Unit
) {
    Surface(
        color = TiktuzSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Descargando ${state.completedCount}/${state.totalCount} · ${state.formatLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TiktuzMint
                    )
                    if (state.currentTitle.isNotBlank()) {
                        Text(
                            text = state.currentTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onCancel) {
                    Text("Cancelar", color = TiktuzAccent)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            val fraction = if (state.totalCount > 0) {
                state.completedCount.toFloat() / state.totalCount.toFloat()
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = TiktuzMint,
                trackColor = TiktuzSurface
            )
        }
    }
}

@Composable
private fun SongRow(
    song: SongEntity,
    isPlaying: Boolean,
    hideCoverArt: Boolean,
    coverUrl: String?,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    onDeleteLocal: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (isPlaying) TiktuzAccent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.background
            )
            .padding(horizontal = 16.dp, vertical = if (hideCoverArt) 9.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!hideCoverArt) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TiktuzSurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl != null) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                color = if (isPlaying) TiktuzAccent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (song.downloadState) {
                    DownloadState.DOWNLOADED -> {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Descargada",
                            tint = TiktuzMint,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    DownloadState.DOWNLOADING, DownloadState.QUEUED -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.8.dp,
                            color = TiktuzGold
                        )
                    }
                }
                Text(
                    text = "${song.artist} · ${formatDurationSec(song.durationSec)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (song.starred) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favorita",
                tint = if (song.starred) TiktuzAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Opciones",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                if (song.isDownloaded) {
                    DropdownMenuItem(
                        text = {
                            Text("Eliminar descarga (${song.downloadedFormat?.uppercase() ?: ""})")
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onDeleteLocal()
                        }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Descargar para sin Wi-Fi") },
                        leadingIcon = {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onDownload()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    song: SongEntity,
    playerState: PlayerUiState,
    sleepTimerState: SleepTimerState,
    hideCoverArt: Boolean,
    coverUrl: String?,
    onClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Surface(
        color = TiktuzSurface,
        tonalElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column {
            val progress = if (playerState.durationMs > 0L) {
                (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = TiktuzAccent,
                trackColor = TiktuzSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!hideCoverArt) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(TiktuzSurfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coverUrl != null) {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = TiktuzAccent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (playerState.isPlayingFromLocalFile) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(TiktuzMint)
                            )
                        }
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (sleepTimerState.active) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = null,
                                tint = TiktuzGold,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (sleepTimerState.stopAfterCurrentTrack) {
                                    "Fin pista"
                                } else {
                                    formatTimeMs(sleepTimerState.remainingSeconds * 1000L)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = TiktuzGold
                            )
                        }
                    }
                }

                IconButton(onClick = onTogglePlayPause) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Reproducir o pausar",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Siguiente",
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            HorizontalDivider(color = TiktuzSurfaceVariant, thickness = 0.5.dp)
        }
    }
}

@Composable
private fun EmptyStateBox(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
