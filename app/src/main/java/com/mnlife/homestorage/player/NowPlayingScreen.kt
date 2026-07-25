package com.mnlife.homestorage.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOn
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.mnlife.homestorage.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

/** How often the current playback position is polled to update the progress bar, in ms. */
private const val POSITION_UPDATE_INTERVAL_MS = 500L

/** Selectable playback speeds. */
private val SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

/** Selectable sleep-timer durations in minutes. */
private val SLEEP_OPTIONS = listOf(15, 30, 45, 60)

/**
 * A polished "Now Playing" screen shown when the streamed media is audio. It observes [player]
 * directly and offers album art (or synced [lyrics]), a scrubbable progress bar, transport
 * controls, and secondary controls for repeat mode, playback speed and a sleep timer.
 */
@Composable
fun NowPlayingScreen(
    player: Player,
    fallbackTitle: String,
    lyrics: List<LyricLine> = emptyList(),
    trackTitles: List<String> = emptyList(),
    currentIndex: Int = 0,
    onSelectTrack: (Int) -> Unit = {},
    onBack: () -> Unit,
) {
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var isBuffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var metadata by remember { mutableStateOf(player.mediaMetadata) }
    var duration by remember { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var position by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var repeatMode by remember { mutableIntStateOf(player.repeatMode) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }

    // While the user is dragging the slider we hold a preview value and stop syncing from playback.
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }

    var showLyrics by remember { mutableStateOf(false) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepRemainingMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY || state == Player.STATE_ENDED) {
                    duration = player.duration.coerceAtLeast(0L)
                }
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                metadata = mediaMetadata
            }

            override fun onRepeatModeChanged(mode: Int) { repeatMode = mode }

            override fun onPlaybackParametersChanged(parameters: PlaybackParameters) {
                speed = parameters.speed
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Poll the current position while the screen is visible.
    LaunchedEffect(player) {
        while (isActive) {
            if (!scrubbing) {
                position = player.currentPosition.coerceAtLeast(0L)
                val d = player.duration
                if (d > 0) duration = d
            }
            delay(POSITION_UPDATE_INTERVAL_MS)
        }
    }

    // Sleep timer: pause playback after the selected number of minutes.
    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes <= 0) {
            sleepRemainingMs = 0L
            return@LaunchedEffect
        }
        var left = sleepMinutes * 60_000L
        while (left > 0 && isActive) {
            sleepRemainingMs = left
            delay(1000L)
            left -= 1000L
        }
        if (isActive && sleepMinutes > 0) {
            player.pause()
            sleepMinutes = 0
            sleepRemainingMs = 0L
        }
    }

    val title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: fallbackTitle
    val artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() }
        ?: metadata.albumArtist?.toString()?.takeIf { it.isNotBlank() }
    val artwork: Any? = metadata.artworkData ?: metadata.artworkUri

    val topColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer,
        label = "backgroundTop",
    )
    val background = Brush.verticalGradient(
        listOf(topColor, MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface),
    )

    val sliderPosition = if (scrubbing) scrubValue else position.toFloat()
    val sliderMax = duration.coerceAtLeast(1L).toFloat()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .padding(24.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(PaddingValues(top = 48.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val canShowLyrics = lyrics.isNotEmpty()
            if (showLyrics && canShowLyrics) {
                LyricsView(
                    lyrics = lyrics,
                    positionMs = position,
                    modifier = Modifier
                        .clickable { showLyrics = false }
                        .fillMaxWidth()
                        .widthIn(max = 480.dp)
                        .aspectRatio(1f),
                )
            } else {
                AlbumArt(
                    artwork = artwork,
                    modifier = if (canShowLyrics) {
                        Modifier.clickable { showLyrics = true }
                    } else {
                        Modifier
                    },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist != null) {
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Slider(
                value = sliderPosition.coerceIn(0f, sliderMax),
                onValueChange = {
                    scrubbing = true
                    scrubValue = it
                },
                onValueChangeFinished = {
                    player.seekTo(scrubValue.toLong())
                    position = scrubValue.toLong()
                    scrubbing = false
                },
                valueRange = 0f..sliderMax,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .padding(top = 24.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTime(sliderPosition.toLong()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatTime(duration),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SecondaryControls(
                repeatMode = repeatMode,
                onCycleRepeat = { player.repeatMode = nextRepeatMode(repeatMode) },
                speed = speed,
                onSpeedSelected = { player.setPlaybackSpeed(it) },
                sleepMinutes = sleepMinutes,
                sleepRemainingMs = sleepRemainingMs,
                onSleepSelected = { sleepMinutes = it },
                lyricsAvailable = lyrics.isNotEmpty(),
                showingLyrics = showLyrics,
                onToggleLyrics = { showLyrics = !showLyrics },
                trackTitles = trackTitles,
                currentIndex = currentIndex,
                onSelectTrack = onSelectTrack,
            )

            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0L)) },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay10,
                        contentDescription = stringResource(R.string.player_rewind),
                        modifier = Modifier.size(36.dp),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(36.dp),
                            )
                        } else {
                            IconButton(
                                onClick = {
                                    if (player.isPlaying) player.pause() else player.play()
                                },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause
                                    else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(
                                        if (isPlaying) R.string.player_pause else R.string.play
                                    ),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = {
                        val known = player.duration.takeIf { it > 0 }
                        val target = player.currentPosition + 10_000
                        player.seekTo(if (known != null) target.coerceAtMost(known) else target)
                    },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Forward10,
                        contentDescription = stringResource(R.string.player_forward),
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }
    }
}

/**
 * A button that opens a dropdown listing every track (audio/video) in the current directory and
 * jumps playback to the tapped one. Shared by the audio "Now Playing" controls and the video view.
 */
@Composable
fun TrackPickerButton(
    trackTitles: List<String>,
    currentIndex: Int,
    onSelectTrack: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Filled.QueueMusic,
                contentDescription = stringResource(R.string.player_playlist),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            trackTitles.forEachIndexed { index, title ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (index == currentIndex) FontWeight.Bold else null,
                            color = if (index == currentIndex) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectTrack(index)
                    },
                )
            }
        }
    }
}

@Composable
private fun SecondaryControls(
    repeatMode: Int,
    onCycleRepeat: () -> Unit,
    speed: Float,
    onSpeedSelected: (Float) -> Unit,
    sleepMinutes: Int,
    sleepRemainingMs: Long,
    onSleepSelected: (Int) -> Unit,
    lyricsAvailable: Boolean,
    showingLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    trackTitles: List<String>,
    currentIndex: Int,
    onSelectTrack: (Int) -> Unit,
) {
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Repeat mode.
        IconButton(onClick = onCycleRepeat) {
            val (icon, active) = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> Icons.Filled.RepeatOne to true
                Player.REPEAT_MODE_ALL -> Icons.Filled.RepeatOn to true
                else -> Icons.Filled.Repeat to false
            }
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.player_repeat),
                tint = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Track picker (playlist of the current directory).
        if (trackTitles.size > 1) {
            TrackPickerButton(
                trackTitles = trackTitles,
                currentIndex = currentIndex,
                onSelectTrack = onSelectTrack,
            )
        }

        // Playback speed.
        Box {
            IconButton(onClick = { speedMenu = true }) {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = stringResource(R.string.player_speed),
                    tint = if (speed != 1.0f) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                SPEEDS.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(String.format(Locale.US, "%.2fx", option)) },
                        onClick = { onSpeedSelected(option); speedMenu = false },
                    )
                }
            }
        }

        // Sleep timer.
        Box {
            IconButton(onClick = { sleepMenu = true }) {
                Icon(
                    imageVector = Icons.Filled.Bedtime,
                    contentDescription = stringResource(R.string.player_sleep_timer),
                    tint = if (sleepMinutes > 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_off)) },
                    onClick = { onSleepSelected(0); sleepMenu = false },
                )
                SLEEP_OPTIONS.forEach { minutes ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sleep_minutes, minutes)) },
                        onClick = { onSleepSelected(minutes); sleepMenu = false },
                    )
                }
            }
        }

        // Lyrics toggle (only meaningful when lyrics are available).
        IconButton(onClick = onToggleLyrics, enabled = lyricsAvailable) {
            Icon(
                imageVector = Icons.Filled.Subtitles,
                contentDescription = stringResource(R.string.player_show_lyrics),
                tint = when {
                    !lyricsAvailable -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    showingLyrics -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }

    if (sleepMinutes > 0 && sleepRemainingMs > 0) {
        Text(
            text = stringResource(R.string.sleep_remaining, formatTime(sleepRemainingMs)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun LyricsView(
    lyrics: List<LyricLine>,
    positionMs: Long,
    modifier: Modifier = Modifier,
) {
    val current = Lrc.indexAt(lyrics, positionMs)
    Surface(
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 4.dp,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Show a small window of lines around the current one.
            for (offset in -2..2) {
                val index = current + offset
                val line = lyrics.getOrNull(index)
                val isCurrent = offset == 0 && index in lyrics.indices
                Text(
                    text = line?.text ?: "",
                    style = if (isCurrent) MaterialTheme.typography.titleMedium
                    else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun AlbumArt(artwork: Any?, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 360.dp)
            .aspectRatio(1f),
    ) {
        if (artwork != null) {
            AsyncImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp)),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(96.dp),
                )
            }
        }
    }
}

/** Cycle order for the repeat button: off -> single loop -> repeat all -> off. */
private fun nextRepeatMode(current: Int): Int = when (current) {
    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
    else -> Player.REPEAT_MODE_OFF
}

private fun formatTime(millis: Long): String {
    if (millis <= 0L) return "0:00"
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
