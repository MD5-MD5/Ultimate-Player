package com.anand.ultimateplayer

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale

data class MediaItem(
    val id: Long,
    val title: String,
    val uri: Uri,
    val durationMs: Long,
    val sizeBytes: Long,
    val folder: String,
    val artistOrExt: String,
    val isVideo: Boolean
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            UltimatePlayerApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UltimatePlayerApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ultimate_player_prefs", Context.MODE_PRIVATE) }

    val permissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasPermission by remember {
        mutableStateOf(
            permissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermission = result.values.all { it }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(permissions)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf("All") }
    var showUrlDialog by remember { mutableStateOf(false) }
    var streamUrlInput by remember { mutableStateOf("") }
    var refreshTrigger by remember { mutableIntStateOf(0) }

   val videoList by produceState<List<MediaItem>>(initialValue = emptyList(), hasPermission, refreshTrigger) {
        value = if (hasPermission) loadMedia(context, isVideo = true) else emptyList()
    }
    val audioList by produceState<List<MediaItem>>(initialValue = emptyList(), hasPermission, refreshTrigger) {
        value = if (hasPermission) loadMedia(context, isVideo = false) else emptyList()
    }

    val activeList = if (selectedTab == 0) videoList else audioList
    val folders = remember(activeList) {
        listOf("All") + activeList.map { it.folder }.distinct().sorted()
    }

    LaunchedEffect(selectedTab) {
        selectedFolder = "All"
    }

    val filteredList = remember(activeList, searchQuery, selectedFolder) {
        activeList.filter { item ->
            val matchesFolder = selectedFolder == "All" || item.folder == selectedFolder
            val matchesQuery = searchQuery.isBlank() ||
                    item.title.contains(searchQuery, ignoreCase = true) ||
                    item.artistOrExt.contains(searchQuery, ignoreCase = true)
            matchesFolder && matchesQuery
        }
    }

    val darkColors = darkColorScheme(
        primary = Color(0xFF00F5D4),
        onPrimary = Color(0xFF00201C),
        secondary = Color(0xFFFFBE0B),
        background = Color(0xFF07090E),
        surface = Color(0xFF101522),
        onBackground = Color(0xFFF1F5F9),
        onSurface = Color(0xFFF1F5F9)
    )

    MaterialTheme(colorScheme = darkColors) {
        Scaffold(
            containerColor = darkColors.background,
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(darkColors.background)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF172038)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF00F5D4),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Ultimate Player",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                "${videoList.size} Videos • ${audioList.size} Tracks",
                                fontSize = 12.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        IconButton(onClick = { showUrlDialog = true }) {
                            Icon(Icons.Rounded.Language, contentDescription = "Stream URL", tint = Color(0xFF00F5D4))
                        }
                        IconButton(onClick = { refreshTrigger++ }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Rescan", tint = Color(0xFF94A3B8))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search movies, episodes, songs, formats...", fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (folders.size > 1) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(folders) { folder ->
                                FilterChip(
                                    selected = selectedFolder == folder,
                                    onClick = { selectedFolder = folder },
                                    label = { Text(folder, maxLines = 1) }
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF0D111A)) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Movie, contentDescription = "Videos") },
                        label = { Text("Videos (${videoList.size})") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.MusicNote, contentDescription = "Music") },
                        label = { Text("Music (${audioList.size})") }
                    )
                }
            },
            floatingActionButton = {
                if (selectedTab == 1 && filteredList.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            val shuffled = filteredList.shuffled()
                            launchPlayer(
                                context = context,
                                items = shuffled,
                                startIndex = 0,
                                audioOnly = true
                            )
                        },
                        containerColor = Color(0xFF00F5D4),
                        contentColor = Color(0xFF00201C)
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle All", fontWeight = FontWeight.Bold)
                    }
                }
            }
        ) { paddingValues ->
            if (!hasPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Storage Permission Needed",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Grant media access so Ultimate Player can scan your MKV, MP4, FLAC, MP3, and other local files.",
                            color = Color(0xFF94A3B8)
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { launcher.launch(permissions) }) {
                            Text("Grant Access")
                        }
                    }
                }
            } else if (filteredList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No media files found in this view.", color = Color(0xFF94A3B8))
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredList, key = { "${it.isVideo}_${it.id}" }) { item ->
                        val savedPos = prefs.getLong("pos_${item.uri}", 0L)
                        val progress = if (item.durationMs > 0 && savedPos > 2000L) {
                            (savedPos.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        MediaCard(
                            item = item,
                            progress = progress,
                            onClick = {
                                val index = filteredList.indexOf(item).coerceAtLeast(0)
                                launchPlayer(
                                    context = context,
                                    items = filteredList,
                                    startIndex = index,
                                    audioOnly = !item.isVideo
                                )
                            }
                        )
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }

        if (showUrlDialog) {
            AlertDialog(
                onDismissRequest = { showUrlDialog = false },
                title = { Text("Stream Network URL") },
                text = {
                    Column {
                        Text(
                            "Supports HTTP, HTTPS, M3U8, HLS, DASH, RTSP, and direct media links:",
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = streamUrlInput,
                            onValueChange = { streamUrlInput = it },
                            placeholder = { Text("https://example.com/stream.m3u8") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val url = streamUrlInput.trim()
                        if (url.isNotEmpty()) {
                            showUrlDialog = false
                            val intent = Intent(context, PlayerActivity::class.java).apply {
                                action = Intent.ACTION_VIEW
                                data = Uri.parse(url)
                                putExtra("TITLE", url.substringAfterLast('/').ifBlank { "Network Stream" })
                            }
                            context.startActivity(intent)
                        }
                    }) {
                        Text("Play Stream", color = Color(0xFF00F5D4))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showUrlDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun MediaCard(item: MediaItem, progress: Float, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF101522),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (item.isVideo) Color(0xFF1B263B) else Color(0xFF231942)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.isVideo) Icons.Rounded.VideoFile else Icons.Rounded.AudioFile,
                        contentDescription = null,
                        tint = if (item.isVideo) Color(0xFF00F5D4) else Color(0xFFFFBE0B),
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF1E293B)
                        ) {
                            Text(
                                text = item.artistOrExt,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF38BDF8),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${formatDuration(item.durationMs)} • ${formatSize(item.sizeBytes)} • ${item.folder}",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (progress > 0.01f) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = Color(0xFF00F5D4),
                    trackColor = Color(0xFF1E293B)
                )
            }
        }
    }
}

private fun launchPlayer(context: Context, items: List<MediaItem>, startIndex: Int, audioOnly: Boolean) {
    val uris = ArrayList(items.map { it.uri.toString() })
    val titles = ArrayList(items.map { it.title })
    val intent = Intent(context, PlayerActivity::class.java).apply {
        putStringArrayListExtra("URIS", uris)
        putStringArrayListExtra("TITLES", titles)
        putExtra("INDEX", startIndex)
        putExtra("AUDIO_ONLY", audioOnly)
    }
    context.startActivity(intent)
}

private fun loadMedia(context: Context, isVideo: Boolean): List<MediaItem> {
    val results = mutableListOf<MediaItem>()
    val collection = if (isVideo) {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    val projection = if (isVideo) {
        arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
    } else {
        arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.ARTIST
        )
    }

    val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

    context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val extraCol = if (isVideo) {
            cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        } else {
            cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        }

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val name = cursor.getString(nameCol) ?: "Unknown"
            val duration = cursor.getLong(durCol)
            val size = cursor.getLong(sizeCol)
            val extra = if (extraCol >= 0) cursor.getString(extraCol) else null
            val ext = name.substringAfterLast('.', "MEDIA").uppercase(Locale.US)

            val contentUri = ContentUris.withAppendedId(collection, id)
            results.add(
                MediaItem(
                    id = id,
                    title = name.substringBeforeLast('.'),
                    uri = contentUri,
                    durationMs = duration,
                    sizeBytes = size,
                    folder = if (isVideo) (extra ?: "Internal") else ext,
                    artistOrExt = if (isVideo) ext else (extra?.takeIf { it != "<unknown>" } ?: ext),
                    isVideo = isVideo
                )
            )
        }
    }
    return results
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.1f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}
