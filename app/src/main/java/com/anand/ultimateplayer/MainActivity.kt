package com.anand.ultimateplayer

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

data class MediaFolder(
    val name: String,
    val items: List<MediaItem>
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

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Videos, 1 = Music
    var openedFolderName by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showUrlDialog by remember { mutableStateOf(false) }
    var streamUrlInput by remember { mutableStateOf("") }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    // Back button exits search or returns from folder contents to folder list
    BackHandler(enabled = isSearching || openedFolderName != null) {
        when {
            isSearching -> {
                isSearching = false
                searchQuery = ""
            }
            openedFolderName != null -> openedFolderName = null
        }
    }

    val videoList by produceState<List<MediaItem>>(initialValue = emptyList(), hasPermission, refreshTrigger) {
        value = if (hasPermission) withContext(Dispatchers.IO) { loadMedia(context, isVideo = true) } else emptyList()
    }
    val audioList by produceState<List<MediaItem>>(initialValue = emptyList(), hasPermission, refreshTrigger) {
        value = if (hasPermission) withContext(Dispatchers.IO) { loadMedia(context, isVideo = false) } else emptyList()
    }

    val activeList = if (selectedTab == 0) videoList else audioList

    val folders = remember(activeList) {
        activeList
            .groupBy { it.folder }
            .map { (name, list) -> MediaFolder(name, list) }
            .sortedBy { it.name.lowercase(Locale.US) }
    }

    val displayedItems = remember(activeList, openedFolderName, searchQuery, isSearching) {
        when {
            isSearching && searchQuery.isNotBlank() -> activeList.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.folder.contains(searchQuery, ignoreCase = true) ||
                    it.artistOrExt.contains(searchQuery, ignoreCase = true)
            }
            openedFolderName != null -> activeList.filter { it.folder == openedFolderName }
            else -> emptyList()
        }
    }

    val mxDarkScheme = darkColorScheme(
        primary = Color(0xFF2196F3),
        onPrimary = Color.White,
        secondary = Color(0xFF64B5F6),
        background = Color(0xFF121212),
        surface = Color(0xFF1C1C1E),
        onBackground = Color(0xFFF5F5F7),
        onSurface = Color(0xFFF5F5F7)
    )

    MaterialTheme(colorScheme = mxDarkScheme) {
        Scaffold(
            containerColor = mxDarkScheme.background,
            topBar = {
                Surface(
                    color = Color(0xFF18181A),
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .height(58.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSearching) {
                            IconButton(onClick = {
                                isSearching = false
                                searchQuery = ""
                            }) {
                                Icon(Icons.Rounded.ArrowBack, contentDescription = "Close Search", tint = Color.White)
                            }
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search files...", color = Color(0xFF8E8E93)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = Color(0xFF8E8E93))
                                }
                            }
                        } else {
                            if (openedFolderName != null) {
                                IconButton(onClick = { openedFolderName = null }) {
                                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Folders", tint = Color.White)
                                }
                            } else {
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = openedFolderName ?: if (selectedTab == 0) "Folders" else "Music",
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { isSearching = true }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search", tint = Color(0xFFD1D1D6))
                            }
                            IconButton(onClick = { showUrlDialog = true }) {
                                Icon(Icons.Rounded.Language, contentDescription = "Network Stream", tint = Color(0xFFD1D1D6))
                            }
                            IconButton(onClick = { refreshTrigger++ }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = Color(0xFFD1D1D6))
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = Color(0xFF18181A),
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            openedFolderName = null
                        },
                        icon = { Icon(Icons.Rounded.Folder, contentDescription = "Videos") },
                        label = { Text("Videos") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF2196F3),
                            selectedTextColor = Color(0xFF2196F3),
                            indicatorColor = Color(0x222196F3)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            openedFolderName = null
                        },
                        icon = { Icon(Icons.Rounded.MusicNote, contentDescription = "Music") },
                        label = { Text("Music") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF2196F3),
                            selectedTextColor = Color(0xFF2196F3),
                            indicatorColor = Color(0x222196F3)
                        )
                    )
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
                        Icon(
                            Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = Color(0xFF2196F3),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Media Access Required", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Allow storage access so Ultimate Player can browse your local folders.",
                            color = Color(0xFF9E9E9E),
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { launcher.launch(permissions) }) {
                            Text("Grant Permission")
                        }
                    }
                }
            } else if (openedFolderName == null && !isSearching) {
                // MX Player Pro Style Folder List
                if (folders.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(paddingValues),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No media folders found", color = Color(0xFF8E8E93))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        items(folders, key = { it.name }) { folder ->
                            MxFolderRow(
                                folder = folder,
                                isVideoTab = selectedTab == 0,
                                onClick = { openedFolderName = folder.name }
                            )
                        }
                    }
                }
            } else {
                // Inside a Folder or Search Results (MX Player Pro Style Media List)
                if (displayedItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(paddingValues),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No matching files", color = Color(0xFF8E8E93))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        items(displayedItems, key = { "${it.isVideo}_${it.id}" }) { item ->
                            val savedPos = prefs.getLong("pos_${item.uri}", 0L)
                            val progress = if (item.durationMs > 0 && savedPos > 2000L) {
                                (savedPos.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f

                            MxMediaRow(
                                item = item,
                                progress = progress,
                                onClick = {
                                    val index = displayedItems.indexOf(item).coerceAtLeast(0)
                                    launchPlayer(
                                        context = context,
                                        items = displayedItems,
                                        startIndex = index,
                                        audioOnly = !item.isVideo
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showUrlDialog) {
            AlertDialog(
                onDismissRequest = { showUrlDialog = false },
                containerColor = Color(0xFF1E1E20),
                title = { Text("Network Stream", color = Color.White) },
                text = {
                    OutlinedTextField(
                        value = streamUrlInput,
                        onValueChange = { streamUrlInput = it },
                        placeholder = { Text("https://example.com/video.mp4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                        Text("PLAY", color = Color(0xFF2196F3), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showUrlDialog = false }) {
                        Text("CANCEL", color = Color(0xFF9E9E9E))
                    }
                }
            )
        }
    }
}

@Composable
fun MxFolderRow(folder: MediaFolder, isVideoTab: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isVideoTab) Icons.Rounded.Folder else Icons.Rounded.LibraryMusic,
            contentDescription = null,
            tint = Color(0xFF2196F3),
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val unit = if (isVideoTab) {
                if (folder.items.size == 1) "video" else "videos"
            } else {
                if (folder.items.size == 1) "track" else "tracks"
            }
            Text(
                text = "${folder.items.size} $unit",
                color = Color(0xFF8E8E93),
                fontSize = 13.sp
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color(0xFF48484A)
        )
    }
}

@Composable
fun MxMediaRow(item: MediaItem, progress: Float, onClick: () -> Unit) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(initialValue = null, item.uri) {
        if (item.isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            value = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.loadThumbnail(item.uri, Size(320, 180), null)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thumbnail Box (16:9 for Video, Square for Audio)
        Box(
            modifier = Modifier
                .width(if (item.isVideo) 116.dp else 54.dp)
                .height(if (item.isVideo) 66.dp else 54.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF242426)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = if (item.isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color(0xFF636366),
                    modifier = Modifier.size(28.dp)
                )
            }

            if (item.isVideo && item.durationMs > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = formatDuration(item.durationMs),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (progress > 0.01f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp),
                    color = Color(0xFF2196F3),
                    trackColor = Color(0x66000000)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = Color(0xFFF2F2F7),
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.artistOrExt,
                    color = Color(0xFF2196F3),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "  •  ${formatSize(item.sizeBytes)}" +
                        if (!item.isVideo && item.durationMs > 0L) "  •  ${formatDuration(item.durationMs)}" else "",
                    color = Color(0xFF8E8E93),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.BUCKET_DISPLAY_NAME
        )
    }

    val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

    context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val bucketCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        val artistCol = if (!isVideo) cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST) else -1

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val name = cursor.getString(nameCol) ?: "Unknown"
            val duration = cursor.getLong(durCol)
            val size = cursor.getLong(sizeCol)
            val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
            val artist = if (artistCol >= 0) cursor.getString(artistCol) else null
            val ext = name.substringAfterLast('.', "MEDIA").uppercase(Locale.US)

            val contentUri = ContentUris.withAppendedId(collection, id)
            results.add(
                MediaItem(
                    id = id,
                    title = name.substringBeforeLast('.'),
                    uri = contentUri,
                    durationMs = duration,
                    sizeBytes = size,
                    folder = bucket?.takeIf { it.isNotBlank() } ?: "Internal Storage",
                    artistOrExt = if (isVideo) ext else (artist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: ext),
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
