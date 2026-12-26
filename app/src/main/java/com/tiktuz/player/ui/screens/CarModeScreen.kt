package com.tiktuz.player.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tiktuz.player.data.db.SongEntity
import com.tiktuz.player.playback.PlayerUiState
import com.tiktuz.player.playback.SleepTimerState
import com.tiktuz.player.ui.formatTimeMs
import com.tiktuz.player.ui.theme.TiktuzAccent
import com.tiktuz.player.ui.theme.TiktuzGold
import com.tiktuz.player.ui.theme.TiktuzMint
import com.tiktuz.player.ui.theme.TiktuzSurface
import com.tiktuz.player.ui.theme.TiktuzSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarModeScreen(
    playerState: PlayerUiState,
    sleepTimerState: SleepTimerState,
    onExit: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onShuffleAllFallback: () -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onStartSleepMinutes: (Int) -> Unit,
    onStartSleepEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit
) {
    val context = LocalContext.current
    var showSleepSheet by remember { mutableStateOf(false) }

    // Keep screen awake while in Car Mode
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val song = playerState.currentSong

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050608))
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with large exit button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = TiktuzSurfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.clickable(onClick = onExit)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Salir",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Salir",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = TiktuzGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (playerState.isPlayingFromLocalFile) "OFFLINE" else "MODO COCHE",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (playerState.isPlayingFromLocalFile) TiktuzMint else TiktuzGold
                    )
                }
            }

            // Huge glanceable song title and artist
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = song?.title ?: "Sin canción activa",
                    fontSize = 32.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = song?.artist ?: "Pulsa Aleatorio para empezar",
                    fontSize = 22.sp,
                    color = Color(0xFFB4BCD0),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(22.dp))

                val progress = if (playerState.durationMs > 0L) {
                    (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = TiktuzAccent,
                    trackColor = Color(0xFF222634)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTimeMs(playerState.positionMs),
                        fontSize = 15.sp,
                        color = Color(0xFFB4BCD0)
                    )
                    Text(
                        text = formatTimeMs(playerState.durationMs),
                        fontSize = 15.sp,
                        color = Color(0xFFB4BCD0)
                    )
                }
            }

            // Massive driving-safe transport buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = onPrevious,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xFF1C2030),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(92.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Anterior",
                        modifier = Modifier.size(54.dp)
                    )
                }

                FilledIconButton(
                    onClick = {
                        if (song == null) onShuffleAllFallback() else onTogglePlayPause()
                    },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = TiktuzAccent,
                        contentColor = Color(0xFF140502)
                    ),
                    modifier = Modifier.size(124.dp)
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Play o Pausa",
                        modifier = Modifier.size(68.dp)
                    )
                }

                FilledIconButton(
                    onClick = onNext,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xFF1C2030),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(92.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Siguiente",
                        modifier = Modifier.size(54.dp)
                    )
                }
            }

            // Bottom huge utility pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CarActionButton(
                    icon = Icons.Rounded.Shuffle,
                    label = "Aleatorio",
                    active = playerState.shuffleEnabled,
                    onClick = {
                        if (song == null) onShuffleAllFallback() else onToggleShuffle()
                    },
                    modifier = Modifier.weight(1f)
                )

                CarActionButton(
                    icon = if (song?.starred == true) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = "Favorita",
                    active = song?.starred == true,
                    onClick = { song?.let(onToggleFavorite) },
                    modifier = Modifier.weight(1f)
                )

                CarActionButton(
                    icon = Icons.Rounded.Bedtime,
                    label = if (sleepTimerState.active) {
                        if (sleepTimerState.stopAfterCurrentTrack) "Fin" else formatTimeMs(sleepTimerState.remainingSeconds * 1000L)
                    } else {
                        "Timer"
                    },
                    active = sleepTimerState.active,
                    onClick = { showSleepSheet = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showSleepSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSleepSheet = false },
            containerColor = TiktuzSurface
        ) {
            SleepTimerSheetContent(
                state = sleepTimerState,
                onSelectMinutes = {
                    onStartSleepMinutes(it)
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
}

@Composable
private fun CarActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (active) TiktuzAccent.copy(alpha = 0.28f) else Color(0xFF1A1D2B),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .height(68.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) TiktuzAccent else Color.White,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) TiktuzAccent else Color.White,
                maxLines = 1
            )
        }
    }
}
