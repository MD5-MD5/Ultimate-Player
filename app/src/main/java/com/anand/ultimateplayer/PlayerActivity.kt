package com.anand.ultimateplayer

import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs

class PlayerActivity : ComponentActivity() {

    private var libVLC: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var currentPfd: ParcelFileDescriptor? = null

    private var backgroundPlayEnabled by mutableStateOf(false)
    private var isInPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val uris = intent.getStringArrayListExtra("URIS")
            ?: intent.data?.let { arrayListOf(it.toString()) }
            ?: arrayListOf()
        val titles = intent.getStringArrayListExtra("TITLES")
            ?: arrayListOf(intent.getStringExtra("TITLE") ?: "Media Stream")
        val startIndex = intent.getIntExtra("INDEX", 0)
        val startAudioOnly = intent.getBooleanExtra("AUDIO_ONLY", false)

        if (uris.isEmpty()) {
            Toast.makeText(this, "No playable media found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val options = arrayListOf(
            "--aout=opensles",
            "--audio-time-stretch",
            "--avcodec-fast",
            "--network-caching=1500",
            "--sub-autodetect-file"
        )
        libVLC = LibVLC(this, options)
        mediaPlayer = MediaPlayer(libVLC)

        try {
            equalizer = Equalizer(0, 0).apply { enabled = true }
            bassBoost = BassBoost(0, 0).apply { enabled = true }
        } catch (_: Exception) {
        }

        setContent {
            UltimatePlayerScreen(
                uris = uris,
                titles = titles,
                initialIndex = startIndex,
                initialAudioOnly = startAudioOnly,
                mediaPlayer = mediaPlayer!!,
                openMediaForUri = { uriString -> openLibVlcMedia(uriString) },
                equalizer = equalizer,
                bassBoost = bassBoost,
                isInPip = isInPipMode,
                backgroundPlay = backgroundPlayEnabled,
                onToggleBackgroundPlay = { backgroundPlayEnabled = it },
                onEnterPip = { enterPip() },
                onClose = { finish() }
            )
        }
    }

    private fun openLibVlcMedia(uriString: String): Media? {
        val vlc = libVLC ?: return null
        val uri = Uri.parse(uriString)
        return try {
            currentPfd?.close()
            currentPfd = null
            if (uri.scheme == "content") {
                val pfd = contentResolver.openFileDescriptor(uri, "r")
                currentPfd = pfd
                if (pfd != null) {
                    Media(vlc, pfd.fileDescriptor)
                } else {
                    Media(vlc, uri)
                }
            } else {
                Media(vlc, uri)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            null
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode)
        isInPipMode = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!backgroundPlayEnabled && !isInPipMode) {
            mediaPlayer?.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        equalizer?.release()
        bassBoost?.release()
        mediaPlayer?.stop()
        mediaPlayer?.detachViews()
        mediaPlayer?.release()
        libVLC?.release()
        try {
            currentPfd?.close()
        } catch (_: Exception) {
        }
    }
}

@Composable
fun UltimatePlayerScreen(
    uris: List<String>,
    titles: List<String>,
    initialIndex: Int,
    initialAudioOnly: Boolean,
    mediaPlayer: MediaPlayer,
    openMediaForUri: (String) -> Media?,
    equalizer: Equalizer?,
    bassBoost: BassBoost?,
    isInPip: Boolean,
    backgroundPlay: Boolean,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ultimate_player_prefs", Context.MODE_PRIVATE) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var surfaceAttached by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableIntStateOf(initialIndex.coerceIn(0, uris.lastIndex)) }
    var isAudioOnly by remember { mutableStateOf(initialAudioOnly) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentTime by remember { mutableLongStateOf(0L) }
    var totalDuration by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }

    var isLocked by remember { mutableStateOf(false) }
    var isKidsLock by remember { mutableStateOf(false) }
    var kidsCornersTapped by remember { mutableStateOf(setOf<Int>()) }

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var audioBoostPercent by remember { mutableIntStateOf(100) }
    var zoomScale by remember { mutableFloatStateOf(1.0f) }
    var aspectIndex by remember { mutableIntStateOf(0) }
    val aspectModes = listOf("Fit", "16:9", "4:3", "21:9", "Fill")

    var pointA by remember { mutableLongStateOf(-1L) }
    var pointB by remember { mutableLongStateOf(-1L) }
    var sleepRemainingSec by remember { mutableIntStateOf(0) }
    var gestureHudText by remember { mutableStateOf<String?>(null) }

    var showAudioSubDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }

    val currentUri = uris[currentIndex]
    val currentTitle = titles.getOrElse(currentIndex) { "Media ${currentIndex + 1}" }

    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { subUri ->
        if (subUri != null) {
            mediaPlayer.addSlave(IMedia.Slave.Type.Subtitle, subUri, true)
            Toast.makeText(context, "External subtitle loaded", Toast.LENGTH_SHORT).show()
        }
    }

    // Wait until VLCVideoLayout is attached before starting playback
    LaunchedEffect(currentIndex, surfaceAttached) {
        if (!surfaceAttached) return@LaunchedEffect
        pointA = -1L
        pointB = -1L
        val media = openMediaForUri(currentUri) ?: return@LaunchedEffect
        media.setHWDecoderEnabled(true, false)
        mediaPlayer.media = media
        media.release()
        mediaPlayer.play()
        mediaPlayer.rate = playbackSpeed
        mediaPlayer.volume = audioBoostPercent

        val savedPos = prefs.getLong("pos_$currentUri", 0L)
        if (savedPos > 3000L) {
            delay(400)
            mediaPlayer.time = savedPos
        }
        if (isAudioOnly) {
            onToggleBackgroundPlay(true)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            isPlaying = mediaPlayer.isPlaying
            currentTime = mediaPlayer.time.coerceAtLeast(0L)
            totalDuration = mediaPlayer.length.coerceAtLeast(0L)

            if (totalDuration > 5000L && currentTime > 0L) {
                prefs.edit().putLong("pos_$currentUri", currentTime).apply()
            }

            if (pointA >= 0L && pointB > pointA && currentTime >= pointB) {
                mediaPlayer.time = pointA
            }

            if (sleepRemainingSec > 0) {
                sleepRemainingSec -= 1
                if (sleepRemainingSec == 0) {
                    mediaPlayer.pause()
                    Toast.makeText(context, "Sleep timer finished", Toast.LENGTH_SHORT).show()
                }
            }
            delay(500)
        }
    }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1100)
            gestureHudText = null
        }
    }

    val accentBlue = Color(0xFF2196F3)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).also { layout ->
                    mediaPlayer.attachViews(layout, null, true, false)
                    surfaceAttached = true
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = zoomScale,
                    scaleY = zoomScale
                )
        )

        if (isAudioOnly) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF121212)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(150.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1E20)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = accentBlue,
                            modifier = Modifier.size(80.dp)
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = currentTitle,
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Background Audio • ${audioBoostPercent}% Volume",
                        color = Color(0xFF9E9E9E),
                        fontSize = 13.sp
                    )
                }
            }
        }

        if (!isLocked && !isInPip) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (abs(zoom - 1f) > 0.01f) {
                                zoomScale = (zoomScale * zoom).coerceIn(1.0f, 3.0f)
                                gestureHudText = "Zoom: ${String.format("%.1fx", zoomScale)}"
                            }
                        }
                    }
                    .pointerInput(totalDuration) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val width = size.width
                                when {
                                    offset.x < width * 0.33f -> {
                                        val target = (mediaPlayer.time - 10_000L).coerceAtLeast(0L)
                                        mediaPlayer.time = target
                                        gestureHudText = "-10s"
                                    }
                                    offset.x > width * 0.66f -> {
                                        val target = (mediaPlayer.time + 10_000L).coerceAtMost(totalDuration)
                                        mediaPlayer.time = target
                                        gestureHudText = "+10s"
                                    }
                                    else -> {
                                        if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
                                        gestureHudText = if (mediaPlayer.isPlaying) "Pause" else "Play"
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        var dragMode = 0
                        detectDragGestures(
                            onDragStart = { start ->
                                dragMode = when {
                                    start.x < size.width * 0.35f -> 1
                                    start.x > size.width * 0.65f -> 2
                                    else -> 3
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                when (dragMode) {
                                    1 -> {
                                        val activity = context as? ComponentActivity ?: return@detectDragGestures
                                        val lp = activity.window.attributes
                                        val currentB = if (lp.screenBrightness < 0f) {
                                            Settings.System.getInt(
                                                context.contentResolver,
                                                Settings.System.SCREEN_BRIGHTNESS,
                                                128
                                            ) / 255f
                                        } else lp.screenBrightness
                                        val nextB = (currentB - dragAmount.y / size.height).coerceIn(0.02f, 1.0f)
                                        lp.screenBrightness = nextB
                                        activity.window.attributes = lp
                                        gestureHudText = "Brightness: ${(nextB * 100).toInt()}%"
                                    }
                                    2 -> {
                                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        if (dragAmount.y < -12f) {
                                            if (curVol < maxVol) {
                                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, curVol + 1, 0)
                                                gestureHudText = "Volume: ${((curVol + 1) * 100) / maxVol}%"
                                            } else {
                                                audioBoostPercent = (audioBoostPercent + 5).coerceAtMost(200)
                                                mediaPlayer.volume = audioBoostPercent
                                                gestureHudText = "Boost: $audioBoostPercent%"
                                            }
                                        } else if (dragAmount.y > 12f) {
                                            if (audioBoostPercent > 100) {
                                                audioBoostPercent = (audioBoostPercent - 5).coerceAtLeast(100)
                                                mediaPlayer.volume = audioBoostPercent
                                                gestureHudText = "Boost: $audioBoostPercent%"
                                            } else if (curVol > 0) {
                                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, curVol - 1, 0)
                                                gestureHudText = "Volume: ${((curVol - 1) * 100) / maxVol}%"
                                            }
                                        }
                                    }
                                    3 -> {
                                        if (totalDuration > 0L) {
                                            val deltaMs = ((dragAmount.x / size.width) * 60_000L).toLong()
                                            val nextTime = (mediaPlayer.time + deltaMs).coerceIn(0L, totalDuration)
                                            mediaPlayer.time = nextTime
                                            gestureHudText = formatDuration(nextTime)
                                        }
                                    }
                                }
                            }
                        )
                    }
            )
        }

        if (gestureHudText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xCC18181A))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = gestureHudText!!,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isLocked && !isInPip) {
            if (!isKidsLock) {
                IconButton(
                    onClick = { isLocked = false },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA18181A))
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Unlock", tint = accentBlue)
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    val corners = listOf(
                        Alignment.TopStart to 1,
                        Alignment.TopEnd to 2,
                        Alignment.BottomStart to 3,
                        Alignment.BottomEnd to 4
                    )
                    corners.forEach { (align, id) ->
                        IconButton(
                            onClick = {
                                val updated = kidsCornersTapped + id
                                kidsCornersTapped = updated
                                if (updated.size == 4) {
                                    isKidsLock = false
                                    isLocked = false
                                    kidsCornersTapped = emptySet()
                                    Toast.makeText(context, "Kids Lock Unlocked", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .align(align)
                                .padding(20.dp)
                                .clip(CircleShape)
                                .background(
                                    if (kidsCornersTapped.contains(id)) accentBlue else Color(0x881E1E20)
                                )
                        ) {
                            Text("$id", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (controlsVisible && !isLocked && !isInPip) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xBB000000), Color.Transparent, Color(0xCC000000))
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Text(
                            text = currentTitle,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showAudioSubDialog = true }) {
                            Icon(Icons.Rounded.Subtitles, contentDescription = "Audio & Subtitles", tint = Color.White)
                        }
                        IconButton(onClick = { showEqDialog = true }) {
                            Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer", tint = Color.White)
                        }
                        IconButton(onClick = {
                            val activity = context as? ComponentActivity ?: return@IconButton
                            activity.requestedOrientation =
                                if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                }
                        }) {
                            Icon(Icons.Rounded.ScreenRotation, contentDescription = "Rotate", tint = Color.White)
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = {
                                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                    val next = speeds[(speeds.indexOf(playbackSpeed) + 1) % speeds.size]
                                    playbackSpeed = next
                                    mediaPlayer.rate = next
                                },
                                label = { Text("${playbackSpeed}x", color = Color.White) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    isAudioOnly = !isAudioOnly
                                    if (isAudioOnly) onToggleBackgroundPlay(true)
                                },
                                label = { Text(if (isAudioOnly) "Video" else "Audio Only", color = Color.White) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    val next = !backgroundPlay
                                    onToggleBackgroundPlay(next)
                                    Toast.makeText(
                                        context,
                                        if (next) "Background play ON" else "Background play OFF",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                label = { Text(if (backgroundPlay) "BG: ON" else "BG: OFF", color = Color.White) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    when {
                                        pointA < 0L -> {
                                            pointA = currentTime
                                            Toast.makeText(context, "Loop Start (A) Set", Toast.LENGTH_SHORT).show()
                                        }
                                        pointB < 0L -> {
                                            pointB = currentTime
                                            Toast.makeText(context, "Loop End (B) Set", Toast.LENGTH_SHORT).show()
                                        }
                                        else -> {
                                            pointA = -1L
                                            pointB = -1L
                                            Toast.makeText(context, "A-B Loop Cleared", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                label = {
                                    Text(
                                        when {
                                            pointA < 0L -> "A-B Loop"
                                            pointB < 0L -> "Set B"
                                            else -> "Clear A-B"
                                        },
                                        color = Color.White
                                    )
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showSleepDialog = true },
                                label = {
                                    Text(
                                        if (sleepRemainingSec > 0) "Sleep: ${sleepRemainingSec / 60}m" else "Sleep",
                                        color = Color.White
                                    )
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = onEnterPip,
                                label = { Text("PiP", color = Color.White) }
                            )
                        }
                    }
                }

                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(formatDuration(currentTime), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = if (totalDuration > 0L) currentTime.toFloat() / totalDuration.toFloat() else 0f,
                            onValueChange = { fraction ->
                                if (totalDuration > 0L) {
                                    val seekTarget = (fraction * totalDuration).toLong()
                                    currentTime = seekTarget
                                    mediaPlayer.time = seekTarget
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = accentBlue,
                                activeTrackColor = accentBlue
                            )
                        )
                        Text(formatDuration(totalDuration), color = Color.White, fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { isLocked = true; isKidsLock = false }) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = "Lock", tint = Color.White)
                        }
                        IconButton(onClick = { isLocked = true; isKidsLock = true; kidsCornersTapped = emptySet() }) {
                            Icon(Icons.Rounded.ChildCare, contentDescription = "Kids Lock", tint = Color.White)
                        }
                        IconButton(onClick = {
                            if (currentIndex > 0) currentIndex -= 1 else mediaPlayer.time = 0L
                        }) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        FilledIconButton(
                            onClick = {
                                if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
                            },
                            modifier = Modifier.size(54.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accentBlue)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        IconButton(onClick = {
                            if (currentIndex < uris.lastIndex) currentIndex += 1
                        }) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        IconButton(onClick = {
                            aspectIndex = (aspectIndex + 1) % aspectModes.size
                            val mode = aspectModes[aspectIndex]
                            mediaPlayer.aspectRatio = when (mode) {
                                "16:9" -> "16:9"
                                "4:3" -> "4:3"
                                "21:9" -> "21:9"
                                else -> null
                            }
                            zoomScale = if (mode == "Fill") 1.25f else 1.0f
                            gestureHudText = "Aspect: $mode"
                        }) {
                            Icon(Icons.Rounded.AspectRatio, contentDescription = "Aspect Ratio", tint = Color.White)
                        }
                    }
                }
            }
        }

        if (showAudioSubDialog) {
            val audioTracks = remember { mediaPlayer.audioTracks?.toList() ?: emptyList() }
            val spuTracks = remember { mediaPlayer.spuTracks?.toList() ?: emptyList() }

            AlertDialog(
                onDismissRequest = { showAudioSubDialog = false },
                containerColor = Color(0xFF1E1E20),
                title = { Text("Audio & Subtitles", color = Color.White) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Audio Tracks:", fontWeight = FontWeight.Bold, color = accentBlue)
                        if (audioTracks.isEmpty()) {
                            Text("Default Audio Stream", fontSize = 13.sp, color = Color(0xFFD1D1D6))
                        } else {
                            audioTracks.forEach { track ->
                                TextButton(onClick = {
                                    mediaPlayer.audioTrack = track.id
                                    showAudioSubDialog = false
                                }) {
                                    Text(track.name, color = Color.White)
                                }
                            }
                        }
                        HorizontalDivider(color = Color(0xFF333336))
                        Text("Subtitles:", fontWeight = FontWeight.Bold, color = accentBlue)
                        spuTracks.forEach { track ->
                            TextButton(onClick = {
                                mediaPlayer.spuTrack = track.id
                                showAudioSubDialog = false
                            }) {
                                Text(track.name, color = Color.White)
                            }
                        }
                        Button(
                            onClick = { subtitlePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load External Subtitle (.srt / .ass)")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAudioSubDialog = false }) { Text("Close", color = accentBlue) }
                }
            )
        }

        if (showEqDialog) {
            AlertDialog(
                onDismissRequest = { showEqDialog = false },
                containerColor = Color(0xFF1E1E20),
                title = { Text("5-Band Equalizer", color = Color.White) },
                text = {
                    if (equalizer == null) {
                        Text("Hardware equalizer unavailable for this stream.", color = Color(0xFFD1D1D6))
                    } else {
                        val bands = equalizer.numberOfBands.toInt().coerceAtMost(5)
                        val minLevel = equalizer.bandLevelRange[0].toFloat()
                        val maxLevel = equalizer.bandLevelRange[1].toFloat()
                        Column {
                            for (i in 0 until bands) {
                                val band = i.toShort()
                                val freqHz = equalizer.getCenterFreq(band) / 1000
                                var level by remember { mutableFloatStateOf(equalizer.getBandLevel(band).toFloat()) }
                                Text("${freqHz} Hz", fontSize = 12.sp, color = Color(0xFFD1D1D6))
                                Slider(
                                    value = level,
                                    valueRange = minLevel..maxLevel,
                                    onValueChange = {
                                        level = it
                                        equalizer.setBandLevel(band, it.toInt().toShort())
                                    }
                                )
                            }
                            if (bassBoost != null) {
                                var bass by remember { mutableFloatStateOf(bassBoost.roundedStrength.toFloat()) }
                                Text("Bass Boost", fontSize = 12.sp, color = accentBlue)
                                Slider(
                                    value = bass,
                                    valueRange = 0f..1000f,
                                    onValueChange = {
                                        bass = it
                                        bassBoost.setStrength(it.toInt().toShort())
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showEqDialog = false }) { Text("Done", color = accentBlue) }
                }
            )
        }

        if (showSleepDialog) {
            AlertDialog(
                onDismissRequest = { showSleepDialog = false },
                containerColor = Color(0xFF1E1E20),
                title = { Text("Sleep Timer", color = Color.White) },
                text = {
                    Column {
                        listOf(0 to "Off", 15 to "15 Minutes", 30 to "30 Minutes", 60 to "60 Minutes").forEach { (mins, label) ->
                            TextButton(
                                onClick = {
                                    sleepRemainingSec = mins * 60
                                    showSleepDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(label, color = Color.White)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSleepDialog = false }) { Text("Close", color = accentBlue) }
                }
            )
        }
    }
}
