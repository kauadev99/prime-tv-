package com.example.ui.player

import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.core.security.InputValidators
import com.example.domain.model.EpisodeItem
import com.example.domain.model.LiveChannel
import com.example.domain.model.UserSettings
import com.example.ui.auth.findActivity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PrimeBorderSubtle
import com.example.ui.theme.PrimeError
import com.example.ui.theme.PrimeGoldBright
import com.example.ui.theme.PrimeObsidian
import com.example.ui.theme.PrimeStatusPill
import com.example.ui.theme.PrimeSuccess
import com.example.ui.theme.PrimeSurface
import com.example.ui.theme.PrimeTextPrimary
import com.example.ui.theme.PrimeTextSecondary
import kotlinx.coroutines.delay

data class PlaybackRequest(
    val contentId: String,
    val contentType: String,
    val title: String,
    val subtitle: String = "",
    val posterUrl: String = "",
    val streamUrl: String,
    val resumePositionMs: Long = 0L,
    val isLive: Boolean = false,
    val seriesId: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val nextEpisode: EpisodeItem? = null,
)

private data class TrackOption(
    val label: String,
    val group: Tracks.Group,
    val trackIndex: Int,
    val selected: Boolean,
)

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    request: PlaybackRequest,
    liveChannels: List<LiveChannel>,
    settings: UserSettings,
    onSwitchChannel: (LiveChannel) -> Unit,
    onPlayNextEpisode: (EpisodeItem) -> Unit,
    onSaveProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var isLandscape by remember { mutableStateOf(true) }
    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var retryCount by remember { mutableIntStateOf(0) }
    var currentPosMs by remember { mutableLongStateOf(request.resumePositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showVolumeSlider by remember { mutableStateOf(false) }

    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volumeFraction by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume.toFloat())
    }

    val exoPlayer = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("PrimeTVPlus/1.0 (Android)")
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(25_000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
    }

    fun applySystemBars(fullscreenLandscape: Boolean) {
        activity?.let { act ->
            act.requestedOrientation = if (fullscreenLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreenLandscape) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(isLandscape) {
        applySystemBars(isLandscape)
    }

    DisposableEffect(Unit) {
        onDispose {
            onSaveProgress(exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.release()
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler {
        onSaveProgress(exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
        onClose()
    }

    LaunchedEffect(request.streamUrl, settings.preferredAudioLang, settings.subtitlesEnabled) {
        if (!InputValidators.isValidHttpsUrl(request.streamUrl)) {
            playerError = "URL de transmissão inválida ou não HTTPS: bloqueada por política de segurança."
            isBuffering = false
            return@LaunchedEffect
        }
        playerError = null
        isBuffering = true
        retryCount = 0

        val mimeType = when {
            request.streamUrl.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
            request.streamUrl.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
            else -> null
        }

        val mediaItem = MediaItem.Builder()
            .setUri(request.streamUrl)
            .apply { if (mimeType != null) setMimeType(mimeType) }
            .build()

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setPreferredAudioLanguage(settings.preferredAudioLang)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.subtitlesEnabled)
            .build()

        exoPlayer.setMediaItem(mediaItem)
        if (request.resumePositionMs > 5_000L && !request.isLive) {
            exoPlayer.seekTo(request.resumePositionMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playerError = null
                    retryCount = 0
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                if (settings.autoReconnect && retryCount < 3) {
                    retryCount++
                    playerError = "Conexão instável. Reconectando ($retryCount/3)..."
                } else {
                    playerError = "Erro na reprodução: ${error.localizedMessage ?: error.errorCodeName}"
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(retryCount) {
        if (retryCount in 1..3) {
            delay(2_000L * retryCount)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(exoPlayer, request.contentId) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            if (exoPlayer.isPlaying && currentPosMs > 3_000L) {
                onSaveProgress(currentPosMs, durationMs)
            }
            delay(3_000L)
        }
    }

    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying && !showChannelDrawer && !showAudioDialog && !showSubtitleDialog) {
            delay(5_000L)
            showControls = false
        }
    }

    fun collectTracks(trackType: Int): List<TrackOption> {
        val tracks = exoPlayer.currentTracks
        val result = mutableListOf<TrackOption>()
        for (group in tracks.groups) {
            if (group.type == trackType) {
                for (i in 0 until group.length) {
                    if (group.isTrackSupported(i)) {
                        val format = group.getTrackFormat(i)
                        val lang = format.language?.uppercase() ?: "UND"
                        val label = format.label ?: "$lang (${format.codecs ?: trackType})"
                        result.add(
                            TrackOption(
                                label = label,
                                group = group,
                                trackIndex = i,
                                selected = group.isTrackSelected(i),
                            ),
                        )
                    }
                }
            }
        }
        return result
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PrimeObsidian)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.MediaPlayPause -> {
                        showControls = true
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        true
                    }
                    Key.MediaPlay -> {
                        showControls = true
                        exoPlayer.play()
                        true
                    }
                    Key.MediaPause -> {
                        showControls = true
                        exoPlayer.pause()
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!showControls) {
                            showControls = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft, Key.MediaRewind -> {
                        if (!showControls && !request.isLive) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            showControls = true
                            true
                        } else if (!showControls) {
                            showControls = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight, Key.MediaFastForward -> {
                        if (!showControls && !request.isLive) {
                            exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                            showControls = true
                            true
                        } else if (!showControls) {
                            showControls = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!showControls) {
                            showControls = true
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { showControls = !showControls }
            .testTag("video_player_screen"),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering) {
            CircularProgressIndicator(
                color = PrimeGoldBright,
                modifier = Modifier.align(Alignment.Center).size(48.dp),
            )
        }

        if (!playerError.isNullOrBlank()) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                color = PrimeSurface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, PrimeError.copy(alpha = 0.6f)),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = playerError.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = PrimeTextPrimary,
                    )
                    Button(
                        onClick = {
                            playerError = null
                            isBuffering = true
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimeGoldBright, contentColor = PrimeObsidian),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tentar Reconectar")
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                PrimeObsidian.copy(alpha = 0.8f),
                                PrimeObsidian.copy(alpha = 0.15f),
                                PrimeObsidian.copy(alpha = 0.88f),
                            ),
                        ),
                    )
                    .systemBarsPadding()
                    .padding(16.dp),
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = {
                            onSaveProgress(exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
                            onClose()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Fechar player", tint = PrimeTextPrimary)
                        }
                        Column {
                            Text(
                                text = request.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = PrimeTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (request.subtitle.isNotBlank()) {
                                Text(
                                    text = request.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PrimeTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (request.isLive) {
                            PrimeStatusPill(label = "AO VIVO", color = PrimeSuccess)
                            if (liveChannels.size > 1) {
                                IconButton(onClick = { showChannelDrawer = !showChannelDrawer }) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Troca rápida de canal", tint = PrimeGoldBright)
                                }
                            }
                        }
                        IconButton(onClick = { showAudioDialog = true }) {
                            Icon(Icons.Rounded.AudioFile, contentDescription = "Selecionar áudio", tint = PrimeTextPrimary)
                        }
                        IconButton(onClick = { showSubtitleDialog = true }) {
                            Icon(Icons.Rounded.ClosedCaption, contentDescription = "Selecionar legendas", tint = PrimeTextPrimary)
                        }
                        IconButton(onClick = { showVolumeSlider = !showVolumeSlider }) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume", tint = PrimeTextPrimary)
                        }
                        IconButton(onClick = { isLandscape = !isLandscape }) {
                            Icon(
                                imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = "Alternar orientação",
                                tint = PrimeGoldBright,
                            )
                        }
                    }
                }

                // Center Play/Pause & Seek
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!request.isLive) {
                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Voltar 10 segundos", tint = PrimeTextPrimary, modifier = Modifier.size(36.dp))
                        }
                    }

                    Surface(
                        color = PrimeGoldBright,
                        shape = CircleShape,
                        modifier = Modifier.size(68.dp),
                    ) {
                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            modifier = Modifier.fillMaxSize().testTag("player_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                                tint = PrimeObsidian,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }

                    if (!request.isLive) {
                        IconButton(
                            onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Avançar 10 segundos", tint = PrimeTextPrimary, modifier = Modifier.size(36.dp))
                        }
                    }
                }

                // Bottom Bar (Progress / Volume / Next Episode)
                Column(
                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showVolumeSlider) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = PrimeGoldBright)
                            Spacer(modifier = Modifier.width(8.dp))
                            Slider(
                                value = volumeFraction,
                                onValueChange = { v ->
                                    volumeFraction = v
                                    val target = (v * maxVolume).toInt().coerceIn(0, maxVolume)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                },
                                colors = SliderDefaults.colors(thumbColor = PrimeGoldBright, activeTrackColor = PrimeGoldBright),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (!request.isLive && durationMs > 0L) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = formatDuration(currentPosMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = PrimeTextPrimary,
                            )
                            Slider(
                                value = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { frac ->
                                    val target = (frac * durationMs).toLong()
                                    currentPosMs = target
                                    exoPlayer.seekTo(target)
                                },
                                colors = SliderDefaults.colors(thumbColor = PrimeGoldBright, activeTrackColor = PrimeGoldBright),
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            )
                            Text(
                                text = formatDuration(durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = PrimeTextSecondary,
                            )
                        }
                    }

                    request.nextEpisode?.let { nextEp ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = { onPlayNextEpisode(nextEp) },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimeGoldBright, contentColor = PrimeObsidian),
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Próximo Episódio (E${nextEp.episodeNumber})")
                            }
                        }
                    }
                }
            }
        }

        // Quick Channel Switcher Drawer
        if (showChannelDrawer && request.isLive) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(280.dp)
                    .fillMaxSize()
                    .padding(vertical = 16.dp, horizontal = 12.dp),
                color = PrimeSurface.copy(alpha = 0.95f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, PrimeBorderSubtle),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Troca Rápida", style = MaterialTheme.typography.titleMedium, color = PrimeGoldBright)
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(liveChannels, key = { it.id }) { ch ->
                            Surface(
                                color = if (ch.id == request.contentId) PrimeGoldBright.copy(alpha = 0.2f) else PrimeObsidian,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    showChannelDrawer = false
                                    onSwitchChannel(ch)
                                },
                            ) {
                                Text(
                                    text = "#${ch.number} • ${ch.name}",
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PrimeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAudioDialog) {
        val tracks = remember { collectTracks(C.TRACK_TYPE_AUDIO) }
        AlertDialog(
            onDismissRequest = { showAudioDialog = false },
            containerColor = PrimeSurface,
            title = { Text("Faixas de Áudio", color = PrimeGoldBright) },
            text = {
                if (tracks.isEmpty()) {
                    Text("O stream atual possui apenas uma faixa de áudio padrão.", color = PrimeTextSecondary)
                } else {
                    Column {
                        tracks.forEach { opt ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.trackIndex))
                                        .build()
                                    showAudioDialog = false
                                },
                            ) {
                                RadioButton(selected = opt.selected, onClick = null)
                                Text(opt.label, color = PrimeTextPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAudioDialog = false }) { Text("Fechar", color = PrimeGoldBright) }
            },
        )
    }

    if (showSubtitleDialog) {
        val tracks = remember { collectTracks(C.TRACK_TYPE_TEXT) }
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            containerColor = PrimeSurface,
            title = { Text("Legendas", color = PrimeGoldBright) },
            text = {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            showSubtitleDialog = false
                        },
                    ) {
                        RadioButton(selected = tracks.none { it.selected }, onClick = null)
                        Text("Desativadas", color = PrimeTextPrimary)
                    }
                    tracks.forEach { opt ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.trackIndex))
                                    .build()
                                showSubtitleDialog = false
                            },
                        ) {
                            RadioButton(selected = opt.selected, onClick = null)
                            Text(opt.label, color = PrimeTextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSubtitleDialog = false }) { Text("Fechar", color = PrimeGoldBright) }
            },
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hrs > 0L) "%02d:%02d:%02d".format(hrs, mins, secs) else "%02d:%02d".format(mins, secs)
}
