package com.tiktuz.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.data.prefs.AppSettings
import com.tiktuz.player.playback.PlayerUiState
import com.tiktuz.player.playback.SleepTimerState
import com.tiktuz.player.ui.CoverImage
import com.tiktuz.player.ui.LyricsUiState
import com.tiktuz.player.ui.formatTimeMs
import com.tiktuz.player.ui.theme.TiktuzAccent
import com.tiktuz.player.ui.theme.TiktuzGold
import com.tiktuz.player.ui.theme.TiktuzMint
import com.tiktuz.player.ui.theme.TiktuzSurface
import com.tiktuz.player.ui.theme.TiktuzSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    playerState: PlayerUiState,
    sleepTimerState: SleepTimerState,
    lyricsState: LyricsUiState,
    settings: AppSettings,
    buildCoverUrl: (String?, Int) -> String?,
    onBack: () -> Unit,
    onOpenCarMode: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onDownloadSong: (SongEntity) -> Unit,
    onDeleteLocalSong: (SongEntity) -> Unit,
    onPlayFromQueue: (Int) -> Unit,
    onLoadLyrics: (Boolean) -> Unit,
    onStartSleepMinutes: (Int) -> Unit,
    onStartSleepEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit
) {
    val song = playerState.currentSong
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    LaunchedEffect(song?.id, showLyrics) {
        if (showLyrics && song != null) {
            onLoadLyrics(false)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (song == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No hay canción reproduciéndose")
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = onBack) { Text("Volver a canciones") }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Cerrar",
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Status badge (Local vs Streaming + Sleep timer)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = TiktuzSurfaceVariant,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when {
                                song.isLocalDevice -> "Teléfono · ${song.suffix.uppercase()}"
                                playerState.isPlayingFromLocalFile -> "Offline · ${(song.downloadedFormat ?: "LOCAL").uppercase()}"
                                else -> "Streaming · ${settings.downloadFormat.apiValue.uppercase()}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                song.isLocalDevice -> TiktuzGold
                                playerState.isPlayingFromLocalFile -> TiktuzMint
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    if (sleepTimerState.active) {
                        Surface(
                            color = TiktuzGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.clickable { showSleepSheet = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    tint = TiktuzGold,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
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
                }

                IconButton(onClick = onOpenCarMode) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = "Modo Coche",
                        tint = TiktuzGold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Center visual: Lyrics panel OR Artwork / Minimal display
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (showLyrics) {
                    LyricsPanel(
                        lyricsState = lyricsState,
                        positionMs = playerState.positionMs,
                        onSeekTo = onSeekTo,
                        onRetry = { onLoadLyrics(true) }
                    )
                } else if (settings.hideCoverArt) {
                    // Clean minimal emblem when cover art is hidden
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(136.dp)
                                .clip(CircleShape)
                                .background(TiktuzSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = TiktuzAccent,
                                modifier = Modifier.size(64.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Portadas ocultas",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val coverUrl = buildCoverUrl(song.coverArtId, 600)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(TiktuzSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coverUrl != null) {
                            CoverImage(
                                coverArtId = song.coverArtId,
                                coverUrl = coverUrl,
                                sizePx = 600,
                                contentDescription = song.title,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = TiktuzAccent.copy(alpha = 0.7f),
                                modifier = Modifier.size(72.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Title, artist, favorite & download icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!song.isLocalDevice) {
                    IconButton(
                        onClick = {
                            if (song.isDownloaded) onDeleteLocalSong(song) else onDownloadSong(song)
                        }
                    ) {
                        Icon(
                            imageVector = if (song.isDownloaded) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.CloudDownload
                            },
                            contentDescription = if (song.isDownloaded) "Descargada" else "Descargar",
                            tint = if (song.isDownloaded) TiktuzMint else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = { onToggleFavorite(song) }) {
                    Icon(
                        imageVector = if (song.starred) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorita",
                        tint = if (song.starred) TiktuzAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Seek bar
            val durationMs = playerState.durationMs.coerceAtLeast(1L)
            var isDragging by remember { mutableStateOf(false) }
            var sliderFraction by remember { mutableFloatStateOf(0f) }
            val currentFraction = if (isDragging) {
                sliderFraction
            } else {
                (playerState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            }

            Slider(
                value = currentFraction,
                onValueChange = {
                    isDragging = true
                    sliderFraction = it
                },
                onValueChangeFinished = {
                    isDragging = false
                    onSeekTo((sliderFraction * durationMs).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = TiktuzAccent,
                    activeTrackColor = TiktuzAccent,
                    inactiveTrackColor = TiktuzSurfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatTimeMs(
                        if (isDragging) (sliderFraction * durationMs).toLong() else playerState.positionMs
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatTimeMs(playerState.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Playback controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Aleatorio",
                        tint = if (playerState.shuffleEnabled) TiktuzAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onPrevious,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Anterior",
                        modifier = Modifier.size(38.dp)
                    )
                }

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = TiktuzAccent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.size(72.dp)
                ) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Reproducir o pausar",
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onNext,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Siguiente",
                        modifier = Modifier.size(38.dp)
                    )
                }

                IconButton(onClick = onCycleRepeat) {
                    val icon = if (playerState.repeatMode == Player.REPEAT_MODE_ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = "Repetir",
                        tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) {
                            TiktuzAccent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Utility action row: Lyrics, Sleep Timer, Queue
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerActionChip(
                    icon = Icons.Rounded.Lyrics,
                    label = "Letras",
                    active = showLyrics,
                    onClick = { showLyrics = !showLyrics }
                )
                PlayerActionChip(
                    icon = Icons.Rounded.Bedtime,
                    label = "Temporizador",
                    active = sleepTimerState.active,
                    onClick = { showSleepSheet = true }
                )
                PlayerActionChip(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Cola (${playerState.queue.size})",
                    active = false,
                    onClick = { showQueueSheet = true }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showSleepSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSleepSheet = false },
            containerColor = TiktuzSurface
        ) {
            SleepTimerSheetContent(
                state = sleepTimerState,
                onSelectMinutes = { mins ->
                    onStartSleepMinutes(mins)
                    showSleepSheet = false
                },
                onSelectEndOfTrack = {
                    onStartSleepEndOfTrack()
                    showSleepSheet = false
                },
                onCancelTimer = {
                    onCancelSleepTimer()
                    showSleepSheet = false
                }
            )
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = TiktuzSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Cola de reproducción (${playerState.queue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(playerState.queue, key = { idx, item -> "${item.id}_$idx" }) { idx, qSong ->
                        val isCurrent = idx == playerState.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) TiktuzAccent.copy(alpha = 0.14f) else TiktuzSurface)
                                .clickable {
                                    onPlayFromQueue(idx)
                                    showQueueSheet = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isCurrent) TiktuzAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(32.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qSong.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) TiktuzAccent else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = qSong.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPanel(
    lyricsState: LyricsUiState,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
    onRetry: () -> Unit
) {
    Surface(
        color = TiktuzSurface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            lyricsState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Buscando letras...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            lyricsState.notFound || lyricsState.lyrics == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No se encontraron letras para esta canción",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Navidrome entrega letras embebidas en el archivo o archivos .lrc junto a la canción.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reintentar")
                        }
                    }
                }
            }

            else -> {
                val lyrics = lyricsState.lyrics
                val listState = rememberLazyListState()
                val activeIndex = if (lyrics.synced) {
                    var found = -1
                    for (i in lyrics.lines.indices) {
                        val t = lyrics.lines[i].startMs
                        if (t != null && t <= positionMs + 250L) {
                            found = i
                        }
                    }
                    found
                } else {
                    -1
                }

                LaunchedEffect(activeIndex) {
                    if (lyrics.synced && activeIndex >= 0) {
                        listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(lyrics.lines) { idx, line ->
                        val isActive = lyrics.synced && idx == activeIndex
                        val display = line.text.ifBlank { "• • •" }
                        Text(
                            text = display,
                            fontSize = if (isActive) 21.sp else 16.sp,
                            lineHeight = if (isActive) 28.sp else 23.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isActive -> TiktuzAccent
                                lyrics.synced -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = line.startMs != null) {
                                    line.startMs?.let(onSeekTo)
                                }
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) TiktuzAccent.copy(alpha = 0.20f) else TiktuzSurfaceVariant,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) TiktuzAccent else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) TiktuzAccent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun SleepTimerSheetContent(
    state: SleepTimerState,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit
) {
    val presets = listOf(5, 10, 15, 30, 45, 60)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = "Temporizador de apagado",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (state.active) {
                if (state.stopAfterCurrentTrack) {
                    "Activo: se detendrá al terminar esta canción"
                } else {
                    "Activo: se pausará en ${formatTimeMs(state.remainingSeconds * 1000L)}"
                }
            } else {
                "La música bajará el volumen suavemente y se pausará al terminar."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.active) TiktuzGold else MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(16.dp))

        presets.chunked(3).forEach { rowPresets ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowPresets.forEach { mins ->
                    Surface(
                        color = TiktuzSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectMinutes(mins) }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$mins min",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            color = TiktuzSurfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelectEndOfTrack)
        ) {
            Box(
                modifier = Modifier.padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Al terminar esta canción",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        if (state.active) {
            Spacer(modifier = Modifier.height(10.dp))
            TextButton(
                onClick = onCancelTimer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Desactivar temporizador", color = TiktuzAccent)
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
    }
}
