
package com.diriabas.puremusicplayer

import android.Manifest
import android.content.ContentUris
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin


/**
 * Glassmorphism panel treatment. This draws translucent layered gradients and
 * a two-tone hairline highlight; it deliberately does not pretend to be a
 * backdrop blur (Compose Modifier.blur only blurs the element itself).
 */
private fun glassPanelModifier(
    color: Color,
    radius: Dp,
    enabled: Boolean
): Modifier {
    val shape = RoundedCornerShape(radius)
    return if (enabled) {
        Modifier
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        color.copy(alpha = 0.84f),
                        Color(0xFFD6B878).copy(alpha = 0.13f)
                    )
                ),
                shape = shape
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.48f),
                        Color(0xFFD6B878).copy(alpha = 0.42f),
                        Color.White.copy(alpha = 0.10f)
                    )
                ),
                shape = shape
            )
    } else {
        Modifier.background(color, shape)
    }
}

private data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri,
    val albumId: Long,
    val album: String,
    val dateAdded: Long,
    val durationMs: Long,
    val folderPath: String
)

// Стартовая палитра — сразу стеклянная, без светлого кадра при запуске.
private val Accent = Color(0xFFD6B878)
private val Background = Color(0xFF101316)
private val Panel = Color(0xB8262B30)
private val PanelRaised = Color(0xD13A4148)
private val MutedText = Color(0xFFBDB7AA)
private val TextPrimary = Color(0xFFF5F1E8)

private data class NavigationSnapshot(
    val tab: Int,
    val libraryMode: String,
    val selectedPlaylist: String?,
    val selectedAlbumId: Long?,
    val selectedArtist: String?
)

private data class PlayerTheme(
    val name: String,
    val background: Color,
    val panel: Color,
    val panelRaised: Color,
    val mutedText: Color,
    val textPrimary: Color
)

private val playerThemes = listOf(
    // Стеклянная остаётся первой.
    PlayerTheme("Стеклянная", Color(0xFF101316), Color(0xB8262B30), Color(0xD13A4148), Color(0xFFBDB7AA), Color(0xFFF5F1E8)),

    // Тёмные темы с неизменной шампань-позолотой
    PlayerTheme("Совсем тёмная", Color(0xFF090A0C), Color(0xFF202327), Color(0xFF30343A), Color(0xFFB5B0A5), Color(0xFFF4F0E7)),
    PlayerTheme("Тёмно-серая", Color(0xFF25282C), Color(0xFF3B4047), Color(0xFF4B5159), Color(0xFFBFC4CA), Color(0xFFF1F3F5)),
    PlayerTheme("Тёмно-синяя", Color(0xFF0B1424), Color(0xFF1B2D47), Color(0xFF2A405D), Color(0xFFA9B9CF), Color(0xFFEAF1FA)),
    PlayerTheme("Тёмно-бирюзовая", Color(0xFF09201F), Color(0xFF1A3B39), Color(0xFF28534F), Color(0xFFA6C3BD), Color(0xFFE6F4EF)),
    // Новогодняя: глубокий хвойный сине-зелёный фон, ледяные стеклянные панели.
    PlayerTheme("Новогодняя", Color(0xFF061C2D), Color(0xD0184960), Color(0xE02A7180), Color(0xFFB9E6F4), Color(0xFFF5FCFF)),
    PlayerTheme("Серая", Color(0xFF777B80), Color(0xFF969BA1), Color(0xFFA7ACB2), Color(0xFFF0F1F2), Color(0xFFFFFFFF)),

)


private data class EqualizerPreset(
    val name: String,
    val levels: List<Int>,
    // Optional companion controls are applied together with the EQ curve.
    val bass: Int? = null,
    val virtualizer: Int? = null
)

private val equalizerFrequencies = listOf(
    "31 Гц", "62 Гц", "125 Гц", "250 Гц", "500 Гц",
    "1 кГц", "2 кГц", "4 кГц", "8 кГц", "16 кГц"
)

private val equalizerPresets = listOf(
    // Sony-inspired balanced curve: controlled low end, clear presence and gentle air.
    // These are conservative software-EQ settings, not Sony's proprietary DSP.
    EqualizerPreset("Sony-style Hi-Fi", listOf(1, 2, 2, 1, 0, 0, 1, 2, 2, 1), bass = 18, virtualizer = 18),
    EqualizerPreset("Стандарт", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    EqualizerPreset("Бас", listOf(6, 5, 3, 1, 0, 0, 0, 0, 0, 0)),
    EqualizerPreset("Бас+", listOf(8, 7, 5, 3, 1, 0, -1, -1, 0, 0)),
    EqualizerPreset("Поп", listOf(-1, 1, 3, 4, 2, 0, -1, -1, 1, 2)),
    EqualizerPreset("Рок", listOf(5, 4, 3, 1, -1, 1, 3, 4, 5, 5)),
    EqualizerPreset("Классика", listOf(4, 3, 2, 1, -1, -1, 0, 2, 3, 4))
)

@Composable
private fun ChristmasAnimationOverlay(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "christmas_overlay")
    val snowProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "snow_fall"
    )
    val twinkle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lights_twinkle"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bulbColors = listOf(
            Color(0xFFFFFFFF), Color(0xFF8FE8FF), Color(0xFF56E39A),
            Color(0xFFFFD66E), Color(0xFFB8F4FF), Color(0xFF70D7FF)
        )
        val strand = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, 17.dp.toPx())
            for (i in 0..24) {
                val x = w * i / 24f
                val y = 18.dp.toPx() + sin(i * 0.48f) * 7.dp.toPx() + (i % 2) * 2.dp.toPx()
                lineTo(x, y)
            }
        }
        drawPath(strand, Color(0xFFB8D8C9).copy(alpha = 0.72f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))

        // Bright, softly glowing multicolour bulbs along the upper edge.
        for (i in 0..17) {
            val x = w * (i + 0.5f) / 18f
            val y = 20.dp.toPx() + sin(i * 0.82f) * 6.dp.toPx()
            val color = bulbColors[i % bulbColors.size]
            val pulse = 0.68f + 0.32f * (0.5f + 0.5f * sin(twinkle * 6.283f + i * 1.7f))
            drawCircle(color.copy(alpha = 0.18f * pulse), 12.dp.toPx(), Offset(x, y))
            drawCircle(color.copy(alpha = 0.32f * pulse), 7.dp.toPx(), Offset(x, y))
            drawCircle(color.copy(alpha = pulse), 3.4.dp.toPx(), Offset(x, y))
            drawCircle(Color.White.copy(alpha = 0.85f * pulse), 1.15.dp.toPx(), Offset(x - 1.dp.toPx(), y - 1.dp.toPx()))
        }

        // Falling white snowflakes; positions are deterministic so they drift smoothly.
        val flakes = listOf(
            0.04f to 0.08f, 0.13f to 0.31f, 0.22f to 0.62f, 0.31f to 0.16f,
            0.40f to 0.48f, 0.49f to 0.78f, 0.58f to 0.24f, 0.67f to 0.56f,
            0.76f to 0.10f, 0.85f to 0.40f, 0.94f to 0.72f, 0.09f to 0.88f,
            0.28f to 0.92f, 0.55f to 0.92f, 0.73f to 0.86f, 0.90f to 0.94f,
            0.17f to 0.52f, 0.36f to 0.72f, 0.63f to 0.40f, 0.82f to 0.64f,
            0.02f to 0.44f, 0.97f to 0.22f, 0.45f to 0.05f, 0.69f to 0.04f
        )
        flakes.forEachIndexed { index, point ->
            val drift = ((point.second + snowProgress * (0.72f + (index % 4) * 0.11f)) % 1f)
            val x = w * point.first + sin(snowProgress * 6.283f + index * 2.1f) * 8.dp.toPx()
            val y = h * drift
            val radius = (1.7f + (index % 3) * 0.65f).dp.toPx()
            val alpha = 0.58f + 0.34f * (0.5f + 0.5f * sin(twinkle * 6.283f + index))
            val snow = Color.White.copy(alpha = alpha)
            drawCircle(snow.copy(alpha = alpha * 0.20f), radius * 2.5f, Offset(x, y))
            drawCircle(snow, radius, Offset(x, y))
            if (index % 3 == 0) {
                val arm = radius * 2.7f
                drawLine(snow, Offset(x - arm, y), Offset(x + arm, y), strokeWidth = 1.dp.toPx())
                drawLine(snow, Offset(x, y - arm), Offset(x, y + arm), strokeWidth = 1.dp.toPx())
                drawLine(snow.copy(alpha = alpha * 0.8f), Offset(x - arm * 0.72f, y - arm * 0.72f), Offset(x + arm * 0.72f, y + arm * 0.72f), strokeWidth = 0.8.dp.toPx())
                drawLine(snow.copy(alpha = alpha * 0.8f), Offset(x - arm * 0.72f, y + arm * 0.72f), Offset(x + arm * 0.72f, y - arm * 0.72f), strokeWidth = 0.8.dp.toPx())
            }
        }

        // Tiny icy and champagne sparkles that gently brighten and fade.
        for (i in 0 until 16) {
            val x = w * ((i * 0.618f + 0.07f) % 1f)
            val y = h * ((i * 0.371f + 0.19f) % 1f)
            val pulse = 0.18f + 0.72f * (0.5f + 0.5f * sin(twinkle * 6.283f + i * 1.9f))
            val color = if (i % 5 == 0) Color(0xFFFFD98A) else Color(0xFFDDF8FF)
            val r = (1.2f + (i % 2) * 0.7f).dp.toPx()
            drawCircle(color.copy(alpha = pulse * 0.8f), r, Offset(x, y))
            if (i % 2 == 0) {
                drawLine(color.copy(alpha = pulse * 0.55f), Offset(x - r * 2.4f, y), Offset(x + r * 2.4f, y), strokeWidth = 0.8.dp.toPx())
                drawLine(color.copy(alpha = pulse * 0.55f), Offset(x, y - r * 2.4f), Offset(x, y + r * 2.4f), strokeWidth = 0.8.dp.toPx())
            }
        }
    }
}

class MainActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controllerState = mutableStateOf<MediaController?>(null)
    private val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private val requestPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestNotificationPermission.launch(
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                } else {
                    recreate()
                }
            }
        }

    private val requestNotificationPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) {
            // Reload the UI and music library after the permission flow.
            // Notifications are optional; the audio library must load either way.
            if (ContextCompat.checkSelfPermission(this, permission) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                recreate()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        installCrashLogger()

        val sessionToken = SessionToken(
            this,
            ComponentName(this, PlaybackService::class.java)
        )

        val future = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture = future

        future.addListener({
            try {
                controllerState.value = future.get()
            } catch (error: Exception) {
                controllerState.value = null
            }
        }, ContextCompat.getMainExecutor(this))

        if (ContextCompat.checkSelfPermission(this, permission) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermission.launch(permission)
        } else if (
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }

        setContent {
            MainContent()
        }
    }


    @Composable
    private fun MainContent() {
            val exoPlayer = controllerState.value
            val screenConfiguration = LocalConfiguration.current
            val screenWidthDp = screenConfiguration.screenWidthDp
            val screenHeightDp = screenConfiguration.screenHeightDp
            val isLandscapeLayout = screenWidthDp > screenHeightDp
            // A few phones report a large smallestScreenWidthDp in landscape/windowed mode.
            // Require a genuinely large overall window as well, so phones keep the compact layout.
            val isTabletWidth = screenConfiguration.smallestScreenWidthDp >= 600 &&
                maxOf(screenWidthDp, screenHeightDp) >= 900

            if (exoPlayer == null) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Accent,
                        background = Background,
                        surface = Panel
                    )
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Background
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Подключение аудиоплеера…",
                                color = TextPrimary
                            )
                        }
                    }
                }
            } else {
                var tracks by remember { mutableStateOf(loadTracks()) }
                var currentIndex by remember { mutableIntStateOf(-1) }
                var playbackQueue by remember { mutableStateOf(tracks) }
                var playing by remember { mutableStateOf(false) }
                var shuffleEnabled by remember { mutableStateOf(exoPlayer.shuffleModeEnabled) }
                var repeatMode by remember { mutableIntStateOf(exoPlayer.repeatMode) }
                var position by remember { mutableFloatStateOf(0f) }
                var duration by remember { mutableLongStateOf(0L) }
                var playlists by remember { mutableStateOf(loadPlaylists()) }
                var selectedPlaylist by remember { mutableStateOf<String?>(null) }
                val playerPreferences = remember {
                    getSharedPreferences("pure_music_player", MODE_PRIVATE)
                }
                var selectedThemeName by remember {
                    mutableStateOf(
                        playerPreferences.getString("player_theme", "Стеклянная")
                            ?.takeIf { savedName -> playerThemes.any { it.name == savedName } }
                            ?: "Стеклянная"
                    )
                }
                val currentTheme = playerThemes.firstOrNull { it.name == selectedThemeName } ?: playerThemes.first()
                // Selected song rows use a slightly darker, theme-matched surface
                // instead of the previous bright cream stripe.
                val selectedTrackSurface = androidx.compose.ui.graphics.lerp(
                    currentTheme.panelRaised,
                    currentTheme.background,
                    0.10f
                )
                val isGlassTheme = currentTheme.name == "Стеклянная"
                val Accent = Color(0xFFD6B878)
                val Background = currentTheme.background
                val Panel = currentTheme.panel
                val PanelRaised = currentTheme.panelRaised
                val MutedText = currentTheme.mutedText
                val TextPrimary = currentTheme.textPrimary

                var libraryMode by remember {
                    mutableStateOf(playerPreferences.getString("library_mode", "Композиции") ?: "Композиции")
                }
                var libraryTileSize by remember {
                    mutableIntStateOf(playerPreferences.getInt("library_tile_columns", 3).let { if (it == 2) 2 else 3 })
                }
                var selectedTab by remember {
                    mutableIntStateOf(playerPreferences.getInt("selected_tab", 0).coerceIn(0, 4))
                }

                LaunchedEffect(libraryMode) {
                    playerPreferences.edit().putString("library_mode", libraryMode).apply()
                }
                LaunchedEffect(selectedTab) {
                    // Tab 2 used to be Playlists; playlists now live inside Music.
                    if (selectedTab == 2) selectedTab = 1
                    else playerPreferences.edit().putInt("selected_tab", selectedTab).apply()
                }

                var createPlaylistDialogOpen by remember { mutableStateOf(false) }
                var playlistNameInput by remember { mutableStateOf("") }
                var selectedAlbumId by remember { mutableStateOf<Long?>(null) }
                var selectedArtist by remember { mutableStateOf<String?>(null) }
                var selectedFolderPath by remember { mutableStateOf<String?>(null) }

                val navigationBackStack = remember { mutableStateListOf<NavigationSnapshot>() }

                fun currentNavigationSnapshot() = NavigationSnapshot(
                    tab = selectedTab,
                    libraryMode = libraryMode,
                    selectedPlaylist = selectedPlaylist,
                    selectedAlbumId = selectedAlbumId,
                    selectedArtist = selectedArtist
                )

                fun navigateTo(
                    tab: Int = selectedTab,
                    mode: String = libraryMode,
                    playlist: String? = selectedPlaylist,
                    albumId: Long? = selectedAlbumId,
                    artist: String? = selectedArtist
                ) {
                    val current = currentNavigationSnapshot()
                    val destination = NavigationSnapshot(tab, mode, playlist, albumId, artist)
                    if (current != destination) {
                        navigationBackStack.add(current)
                        selectedTab = destination.tab
                        libraryMode = destination.libraryMode
                        selectedPlaylist = destination.selectedPlaylist
                        selectedAlbumId = destination.selectedAlbumId
                        selectedArtist = destination.selectedArtist
                    }
                }

                fun goBack() {
                    if (selectedFolderPath != null) {
                        selectedFolderPath = null
                    } else if (navigationBackStack.isNotEmpty()) {
                        val previous = navigationBackStack.removeAt(navigationBackStack.lastIndex)
                        selectedTab = previous.tab
                        libraryMode = previous.libraryMode
                        selectedPlaylist = previous.selectedPlaylist
                        selectedAlbumId = previous.selectedAlbumId
                        selectedArtist = previous.selectedArtist
                    } else if (selectedTab != 0 || selectedPlaylist != null ||
                        selectedAlbumId != null || selectedArtist != null) {
                        selectedTab = 0
                        selectedPlaylist = null
                        selectedAlbumId = null
                        selectedArtist = null
                        selectedFolderPath = null
                        libraryMode = "Композиции"
                    }
                }

                BackHandler(enabled = navigationBackStack.isNotEmpty() || selectedTab != 0 ||
                    selectedPlaylist != null || selectedAlbumId != null || selectedArtist != null || selectedFolderPath != null) {
                    goBack()
                }
                var sortMode by remember { mutableStateOf("По названию") }
                var sortMenuExpanded by remember { mutableStateOf(false) }
                var playlistMenuExpanded by remember { mutableStateOf(false) }
                var playlistMenuName by remember { mutableStateOf<String?>(null) }
                var playlistToRename by remember { mutableStateOf<String?>(null) }
                var renamePlaylistInput by remember { mutableStateOf("") }
                var playlistToDelete by remember { mutableStateOf<String?>(null) }
                var pendingTrack by remember { mutableStateOf<Track?>(null) }
                var newPlaylistName by remember { mutableStateOf("") }
                var searchQuery by remember { mutableStateOf("") }
                var favoritesOnly by remember { mutableStateOf(false) }
                var favoriteIds by remember { mutableStateOf(loadFavorites()) }
                var equalizerEnabled by remember { mutableStateOf(loadEqualizerEnabled()) }
                var equalizerLevels by remember { mutableStateOf(loadEqualizerLevels()) }
                var bassStrength by remember { mutableIntStateOf(loadEffectStrength("bass", 0)) }
                var virtualizerStrength by remember { mutableIntStateOf(loadEffectStrength("virtualizer", 0)) }
                var presetMenuExpanded by remember { mutableStateOf(false) }
                var saveProfileDialogOpen by remember { mutableStateOf(false) }
                var profileName by remember { mutableStateOf("") }
                var customProfiles by remember { mutableStateOf(loadEqualizerProfiles()) }
                var sleepTimerDialogOpen by remember { mutableStateOf(false) }
                var sleepTimerMinutes by remember { mutableIntStateOf(0) }
                var sleepTimerRemaining by remember { mutableLongStateOf(0L) }

                LaunchedEffect(sleepTimerMinutes) {
                    if (sleepTimerMinutes > 0) {
                        sleepTimerRemaining = sleepTimerMinutes * 60_000L
                        while (sleepTimerRemaining > 0L) {
                            delay(1_000L)
                            sleepTimerRemaining = (sleepTimerRemaining - 1_000L).coerceAtLeast(0L)
                        }
                        sleepTimerMinutes = 0
                        Toast.makeText(this@MainActivity, "Таймер сна: воспроизведение остановлено", Toast.LENGTH_SHORT).show()
                    } else {
                        sleepTimerRemaining = 0L
                    }
                }

                val visibleTracks = remember(
                    tracks, playlists, selectedPlaylist, sortMode,
                    searchQuery, favoritesOnly, favoriteIds,
                    selectedAlbumId, selectedArtist, selectedFolderPath
                ) {
                    val base = if (selectedPlaylist == null) tracks else {
                        // Playlist order is stored explicitly in its list of track IDs.
                        playlists[selectedPlaylist].orEmpty().mapNotNull { id ->
                            tracks.firstOrNull { it.id == id }
                        }
                    }

                    val filtered = base.filter { track ->
                        val matchesSearch = searchQuery.isBlank() ||
                            track.title.contains(searchQuery, ignoreCase = true) ||
                            track.artist.contains(searchQuery, ignoreCase = true) ||
                            track.album.contains(searchQuery, ignoreCase = true)

                        val matchesFavorites = !favoritesOnly ||
                            track.id in favoriteIds
                        val matchesAlbum = selectedAlbumId == null ||
                            track.albumId == selectedAlbumId
                        val matchesArtist = selectedArtist == null ||
                            track.artist == selectedArtist
                        val matchesFolder = selectedFolderPath == null || track.folderPath == selectedFolderPath

                        matchesSearch && matchesFavorites && matchesAlbum && matchesArtist && matchesFolder
                    }

                    if (selectedPlaylist != null) {
                        // Manual playlist order takes precedence over library sorting.
                        filtered
                    } else {
                        when (sortMode) {
                            "По исполнителю" -> filtered.sortedWith(
                                compareBy<Track> { it.artist.lowercase() }
                                    .thenBy { it.title.lowercase() }
                            )
                            "Сначала новые" -> filtered.sortedWith(
                                compareByDescending<Track> { it.dateAdded }
                                    .thenBy { it.title.lowercase() }
                            )
                            "Сначала старые" -> filtered.sortedWith(
                                compareBy<Track> { it.dateAdded }
                                    .thenBy { it.title.lowercase() }
                            )
                            "По длительности ↑" -> filtered.sortedWith(
                                compareBy<Track> { it.durationMs }
                                    .thenBy { it.title.lowercase() }
                            )
                            "По длительности ↓" -> filtered.sortedWith(
                                compareByDescending<Track> { it.durationMs }
                                    .thenBy { it.title.lowercase() }
                            )
                            else -> filtered.sortedBy { it.title.lowercase() }
                        }
                    }
                }

                val dragThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
                val movePlaylistTrack: (Long, Int) -> Unit = { trackId, direction ->
                    val playlistName = selectedPlaylist
                    if (playlistName != null) {
                        val orderedIds = playlists[playlistName].orEmpty().toMutableList()
                        val fromIndex = orderedIds.indexOf(trackId)
                        val toIndex = fromIndex + direction
                        if (fromIndex >= 0 && toIndex in orderedIds.indices) {
                            val movedId = orderedIds.removeAt(fromIndex)
                            orderedIds.add(toIndex, movedId)
                            val updated = playlists.toMutableMap()
                            updated[playlistName] = orderedIds
                            playlists = updated
                            savePlaylists(updated)
                        }
                    }
                }

                val currentTrack = tracks.getOrNull(currentIndex)

                // Restore the exact queue saved by the player/service. Never replace a
                // previously saved folder queue with the whole library just because one
                // or more MediaStore IDs are temporarily unavailable.
                LaunchedEffect(exoPlayer, tracks) {
                    if (tracks.isNotEmpty()) {
                        if (exoPlayer.mediaItemCount > 0) {
                            val liveQueue = (0 until exoPlayer.mediaItemCount).mapNotNull { index ->
                                val id = exoPlayer.getMediaItemAt(index).mediaId.toLongOrNull()
                                id?.let { savedId -> tracks.firstOrNull { it.id == savedId } }
                            }
                            if (liveQueue.isNotEmpty()) playbackQueue = liveQueue
                        } else {
                            val savedIds = playerPreferences.getString("last_queue_ids", null)
                                ?.split(",")?.mapNotNull { it.toLongOrNull() }.orEmpty()
                            val restoredQueue = savedIds.mapNotNull { id ->
                                tracks.firstOrNull { it.id == id }
                            }
                            // Use the full library only on a genuinely fresh install/session,
                            // not when a previously saved queue failed to resolve.
                            val queueToRestore = if (savedIds.isEmpty()) tracks else restoredQueue

                            if (queueToRestore.isNotEmpty()) {
                                val savedTrackId = playerPreferences.getLong("last_track_id", -1L)
                                val restoredIndex = queueToRestore.indexOfFirst { it.id == savedTrackId }
                                    .takeIf { it >= 0 } ?: playerPreferences.getInt("last_queue_index", 0)
                                        .coerceIn(0, queueToRestore.lastIndex)
                                val savedPosition = playerPreferences.getLong("last_position_ms", 0L)
                                    .coerceAtLeast(0L)
                                val shouldResume = playerPreferences.getBoolean("was_playing", false)
                                val mediaItems = queueToRestore.map { track ->
                                    val metadata = MediaMetadata.Builder()
                                        .setTitle(track.title)
                                        .setArtist(track.artist)
                                        .setArtworkUri(Uri.parse(
                                            "content://media/external/audio/albumart/${track.albumId}"
                                        ))
                                        .build()
                                    MediaItem.Builder()
                                        .setMediaId(track.id.toString())
                                        .setUri(track.uri)
                                        .setMediaMetadata(metadata)
                                        .build()
                                }
                                playbackQueue = queueToRestore
                                exoPlayer.setMediaItems(mediaItems, restoredIndex, savedPosition)
                                exoPlayer.prepare()
                                currentIndex = tracks.indexOfFirst { it.id == queueToRestore[restoredIndex].id }
                                if (shouldResume) exoPlayer.play()
                                playing = shouldResume
                            }
                        }
                    }
                }

                fun playAt(track: Track, queue: List<Track> = tracks) {
                    val queueIndex = queue.indexOfFirst { it.id == track.id }
                    if (queueIndex < 0) return

                    playbackQueue = queue
                    currentIndex = tracks.indexOfFirst { it.id == track.id }
                    playerPreferences.edit()
                        .putString("last_queue_ids", queue.joinToString(",") { it.id.toString() })
                        .putInt("last_queue_index", queueIndex)
                        .putLong("last_track_id", track.id)
                        .putLong("last_position_ms", 0L)
                        .putBoolean("was_playing", true)
                        .apply()

                    val mediaItems = queue.map { queueTrack ->
                        val metadata = MediaMetadata.Builder()
                            .setTitle(queueTrack.title)
                            .setArtist(queueTrack.artist)
                            .setArtworkUri(
                                Uri.parse(
                                    "content://media/external/audio/albumart/${queueTrack.albumId}"
                                )
                            )
                            .build()

                        MediaItem.Builder()
                            .setMediaId(queueTrack.id.toString())
                            .setUri(queueTrack.uri)
                            .setMediaMetadata(metadata)
                            .build()
                    }

                    exoPlayer.setMediaItems(mediaItems, queueIndex, 0L)
                    exoPlayer.prepare()
                    exoPlayer.play()
                    playing = true
                }

                // Persist the actual ExoPlayer timeline, not a potentially stale UI list.
                // This keeps folder order intact across process restarts.
                LaunchedEffect(exoPlayer, tracks) {
                    while (true) {
                        val serviceIndex = exoPlayer.currentMediaItemIndex
                        val queueIds = (0 until exoPlayer.mediaItemCount).mapNotNull { index ->
                            exoPlayer.getMediaItemAt(index).mediaId.toLongOrNull()
                        }
                        val activeQueue = queueIds.mapNotNull { id ->
                            tracks.firstOrNull { it.id == id }
                        }
                        if (activeQueue.isNotEmpty() &&
                            playbackQueue.map { it.id } != activeQueue.map { it.id }) {
                            playbackQueue = activeQueue
                        }
                        val activeTrackId = exoPlayer.currentMediaItem?.mediaId?.toLongOrNull()
                        val activeTrack = activeTrackId?.let { id -> tracks.firstOrNull { it.id == id } }
                        if (activeTrack != null) {
                            currentIndex = tracks.indexOfFirst { it.id == activeTrack.id }
                        }

                        playing = exoPlayer.isPlaying
                        if (queueIds.isNotEmpty() && serviceIndex in queueIds.indices && activeTrack != null) {
                            playerPreferences.edit()
                                .putString("last_queue_ids", queueIds.joinToString(","))
                                .putInt("last_queue_index", serviceIndex)
                                .putLong("last_track_id", activeTrack.id)
                                .putLong("last_position_ms", exoPlayer.currentPosition.coerceAtLeast(0L))
                                .putBoolean("was_playing", exoPlayer.isPlaying)
                                .apply()
                        }
                        shuffleEnabled = exoPlayer.shuffleModeEnabled
                        repeatMode = exoPlayer.repeatMode
                        duration = exoPlayer.duration.takeIf { it > 0 } ?: 0L

                        position = if (duration > 0L) {
                            exoPlayer.currentPosition.toFloat() / duration
                        } else {
                            0f
                        }

                        delay(500)
                    }
                }

                @OptIn(ExperimentalMaterial3Api::class)
                @Composable
                fun HomeTabContent() {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(
                                                if (isLandscapeLayout && selectedTab != 0) Modifier.verticalScroll(rememberScrollState())
                                                else Modifier
                                            )
                                            .widthIn(max = if (isTabletWidth) 980.dp else Dp.Unspecified)
                                            .padding(
                                                horizontal = if (isTabletWidth) 24.dp else 10.dp,
                                                vertical = if (isLandscapeLayout) 2.dp else 6.dp
                                            ),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (!(isLandscapeLayout && isTabletWidth)) {
                                            Text(
                                                text = if (playbackQueue.isNotEmpty()) "Сейчас играет из выбранного списка" else "Твоя музыка. Твой мир.",
                                                color = MutedText,
                                                fontSize = 13.sp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 12.dp, bottom = 8.dp)
                                            )
                                        }
                        if (isLandscapeLayout && isTabletWidth) {
                            if (currentTrack != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight()
                                        .padding(horizontal = 18.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Левая зона: крупная квадратная обложка и спектр.
                                    Column(
                                        modifier = Modifier
                                            .weight(1.02f)
                                            .fillMaxHeight(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        AlbumCover(
                                            albumId = currentTrack.albumId,
                                            modifier = Modifier
                                                .fillMaxHeight(0.86f)
                                                .aspectRatio(1f)
                                                .widthIn(max = 440.dp),
                                            themeSurface = Panel,
                                            isGlassTheme = isGlassTheme
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        PremiumSpectrum(isPlaying = playing)
                                    }

                                    // Правая зона: название, прогресс и управление.
                                    Column(
                                        modifier = Modifier
                                            .weight(0.98f)
                                            .fillMaxHeight()
                                            .padding(vertical = 8.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = if (playbackQueue.isNotEmpty()) "Сейчас играет из выбранного списка" else "Твоя музыка. Твой мир.",
                                            color = MutedText,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 12.dp)
                                        )

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 18.dp, isGlassTheme))
                                                .border(
                                                    width = 1.dp,
                                                    color = Accent.copy(alpha = if (isGlassTheme) 0.34f else 0.12f),
                                                    shape = RoundedCornerShape(18.dp)
                                                )
                                                .padding(horizontal = 13.dp, vertical = 9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = currentTrack.title,
                                                color = TextPrimary,
                                                fontSize = 21.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 0.15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(5.dp))
                                            Box(
                                                modifier = Modifier
                                                    .width(28.dp)
                                                    .height(2.dp)
                                                    .background(Accent.copy(alpha = 0.8f), RoundedCornerShape(2.dp))
                                            )
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                text = currentTrack.artist,
                                                color = if (isGlassTheme) Color(0xFFD6C7A5) else MutedText,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.35.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(Modifier.height(14.dp))

                                        val seekInteraction = remember { MutableInteractionSource() }
                                        val seekColors = SliderDefaults.colors(
                                            thumbColor = Accent,
                                            activeTrackColor = Accent,
                                            inactiveTrackColor = MutedText.copy(alpha = 0.30f)
                                        )
                                        Slider(
                                            value = position.coerceIn(0f, 1f),
                                            onValueChange = { position = it },
                                            onValueChangeFinished = {
                                                if (duration > 0L) {
                                                    exoPlayer.seekTo((position * duration).toLong())
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(20.dp),
                                            thumb = {
                                                SliderDefaults.Thumb(
                                                    interactionSource = seekInteraction,
                                                    colors = seekColors,
                                                    enabled = true,
                                                    thumbSize = DpSize(10.dp, 10.dp)
                                                )
                                            },
                                            interactionSource = seekInteraction,
                                            colors = seekColors
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = time(exoPlayer.currentPosition),
                                                color = Accent.copy(alpha = 0.92f),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = time(duration),
                                                color = MutedText.copy(alpha = 0.88f),
                                                fontSize = 11.sp
                                            )
                                        }

                                        Spacer(Modifier.height(18.dp))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 22.dp, isGlassTheme))
                                                .border(
                                                    width = 1.dp,
                                                    color = Accent.copy(alpha = 0.28f),
                                                    shape = RoundedCornerShape(22.dp)
                                                )
                                                .padding(horizontal = 5.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.spacedBy(15.dp, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                text = "⤨",
                                                color = if (shuffleEnabled) Accent else MutedText,
                                                fontSize = 23.sp,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    exoPlayer.shuffleModeEnabled = !exoPlayer.shuffleModeEnabled
                                                    shuffleEnabled = exoPlayer.shuffleModeEnabled
                                                }
                                            )
                                            Text(
                                                text = "◀",
                                                color = Color(0xFFE5C982),
                                                fontSize = 23.sp,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { exoPlayer.seekToPreviousMediaItem() }
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(50.dp)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                                        playing = exoPlayer.isPlaying
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Canvas(modifier = Modifier.fillMaxSize()) {
                                                    val cx = size.width / 2f
                                                    val cy = size.height / 2f
                                                    if (playing) {
                                                        val barWidth = 5.dp.toPx()
                                                        val barHeight = 18.dp.toPx()
                                                        val gap = 5.dp.toPx()
                                                        drawRoundRect(
                                                            color = Accent,
                                                            topLeft = Offset(cx - gap / 2f - barWidth, cy - barHeight / 2f),
                                                            size = Size(barWidth, barHeight),
                                                            cornerRadius = CornerRadius(1.5.dp.toPx())
                                                        )
                                                        drawRoundRect(
                                                            color = Accent,
                                                            topLeft = Offset(cx + gap / 2f, cy - barHeight / 2f),
                                                            size = Size(barWidth, barHeight),
                                                            cornerRadius = CornerRadius(1.5.dp.toPx())
                                                        )
                                                    } else {
                                                        val halfHeight = 11.dp.toPx()
                                                        val left = 9.dp.toPx()
                                                        val right = 14.dp.toPx()
                                                        val triangle = androidx.compose.ui.graphics.Path().apply {
                                                            moveTo(cx - left, cy - halfHeight)
                                                            lineTo(cx - left, cy + halfHeight)
                                                            lineTo(cx + right, cy)
                                                            close()
                                                        }
                                                        drawPath(path = triangle, color = Accent)
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "▶",
                                                color = Color(0xFFE5C982),
                                                fontSize = 23.sp,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { exoPlayer.seekToNextMediaItem() }
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 30.dp, height = 30.dp)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        val nextMode = when (exoPlayer.repeatMode) {
                                                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                                            else -> Player.REPEAT_MODE_OFF
                                                        }
                                                        exoPlayer.repeatMode = nextMode
                                                        repeatMode = nextMode
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "↻",
                                                    color = if (repeatMode == Player.REPEAT_MODE_OFF) MutedText else Accent,
                                                    fontSize = 23.sp
                                                )
                                                if (repeatMode == Player.REPEAT_MODE_ONE) {
                                                    Text(
                                                        text = "1",
                                                        color = Accent,
                                                        fontSize = 7.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .offset(x = (-2).dp, y = 1.dp)
                                                    )
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) { sleepTimerDialogOpen = true }
                                                    .padding(horizontal = 3.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (sleepTimerMinutes > 0) {
                                                    val timerMinutes = (sleepTimerRemaining / 60_000L).toInt()
                                                    val timerSeconds = ((sleepTimerRemaining % 60_000L) / 1_000L).toInt()
                                                    Text(
                                                        text = "%02d:%02d".format(timerMinutes, timerSeconds),
                                                        color = Accent,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                } else {
                                                    Text("◷", color = MutedText, fontSize = 20.sp)
                                                }
                                            }
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Выбери композицию во вкладке «Музыка»",
                                        color = MutedText
                                    )
                                }
                            }
                        } else if (isLandscapeLayout) {
                            // Компактная горизонтальная компоновка для смартфонов.
                            if (currentTrack != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(0.98f)
                                            .fillMaxHeight(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        AlbumCover(
                                            albumId = currentTrack.albumId,
                                            modifier = Modifier
                                                .fillMaxHeight(0.84f)
                                                .aspectRatio(1f)
                                                .widthIn(max = 300.dp),
                                            themeSurface = Panel,
                                            isGlassTheme = isGlassTheme
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        PremiumSpectrum(isPlaying = playing)
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1.02f)
                                            .fillMaxHeight()
                                            .padding(vertical = 3.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 14.dp, isGlassTheme))
                                                .border(
                                                    1.dp,
                                                    Accent.copy(alpha = 0.30f),
                                                    RoundedCornerShape(14.dp)
                                                )
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = currentTrack.title,
                                                color = TextPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = currentTrack.artist,
                                                color = if (isGlassTheme) Color(0xFFD6C7A5) else MutedText,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(Modifier.height(4.dp))
                                        Slider(
                                            value = position.coerceIn(0f, 1f),
                                            onValueChange = { position = it },
                                            onValueChangeFinished = {
                                                if (duration > 0L) {
                                                    exoPlayer.seekTo((position * duration).toLong())
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(20.dp),
                                            colors = SliderDefaults.colors(
                                                thumbColor = Accent,
                                                activeTrackColor = Accent,
                                                inactiveTrackColor = MutedText.copy(alpha = 0.32f)
                                            )
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(time(exoPlayer.currentPosition), color = Accent, fontSize = 9.sp)
                                            Text(time(duration), color = MutedText, fontSize = 9.sp)
                                        }

                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 16.dp, isGlassTheme))
                                                .border(
                                                    1.dp,
                                                    Accent.copy(alpha = 0.25f),
                                                    RoundedCornerShape(16.dp)
                                                )
                                                .padding(horizontal = 2.dp, vertical = 3.dp),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "⤨",
                                                color = if (shuffleEnabled) Accent else MutedText,
                                                fontSize = 17.sp,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    exoPlayer.shuffleModeEnabled = !exoPlayer.shuffleModeEnabled
                                                    shuffleEnabled = exoPlayer.shuffleModeEnabled
                                                }
                                            )
                                            Text(
                                                "◀",
                                                color = Accent,
                                                fontSize = 17.sp,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { exoPlayer.seekToPreviousMediaItem() }
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                                        playing = exoPlayer.isPlaying
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Canvas(Modifier.fillMaxSize()) {
                                                    val cx = size.width / 2f
                                                    val cy = size.height / 2f
                                                    if (playing) {
                                                        val bw = 4.dp.toPx()
                                                        val bh = 16.dp.toPx()
                                                        val gap = 4.dp.toPx()
                                                        drawRoundRect(Accent, Offset(cx - gap / 2f - bw, cy - bh / 2f), Size(bw, bh), CornerRadius(1.dp.toPx()))
                                                        drawRoundRect(Accent, Offset(cx + gap / 2f, cy - bh / 2f), Size(bw, bh), CornerRadius(1.dp.toPx()))
                                                    } else {
                                                        val path = androidx.compose.ui.graphics.Path().apply {
                                                            moveTo(cx - 7.dp.toPx(), cy - 10.dp.toPx())
                                                            lineTo(cx - 7.dp.toPx(), cy + 10.dp.toPx())
                                                            lineTo(cx + 10.dp.toPx(), cy)
                                                            close()
                                                        }
                                                        drawPath(path, Accent)
                                                    }
                                                }
                                            }
                                            Text(
                                                "▶",
                                                color = Accent,
                                                fontSize = 17.sp,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { exoPlayer.seekToNextMediaItem() }
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 30.dp, height = 30.dp)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        val nextMode = when (exoPlayer.repeatMode) {
                                                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                                            else -> Player.REPEAT_MODE_OFF
                                                        }
                                                        exoPlayer.repeatMode = nextMode
                                                        repeatMode = nextMode
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "↻",
                                                    color = if (repeatMode == Player.REPEAT_MODE_OFF) MutedText else Accent,
                                                    fontSize = 17.sp
                                                )
                                                if (repeatMode == Player.REPEAT_MODE_ONE) {
                                                    Text(
                                                        text = "1",
                                                        color = Accent,
                                                        fontSize = 6.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .offset(x = (-3).dp, y = 1.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                "◷",
                                                color = if (sleepTimerMinutes > 0) Accent else MutedText,
                                                fontSize = 17.sp,
                                                modifier = Modifier.clickable { sleepTimerDialogOpen = true }
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Выбери композицию во вкладке «Музыка»", color = MutedText)
                                }
                            }
                        } else {
                        if (currentTrack != null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AlbumCover(
                                    albumId = currentTrack.albumId,
                                    modifier = Modifier
                                        .fillMaxWidth(
                                            if (isTabletWidth) 0.62f else 0.94f
                                        )
                                        .widthIn(max = if (isTabletWidth) 520.dp else Dp.Unspecified),
                                    themeSurface = Panel,
                                    isGlassTheme = isGlassTheme
                                )

                                Spacer(Modifier.height(8.dp))
                                PremiumSpectrum(isPlaying = playing)
                                Spacer(Modifier.height(if (isLandscapeLayout) 6.dp else 18.dp))

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(glassPanelModifier(Panel, 18.dp, isGlassTheme))
                                        .border(
                                            width = 1.dp,
                                            color = Accent.copy(alpha = if (isGlassTheme) 0.34f else 0.12f),
                                            shape = RoundedCornerShape(18.dp)
                                        )
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = currentTrack.title,
                                        color = TextPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(26.dp)
                                            .height(2.dp)
                                            .background(
                                                Accent.copy(alpha = if (isGlassTheme) 0.78f else 0.55f),
                                                RoundedCornerShape(2.dp)
                                            )
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = currentTrack.artist,
                                        color = if (isGlassTheme) Color(0xFFD6C7A5) else MutedText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.35.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(Modifier.height(if (isLandscapeLayout) 5.dp else 12.dp))

                                Slider(
                                    value = position.coerceIn(0f, 1f),
                                    onValueChange = { position = it },
                                    onValueChangeFinished = {
                                        if (duration > 0L) {
                                            exoPlayer.seekTo(
                                                (position * duration).toLong()
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(20.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = Accent,
                                        activeTrackColor = Accent,
                                        inactiveTrackColor = MutedText.copy(alpha = if (isGlassTheme) 0.32f else 0.38f)
                                    )
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = time(exoPlayer.currentPosition),
                                        color = Accent.copy(alpha = 0.92f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Text(
                                        text = time(duration),
                                        color = MutedText.copy(alpha = 0.88f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                Spacer(Modifier.height(if (isLandscapeLayout) 6.dp else 16.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(glassPanelModifier(Panel, 22.dp, isGlassTheme))
                                        .border(
                                            width = 1.dp,
                                            color = Accent.copy(alpha = if (isGlassTheme) 0.28f else 0.08f),
                                            shape = RoundedCornerShape(22.dp)
                                        )
                                        .padding(horizontal = 5.dp, vertical = 7.dp)
                                        .offset(y = (-6).dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "⤨",
                                        color = if (shuffleEnabled) Accent else MutedText,
                                        fontSize = 30.sp,
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            exoPlayer.shuffleModeEnabled = !exoPlayer.shuffleModeEnabled
                                            shuffleEnabled = exoPlayer.shuffleModeEnabled
                                        }
                                    )

                                    Text(
                                        text = "◀",
                                        color = Color(0xFFE5C982),
                                        fontSize = 30.sp,
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            exoPlayer.seekToPreviousMediaItem()
                                        }
                                    )

                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                if (exoPlayer.isPlaying) {
                                                    exoPlayer.pause()
                                                } else {
                                                    exoPlayer.play()
                                                }
                                                playing = exoPlayer.isPlaying
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            // Play/pause glyph stays centered; no decorative circle behind it.
                                            val cx = size.width / 2f
                                            val cy = size.height / 2f
                                            if (playing) {
                                                val barWidth = 5.dp.toPx()
                                                val barHeight = 22.dp.toPx()
                                                val gap = 5.dp.toPx()
                                                drawRoundRect(
                                                    color = Accent,
                                                    topLeft = Offset(cx - gap / 2f - barWidth, cy - barHeight / 2f),
                                                    size = Size(barWidth, barHeight),
                                                    cornerRadius = CornerRadius(1.5.dp.toPx())
                                                )
                                                drawRoundRect(
                                                    color = Accent,
                                                    topLeft = Offset(cx + gap / 2f, cy - barHeight / 2f),
                                                    size = Size(barWidth, barHeight),
                                                    cornerRadius = CornerRadius(1.5.dp.toPx())
                                                )
                                            } else {
                                                val halfHeight = 13.dp.toPx()
                                                val left = 10.dp.toPx()
                                                val right = 16.dp.toPx()
                                                val triangle = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(cx - left, cy - halfHeight)
                                                    lineTo(cx - left, cy + halfHeight)
                                                    lineTo(cx + right, cy)
                                                    close()
                                                }
                                                drawPath(path = triangle, color = Accent)
                                            }
                                        }
                                    }

                                    Text(
                                        text = "▶",
                                        color = Color(0xFFE5C982),
                                        fontSize = 30.sp,
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            exoPlayer.seekToNextMediaItem()
                                        }
                                    )

                                    Box(
                                        modifier = Modifier
                                            .size(width = 46.dp, height = 46.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                val nextMode = when (exoPlayer.repeatMode) {
                                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                                    else -> Player.REPEAT_MODE_OFF
                                                }
                                                exoPlayer.repeatMode = nextMode
                                                repeatMode = nextMode
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "↻",
                                            color = if (repeatMode == Player.REPEAT_MODE_OFF) MutedText else Accent,
                                            fontSize = 30.sp
                                        )
                                        if (repeatMode == Player.REPEAT_MODE_ONE) {
                                            Text(
                                                text = "1",
                                                color = Accent,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = (-6).dp, y = 3.dp)
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { sleepTimerDialogOpen = true }
                                            .padding(horizontal = 3.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sleepTimerMinutes > 0) {
                                            val timerMinutes = (sleepTimerRemaining / 60_000L).toInt()
                                            val timerSeconds = ((sleepTimerRemaining % 60_000L) / 1_000L).toInt()
                                            Text(
                                                text = "%02d:%02d".format(timerMinutes, timerSeconds),
                                                color = Accent,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        } else {
                                            Text("◷", color = MutedText, fontSize = 21.sp)
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(18.dp))
                        }

                        }


                                        if (currentTrack == null) {
                                            Text(
                                                text = "Выбери композицию во вкладке «Музыка»",
                                                color = MutedText,
                                                modifier = Modifier.padding(vertical = 36.dp)
                                            )
                                        }
                                    }
                                
                }

                @Composable
                fun MusicTabContent() {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "Музыка",
                                            color = TextPrimary,
                                            fontSize = 27.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${tracks.size} аудиофайлов",
                                            color = MutedText,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(top = 3.dp, bottom = 16.dp)
                                        )
                                        // Four library actions in one consistent glass-gold row.
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            val libraryActions = listOf(
                                                "Песни" to "Композиции",
                                                "Папки" to "Папки",
                                                "Плейлисты" to "Плейлисты",
                                                "＋ Создать" to "Создать"
                                            )
                                            libraryActions.forEach { (label, action) ->
                                                val selected = when (action) {
                                                    "Создать" -> createPlaylistDialogOpen
                                                    else -> libraryMode == action
                                                }
                                                Text(
                                                    text = label,
                                                    color = if (selected) Color(0xFF211B10) else Accent,
                                                    fontSize = 9.sp,
                                                    lineHeight = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(38.dp)
                                                        .background(
                                                            if (selected) Brush.linearGradient(
                                                                listOf(Accent, Color(0xFFE9D49B))
                                                            ) else Brush.linearGradient(
                                                                listOf(Panel, PanelRaised)
                                                            ),
                                                            RoundedCornerShape(9.dp)
                                                        )
                                                        .border(
                                                            1.dp,
                                                            Accent.copy(alpha = if (selected) 0.58f else 0.20f),
                                                            RoundedCornerShape(9.dp)
                                                        )
                                                        .clickable {
                                                            when (action) {
                                                                "Создать" -> {
                                                                    playlistNameInput = ""
                                                                    createPlaylistDialogOpen = true
                                                                }
                                                                else -> {
                                                                    selectedFolderPath = null
                                                                    navigateTo(
                                                                        tab = 1,
                                                                        mode = action,
                                                                        playlist = null,
                                                                        albumId = null,
                                                                        artist = null
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        .wrapContentHeight(Alignment.CenterVertically)
                                                )
                                            }
                                        }

                        if (libraryMode == "Альбомы" || libraryMode == "Исполнители" || libraryMode == "Папки") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Плитки:", color = MutedText, fontSize = 11.sp)
                                Spacer(Modifier.width(6.dp))
                                listOf(3 to "Меньше", 2 to "Больше").forEach { (columns, label) ->
                                    TextButton(
                                        onClick = {
                                            libraryTileSize = columns
                                            playerPreferences.edit().putInt("library_tile_columns", columns).apply()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(label, color = if (libraryTileSize == columns) Accent else MutedText, fontSize = 11.sp,
                                            fontWeight = if (libraryTileSize == columns) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))

                        if (selectedPlaylist != null || selectedAlbumId != null || selectedArtist != null || selectedFolderPath != null) {
                            TextButton(
                                onClick = { goBack() }
                            ) {
                                Text(
                                    if (selectedPlaylist != null) "← Все композиции" else if (selectedFolderPath != null) "← Все папки" else "← Назад к библиотеке",
                                    color = Accent
                                )
                            }
                        }

                        Text(
                            text = if (favoritesOnly) {
                                "★ ПОКАЗАТЬ ВСЕ ПЕСНИ"
                            } else {
                                "☆ ТОЛЬКО ИЗБРАННОЕ"
                            },
                            color = Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    favoritesOnly = !favoritesOnly
                                }
                                .padding(vertical = 8.dp)
                        )

                        if (libraryMode == "Композиции" && selectedPlaylist == null) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Сортировка:",
                                    color = MutedText,
                                    fontSize = 13.sp
                                )
                                Box {
                                    TextButton(onClick = { sortMenuExpanded = true }) {
                                        Text(
                                            sortMode,
                                            color = Accent,
                                            fontSize = 13.sp
                                        )
                                        Text(" ▾", color = Accent)
                                    }
                                    DropdownMenu(
                                        expanded = sortMenuExpanded,
                                        onDismissRequest = { sortMenuExpanded = false },
                                        containerColor = Panel
                                    ) {
                                        listOf(
                                            "По названию",
                                            "По исполнителю",
                                            "Сначала новые",
                                            "Сначала старые",
                                            "По длительности ↑",
                                            "По длительности ↓"
                                        ).forEach { option ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        option,
                                                        color = if (sortMode == option) Accent else TextPrimary
                                                    )
                                                },
                                                onClick = {
                                                    sortMode = option
                                                    sortMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (libraryMode == "Плейлисты") {
                            if (playlists.isEmpty()) {
                                Text("Пока нет плейлистов. Создай первую подборку кнопкой выше.", color = MutedText)
                            } else {
                                playlists.toSortedMap().forEach { (name, ids) ->
                                    val playlistTracks = tracks.filter { it.id in ids }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)
                                            .then(glassPanelModifier(Panel, 13.dp, isGlassTheme))
                                            .clickable { navigateTo(tab = 1, mode = "Композиции", playlist = name, albumId = null, artist = null) }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("♫", color = Accent, fontSize = 21.sp)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(name, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                            Text("${playlistTracks.size} композиций", color = MutedText, fontSize = 11.sp)
                                        }
                                        Text("⋮", color = Accent, fontSize = 22.sp,
                                            modifier = Modifier.clickable { playlistMenuName = name; playlistMenuExpanded = true }.padding(horizontal = 7.dp))
                                        DropdownMenu(expanded = playlistMenuExpanded && playlistMenuName == name,
                                            onDismissRequest = { playlistMenuExpanded = false; playlistMenuName = null }) {
                                            DropdownMenuItem(text = { Text("Переименовать") }, onClick = { renamePlaylistInput = name; playlistToRename = name; playlistMenuExpanded = false; playlistMenuName = null })
                                            DropdownMenuItem(text = { Text("Удалить плейлист") }, onClick = { playlistToDelete = name; playlistMenuExpanded = false; playlistMenuName = null })
                                        }
                                    }
                                }
                            }
                        } else if (libraryMode == "Папки" && selectedFolderPath == null) {
                            val folders = visibleTracks.groupBy { it.folderPath }
                                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                                .map { (folder, folderTracks) ->
                                    Triple(folder.substringAfterLast('/').ifBlank { "Музыка" }, "${folderTracks.size} треков", folderTracks.first().albumId) to folder
                                }
                            folders.chunked(libraryTileSize).forEach { rowItems ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    rowItems.forEach { (info, folder) ->
                                        SquareLibraryTile(
                                            title = info.first,
                                            subtitle = info.second,
                                            albumId = info.third,
                                            themeSurface = Panel,
                                            glass = isGlassTheme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { selectedFolderPath = folder }
                                        )
                                    }
                                    repeat(libraryTileSize - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        } else if (libraryMode == "Папки" && selectedFolderPath != null) {
                            // Show the contents of an opened folder using the same
                            // adjustable square-tile layout as the folder overview.
                            visibleTracks.chunked(libraryTileSize).forEach { rowItems ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowItems.forEach { track ->
                                        SquareLibraryTile(
                                            title = track.title,
                                            subtitle = track.artist,
                                            albumId = track.albumId,
                                            themeSurface = Panel,
                                            glass = isGlassTheme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { playAt(track, visibleTracks) }
                                        )
                                    }
                                    repeat(libraryTileSize - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        } else if (libraryMode == "Альбомы" && selectedAlbumId == null) {
                            val albums = visibleTracks.groupBy { it.albumId }
                                .values
                                .sortedBy { it.first().album.lowercase() }
                            albums.chunked(libraryTileSize).forEach { rowItems ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    rowItems.forEach { albumTracks ->
                                        val sample = albumTracks.first()
                                        SquareLibraryTile(
                                            title = sample.album,
                                            subtitle = "${albumTracks.size} тр. · ${sample.artist}",
                                            albumId = sample.albumId,
                                            themeSurface = Panel,
                                            glass = isGlassTheme,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                navigateTo(tab = 1, mode = "Композиции", playlist = null, albumId = sample.albumId, artist = null)
                                            }
                                        )
                                    }
                                    repeat(libraryTileSize - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        } else if (libraryMode == "Исполнители" && selectedArtist == null) {
                            val artists = visibleTracks.groupBy { it.artist }
                                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                                .toList()
                            artists.chunked(libraryTileSize).forEach { rowItems ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    rowItems.forEach { (artistName, artistTracks) ->
                                        SquareLibraryTile(
                                            title = artistName,
                                            subtitle = "${artistTracks.size} тр.",
                                            albumId = artistTracks.first().albumId,
                                            themeSurface = Panel,
                                            glass = isGlassTheme,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                navigateTo(tab = 1, mode = "Композиции", playlist = null, albumId = null, artist = artistName)
                                            }
                                        )
                                    }
                                    repeat(libraryTileSize - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        } else if (selectedPlaylist != null) {
                            Text(
                                "Чтобы изменить порядок, удерживай значок ⠿ и перетаскивай песню",
                                color = MutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            if (visibleTracks.isEmpty()) {
                                Text("В этом плейлисте пока нет песен.", color = MutedText)
                            } else {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    visibleTracks.forEach { track ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (track.id == currentTrack?.id) {
                                                        Modifier
                                                            .background(selectedTrackSurface, RoundedCornerShape(13.dp))
                                                            .border(
                                                                1.dp,
                                                                Accent.copy(alpha = 0.28f),
                                                                RoundedCornerShape(13.dp)
                                                            )
                                                    } else {
                                                        glassPanelModifier(Panel, 13.dp, isGlassTheme)
                                                    }
                                                )
                                                .clickable { playAt(track, visibleTracks) }
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            AlbumThumbnail(albumId = track.albumId, themeSurface = Panel)
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                "⠿",
                                                color = Accent,
                                                fontSize = 24.sp,
                                                modifier = Modifier
                                                    .pointerInput(track.id, selectedPlaylist, dragThresholdPx) {
                                                        var accumulatedDrag = 0f
                                                        detectDragGestures(
                                                            onDrag = { change, dragAmount ->
                                                                change.consume()
                                                                accumulatedDrag += dragAmount.y
                                                                if (accumulatedDrag >= dragThresholdPx) {
                                                                    movePlaylistTrack(track.id, 1)
                                                                    accumulatedDrag -= dragThresholdPx
                                                                } else if (accumulatedDrag <= -dragThresholdPx) {
                                                                    movePlaylistTrack(track.id, -1)
                                                                    accumulatedDrag += dragThresholdPx
                                                                }
                                                            }
                                                        )
                                                    }
                                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                                            )
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    track.title,
                                                    color = TextPrimary,
                                                    fontSize = 15.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    track.artist,
                                                    color = MutedText,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier.size(40.dp).clickable {
                                                        val name = selectedPlaylist
                                                        if (name != null) {
                                                            val updated = playlists.toMutableMap()
                                                            updated[name] = updated[name].orEmpty().filterNot { it == track.id }
                                                            playlists = updated
                                                            savePlaylists(updated)
                                                        }
                                                    },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text("−", color = Accent, fontSize = 23.sp)
                                                }
                                                Box(
                                                    modifier = Modifier.size(40.dp).clickable {
                                                        val updated = favoriteIds.toMutableSet()
                                                        if (track.id in updated) updated.remove(track.id) else updated.add(track.id)
                                                        favoriteIds = updated
                                                        saveFavorites(updated)
                                                    },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(if (track.id in favoriteIds) "★" else "☆", color = Accent, fontSize = 21.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (visibleTracks.isEmpty()) {
                            Text(
                                text = if (selectedPlaylist == null) {
                                    "Музыка не найдена. Проверьте разрешение на доступ к аудиофайлам."
                                } else {
                                    "В этом плейлисте пока нет песен."
                                },
                                color = MutedText
                            )
                        } else {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                visibleTracks.forEach { track ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (track.id == currentTrack?.id) {
                                                    Modifier
                                                            .background(selectedTrackSurface, RoundedCornerShape(13.dp))
                                                            .border(
                                                                1.dp,
                                                                Accent.copy(alpha = 0.28f),
                                                                RoundedCornerShape(13.dp)
                                                            )
                                                } else {
                                                    glassPanelModifier(Panel, 13.dp, isGlassTheme)
                                                }
                                            )
                                            .clickable {
                                                playAt(track, visibleTracks)
                                            }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AlbumThumbnail(albumId = track.albumId, themeSurface = Panel)

                                        Spacer(Modifier.width(12.dp))

                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = track.title,
                                                color = TextPrimary,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Text(
                                                text = track.artist,
                                                color = MutedText,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.size(40.dp).clickable {
                                                    val playlistName = selectedPlaylist
                                                    if (playlistName != null) {
                                                        val updated = playlists.toMutableMap()
                                                        updated[playlistName] = updated[playlistName]
                                                            .orEmpty()
                                                            .filterNot { it == track.id }
                                                        playlists = updated
                                                        savePlaylists(updated)
                                                    } else {
                                                        pendingTrack = track
                                                    }
                                                },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(if (selectedPlaylist != null) "−" else "＋", color = Accent, fontSize = 23.sp)
                                            }
                                            Box(
                                                modifier = Modifier.size(40.dp).clickable {
                                                    val updated = favoriteIds.toMutableSet()
                                                    if (!updated.add(track.id)) updated.remove(track.id)
                                                    favoriteIds = updated
                                                    saveFavorites(updated)
                                                },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(if (track.id in favoriteIds) "★" else "☆", color = Accent, fontSize = 21.sp)
                                            }
                                            Box(
                                                modifier = Modifier.size(40.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    if (track.id == currentTrack?.id && playing) "Ⅱ" else "▶",
                                                    color = Accent,
                                                    fontSize = 19.sp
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
                fun SoundTabContent() {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .then(glassPanelModifier(PanelRaised, 15.dp, isGlassTheme)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("♫", color = Accent, fontSize = 25.sp)
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text("Звук", color = TextPrimary, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                                                Text("Точная настройка звучания", color = MutedText, fontSize = 12.sp)
                                            }
                                            Text(
                                                "10 ПОЛОС",
                                                color = Accent,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .background(PanelRaised, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Background, RoundedCornerShape(20.dp))
                                                .border(1.dp, Accent.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                                                .padding(horizontal = 17.dp, vertical = 15.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Эквалайзер", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    if (equalizerEnabled) "Обработка звука активна" else "Обработка отключена",
                                                    color = MutedText,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            Switch(
                                                checked = equalizerEnabled,
                                                onCheckedChange = {
                                                    equalizerEnabled = it
                                                    sendEqualizerSettings(
                                                        it, equalizerLevels, bassStrength, virtualizerStrength
                                                    )
                                                }
                                            )
                                        }

                                        Box {
                                            TextButton(
                                                onClick = { presetMenuExpanded = true },
                                                modifier = Modifier
                                                    .background(Background, RoundedCornerShape(10.dp))
                                                    .border(1.dp, Accent.copy(alpha = 0.20f), RoundedCornerShape(10.dp)),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                            ) {
                                                Text("♫  Пресеты  ▾", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            DropdownMenu(
                                                expanded = presetMenuExpanded,
                                                onDismissRequest = { presetMenuExpanded = false },
                                                containerColor = if (isGlassTheme) Color(0xFF26384B) else Background
                                            ) {
                                                equalizerPresets.forEach { preset ->
                                                    DropdownMenuItem(
                                                        text = { Text(preset.name, color = TextPrimary) },
                                                        onClick = {
                                                            equalizerLevels = preset.levels
                                                            preset.bass?.let { bassStrength = it }
                                                            preset.virtualizer?.let { virtualizerStrength = it }
                                                            presetMenuExpanded = false
                                                            sendEqualizerSettings(
                                                                equalizerEnabled, equalizerLevels,
                                                                bassStrength, virtualizerStrength
                                                            )
                                                        }
                                                    )
                                                }
                                                customProfiles.toSortedMap().forEach { (name, values) ->
                                                    DropdownMenuItem(
                                                        text = { Text("★ $name", color = TextPrimary) },
                                                        onClick = {
                                                            equalizerLevels = values
                                                            presetMenuExpanded = false
                                                            sendEqualizerSettings(
                                                                equalizerEnabled, equalizerLevels,
                                                                bassStrength, virtualizerStrength
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            "Частотные полосы · от −12 до +12 дБ",
                                            color = MutedText,
                                            fontSize = 12.sp
                                        )

                                        equalizerFrequencies.forEachIndexed { index, label ->
                                            Column(modifier = Modifier.padding(top = 3.dp, bottom = 3.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(label, color = TextPrimary, fontSize = 11.sp)
                                                    Text(
                                                        "${equalizerLevels[index]} дБ",
                                                        color = Accent,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                                Slider(
                                                    value = equalizerLevels[index].toFloat(),
                                                    onValueChange = { value ->
                                                        equalizerLevels = equalizerLevels.toMutableList().also {
                                                            it[index] = value.toInt()
                                                        }
                                                    },
                                                    onValueChangeFinished = {
                                                        sendEqualizerSettings(
                                                            equalizerEnabled, equalizerLevels,
                                                            bassStrength, virtualizerStrength
                                                        )
                                                    },
                                                    valueRange = -12f..12f,
                                                    steps = 23,
                                                    enabled = equalizerEnabled,
                                                    colors = SliderDefaults.colors(
                                                        thumbColor = Accent,
                                                        activeTrackColor = Accent
                                                    )
                                                )
                                            }
                                        }

                                        HorizontalDivider(color = Panel)
                                        Text("Усиление баса", color = TextPrimary)
                                        Slider(
                                            value = bassStrength.toFloat(),
                                            onValueChange = { bassStrength = it.toInt() },
                                            onValueChangeFinished = {
                                                sendEqualizerSettings(
                                                    equalizerEnabled, equalizerLevels,
                                                    bassStrength, virtualizerStrength
                                                )
                                            },
                                            valueRange = 0f..100f,
                                            enabled = equalizerEnabled,
                                            colors = SliderDefaults.colors(
                                                thumbColor = Accent,
                                                activeTrackColor = Accent
                                            )
                                        )
                                        Text("$bassStrength %", color = MutedText, fontSize = 12.sp)

                                        Text("Объёмное звучание", color = TextPrimary)
                                        Slider(
                                            value = virtualizerStrength.toFloat(),
                                            onValueChange = { virtualizerStrength = it.toInt() },
                                            onValueChangeFinished = {
                                                sendEqualizerSettings(
                                                    equalizerEnabled, equalizerLevels,
                                                    bassStrength, virtualizerStrength
                                                )
                                            },
                                            valueRange = 0f..100f,
                                            enabled = equalizerEnabled,
                                            colors = SliderDefaults.colors(
                                                thumbColor = Accent,
                                                activeTrackColor = Accent
                                            )
                                        )
                                        Text("$virtualizerStrength %", color = MutedText, fontSize = 12.sp)

                                        TextButton(onClick = {
                                            equalizerLevels = List(10) { 0 }
                                            bassStrength = 0
                                            virtualizerStrength = 0
                                            equalizerEnabled = true
                                            sendEqualizerSettings(
                                                true, equalizerLevels, bassStrength, virtualizerStrength
                                            )
                                        }) {
                                            Text("СБРОСИТЬ НАСТРОЙКИ", color = Accent)
                                        }
                                        TextButton(onClick = {
                                            profileName = ""
                                            saveProfileDialogOpen = true
                                        }) {
                                            Text("СОХРАНИТЬ СВОЙ ПРОФИЛЬ", color = Accent)
                                        }
                                    }
                                    }
                                
                }

                @Composable
                fun SettingsTabContent() {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "Настройки",
                                            color = TextPrimary,
                                            fontSize = 27.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Параметры Pure Music Player",
                                            color = MutedText,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(top = 3.dp, bottom = 18.dp)
                                        )

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 14.dp, isGlassTheme))
                                                .padding(16.dp)
                                        ) {
                                            Text("Автовозобновление после другого аудио", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Плеер будет останавливаться при воспроизведении в другом музыкальном приложении и продолжать после его остановки. Для этого нужен доступ к активным медиасеансам Android.",
                                                color = MutedText,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(top = 5.dp, bottom = 10.dp)
                                            )
                                            TextButton(
                                                onClick = {
                                                    try {
                                                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                                    } catch (_: Exception) {
                                                        Toast.makeText(this@MainActivity, "Не удалось открыть настройки доступа", Toast.LENGTH_LONG).show()
                                                    }
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(glassPanelModifier(PanelRaised, 10.dp, isGlassTheme))
                                            ) {
                                                Text("ОТКРЫТЬ НАСТРОЙКИ ДОСТУПА", color = Accent)
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 14.dp, isGlassTheme))
                                                .padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("♫", color = Accent, fontSize = 24.sp)
                                            Spacer(Modifier.width(14.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text("Музыкальная библиотека", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                                Text("${tracks.size} аудиофайлов найдено", color = MutedText, fontSize = 12.sp)
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        TextButton(
                                            onClick = {
                                                val refreshedTracks = loadTracks()
                                                val queueWasFullLibrary = playbackQueue.map { it.id } == tracks.map { it.id }
                                                tracks = refreshedTracks
                                                if (queueWasFullLibrary || playbackQueue.isEmpty()) {
                                                    playbackQueue = refreshedTracks
                                                }
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Библиотека обновлена: ${refreshedTracks.size} аудиофайлов",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(PanelRaised, 14.dp, isGlassTheme))
                                        ) {
                                            Text("↻  ОБНОВИТЬ МУЗЫКАЛЬНУЮ БИБЛИОТЕКУ", color = Accent)
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(glassPanelModifier(Panel, 14.dp, isGlassTheme))
                                                .padding(16.dp)
                                        ) {
                                            Text("Цвет оформления", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                            Text("Выбери фон. Золотые акценты и вензель остаются неизменными.", color = MutedText, fontSize = 12.sp)
                                            Spacer(Modifier.height(12.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                playerThemes.forEach { theme ->
                                                    val selected = selectedThemeName == theme.name
                                                    Column(
                                                        modifier = Modifier
                                                            .size(width = 70.dp, height = 64.dp)
                                                            .background(
                                                                Brush.linearGradient(listOf(theme.background, theme.panel, theme.panelRaised)),
                                                                RoundedCornerShape(12.dp)
                                                            )
                                                            .border(
                                                                width = if (selected) 2.dp else 1.dp,
                                                                color = if (selected) Accent else theme.panelRaised,
                                                                shape = RoundedCornerShape(14.dp)
                                                            )
                                                            .clickable {
                                                                selectedThemeName = theme.name
                                                                playerPreferences.edit().putString("player_theme", theme.name).apply()
                                                            }
                                                            .padding(4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(16.dp)
                                                                .background(
                                                                    Brush.linearGradient(listOf(theme.panel, theme.panelRaised, theme.background)),
                                                                    RoundedCornerShape(7.dp)
                                                                )
                                                                .border(1.dp, Accent.copy(alpha = 0.85f), RoundedCornerShape(9.dp))
                                                        )
                                                        Spacer(Modifier.height(3.dp))
                                                        Text(
                                                            theme.name,
                                                            color = theme.textPrimary,
                                                            fontSize = 9.sp,
                                                            lineHeight = 10.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Spacer(Modifier.height(2.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    val crashFile = java.io.File(filesDir, "last_crash.txt")
                                                    if (crashFile.exists()) {
                                                        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                                        clipboard.setPrimaryClip(
                                                            ClipData.newPlainText("Pure Music Player crash log", crashFile.readText())
                                                        )
                                                        Toast.makeText(this@MainActivity, "Журнал сбоя скопирован. Вставь его в чат.", Toast.LENGTH_LONG).show()
                                                    } else {
                                                        Toast.makeText(this@MainActivity, "Сохранённых сбоев пока нет.", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                            ) {
                                                Text("ЖУРНАЛ СБОЯ", color = MutedText.copy(alpha = 0.78f), fontSize = 9.sp)
                                            }
                                        }
                                        Text(
                                            text = "PURE MUSIC  ·  PREMIUM HI-FI",
                                            color = Accent,
                                            fontSize = 12.sp,
                                            letterSpacing = 1.1.sp,
                                            modifier = Modifier.padding(top = 18.dp)
                                        )
                                        Spacer(Modifier.height(18.dp))
                                        Text(
                                            text = "PURE MUSIC PLAYER  ·  VERSION ${BuildConfig.VERSION_NAME}  ·  BUILD ${BuildConfig.VERSION_CODE}",
                                            color = MutedText.copy(alpha = 0.72f),
                                            fontSize = 10.sp,
                                            letterSpacing = 0.8.sp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 10.dp),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                    }
                                
                }



                @Composable
                fun PlaylistTabContent() {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "Плейлисты",
                                            color = TextPrimary,
                                            fontSize = 27.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Твои музыкальные подборки",
                                            color = MutedText,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(top = 3.dp, bottom = 18.dp)
                                        )
                                        if (playlists.isEmpty()) {
                                            Text(
                                                text = "Пока нет плейлистов. Создай первую подборку или добавляй песни в плейлист из раздела «Музыка».",
                                                color = MutedText,
                                                modifier = Modifier.padding(vertical = 16.dp)
                                            )
                                        } else {
                                            playlists.toSortedMap().forEach { (name, ids) ->
                                                val playlistTracks = tracks.filter { it.id in ids }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(bottom = 8.dp)
                                                        .then(glassPanelModifier(Panel, 14.dp, isGlassTheme))
                                                        .clickable {
                                                            navigateTo(tab = 1, mode = "Композиции", playlist = name, albumId = null, artist = null)
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("♫", color = Accent, fontSize = 24.sp)
                                                    Spacer(Modifier.width(12.dp))
                                                    Column(Modifier.weight(1f)) {
                                                        Text(name, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                                        Text("${playlistTracks.size} композиций", color = MutedText, fontSize = 12.sp)
                                                    }
                                                    if (playlistTracks.isNotEmpty()) {
                                                        Text(
                                                            "▶",
                                                            color = Accent,
                                                            fontSize = 18.sp,
                                                            modifier = Modifier
                                                                .clickable { playAt(playlistTracks.first(), playlistTracks) }
                                                                .padding(horizontal = 9.dp, vertical = 8.dp)
                                                        )
                                                    }
                                                    Box {
                                                        Text(
                                                            "⋮",
                                                            color = Accent,
                                                            fontSize = 23.sp,
                                                            modifier = Modifier
                                                                .clickable {
                                                                    playlistMenuName = name
                                                                    playlistMenuExpanded = true
                                                                }
                                                                .padding(horizontal = 7.dp, vertical = 5.dp)
                                                        )
                                                        DropdownMenu(
                                                            expanded = playlistMenuExpanded && playlistMenuName == name,
                                                            onDismissRequest = {
                                                                playlistMenuExpanded = false
                                                                playlistMenuName = null
                                                            }
                                                        ) {
                                                            DropdownMenuItem(
                                                                text = { Text("Переименовать") },
                                                                onClick = {
                                                                    renamePlaylistInput = name
                                                                    playlistToRename = name
                                                                    playlistMenuExpanded = false
                                                                    playlistMenuName = null
                                                                }
                                                            )
                                                            DropdownMenuItem(
                                                                text = { Text("Удалить плейлист") },
                                                                onClick = {
                                                                    playlistToDelete = name
                                                                    playlistMenuExpanded = false
                                                                    playlistMenuName = null
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                
                }

                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Accent,
                        background = Background,
                        surface = Panel
                    )
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = if (isGlassTheme) Color.Transparent else Background
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (isGlassTheme) {
                                        Brush.linearGradient(
                                            colors = listOf(
                                                Color(0xFF101A29),
                                                Color(0xFF1C3045),
                                                Color(0xFF111B2A)
                                            )
                                        )
                                    } else {
                                        Brush.linearGradient(listOf(Background, Background))
                                    }
                                )
                        ) {
                            if (selectedTab != 0) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (isLandscapeLayout) 8.dp else 34.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "PURE MUSIC",
                                        color = Accent,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 1.5.sp
                                    )
                                }
                            } else {
                                Spacer(Modifier.height(8.dp))
                            }


                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                when (selectedTab) {
                                    0 -> HomeTabContent()

                                    1 -> MusicTabContent()

                                    2 -> PlaylistTabContent()

                                    3 -> SoundTabContent()

                                    else -> SettingsTabContent()
                                }
                                if (selectedThemeName == "Новогодняя") {
                                    ChristmasAnimationOverlay(Modifier.fillMaxSize())
                                }
                            }

                            PlayerBottomNavigation(
                                selectedTab = selectedTab,
                                accent = Accent,
                                mutedText = MutedText,
                                panel = Panel,
                                panelRaised = PanelRaised,
                                isGlassTheme = isGlassTheme,
                                isCompactLandscape = isLandscapeLayout && !isTabletWidth,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                                onNavigate = { index -> navigateTo(tab = index) }
                            )
                            if (playlistToRename != null) {
                                AlertDialog(
                                    onDismissRequest = { playlistToRename = null },
                                    title = { Text("Переименовать плейлист", color = TextPrimary) },
                                    text = {
                                        OutlinedTextField(
                                            value = renamePlaylistInput,
                                            onValueChange = { renamePlaylistInput = it },
                                            singleLine = true,
                                            label = { Text("Новое название") }
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            val oldName = playlistToRename
                                            val newName = renamePlaylistInput.trim()
                                            if (oldName != null && newName.isNotEmpty()) {
                                                if (newName == oldName || !playlists.containsKey(newName)) {
                                                    val updated = playlists.toMutableMap()
                                                    val ids = updated.remove(oldName).orEmpty()
                                                    updated[newName] = ids
                                                    playlists = updated
                                                    savePlaylists(updated)
                                                    if (selectedPlaylist == oldName) selectedPlaylist = newName
                                                } else {
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "Плейлист с таким названием уже существует",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                            playlistToRename = null
                                        }) {
                                            Text("Сохранить", color = Accent)
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { playlistToRename = null }) {
                                            Text("Отмена")
                                        }
                                    }
                                )
                            }

                            if (playlistToDelete != null) {
                                val nameToDelete = playlistToDelete
                                AlertDialog(
                                    onDismissRequest = { playlistToDelete = null },
                                    title = { Text("Удалить плейлист?", color = TextPrimary) },
                                    text = { Text("Плейлист «$nameToDelete» будет удалён. Музыкальные файлы останутся в библиотеке.") },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            if (nameToDelete != null) {
                                                val updated = playlists.toMutableMap()
                                                updated.remove(nameToDelete)
                                                playlists = updated
                                                savePlaylists(updated)
                                                if (selectedPlaylist == nameToDelete) {
                                                    selectedPlaylist = null
                                                    libraryMode = "Композиции"
                                                }
                                            }
                                            playlistToDelete = null
                                        }) {
                                            Text("Удалить", color = Color(0xFFFF6B6B))
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { playlistToDelete = null }) {
                                            Text("Отмена")
                                        }
                                    }
                                )
                            }

                            if (createPlaylistDialogOpen) {
                                AlertDialog(
                                    onDismissRequest = { createPlaylistDialogOpen = false },
                                    title = { Text("Новый плейлист", color = TextPrimary) },
                                    text = {
                                        OutlinedTextField(
                                            value = playlistNameInput,
                                            onValueChange = { playlistNameInput = it },
                                            singleLine = true,
                                            label = { Text("Название плейлиста") }
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            val name = playlistNameInput.trim()
                                            if (name.isNotEmpty()) {
                                                val updated = playlists.toMutableMap()
                                                if (!updated.containsKey(name)) {
                                                    updated[name] = emptyList()
                                                    playlists = updated
                                                    savePlaylists(updated)
                                                }
                                                navigateTo(tab = 1, mode = "Композиции", playlist = name, albumId = null, artist = null)
                                            }
                                            createPlaylistDialogOpen = false
                                        }) {
                                            Text("Создать", color = Accent)
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { createPlaylistDialogOpen = false }) {
                                            Text("Отмена")
                                        }
                                    }
                                )
                            }

                            if (sleepTimerDialogOpen) {
                                AlertDialog(
                                    onDismissRequest = { sleepTimerDialogOpen = false },
                                    title = { Text("Таймер сна", color = TextPrimary) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(15, 30, 45, 60, 90).forEach { minutes ->
                                                TextButton(
                                                    onClick = {
                                                        sleepTimerMinutes = minutes
                                                        startService(
                                                            Intent(this@MainActivity, PlaybackService::class.java)
                                                                .setAction(PlaybackService.ACTION_START_SLEEP_TIMER)
                                                                .putExtra(PlaybackService.EXTRA_SLEEP_TIMER_MINUTES, minutes)
                                                        )
                                                        sleepTimerDialogOpen = false
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("$minutes минут", color = Accent)
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { sleepTimerDialogOpen = false }) {
                                            Text("ЗАКРЫТЬ", color = MutedText)
                                        }
                                    },
                                    containerColor = Panel
                                )
                            }

                            if (saveProfileDialogOpen) {
                                AlertDialog(
                                    onDismissRequest = { saveProfileDialogOpen = false },
                                    title = { Text("Сохранить профиль") },
                                    text = {
                                        OutlinedTextField(
                                            value = profileName,
                                            onValueChange = { profileName = it },
                                            singleLine = true,
                                            label = { Text("Название профиля") }
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            val name = profileName.trim()
                                            if (name.isNotEmpty()) {
                                                val updated = customProfiles.toMutableMap()
                                                updated[name] = equalizerLevels
                                                customProfiles = updated
                                                saveEqualizerProfiles(updated)
                                            }
                                            saveProfileDialogOpen = false
                                        }) {
                                            Text("Сохранить", color = Accent)
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { saveProfileDialogOpen = false }) {
                                            Text("Отмена")
                                        }
                                    }
                                )
                            }

                            if (pendingTrack != null) {
                                AlertDialog(
                                    onDismissRequest = {
                                        pendingTrack = null
                                        newPlaylistName = ""
                                    },
                                    title = {
                                        Text("Добавить в плейлист")
                                    },
                                    text = {
                                        Column {
                                            Text(
                                                text = pendingTrack?.title.orEmpty(),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(Modifier.height(8.dp))

                                            playlists.keys.sorted().forEach { name ->
                                                TextButton(
                                                    onClick = {
                                                        val track = pendingTrack

                                                        if (track != null) {
                                                            val updated =
                                                                playlists.toMutableMap()

                                                            updated[name] =
                                                                (updated[name].orEmpty() +
                                                                    track.id).distinct()

                                                            playlists = updated
                                                            savePlaylists(updated)
                                                        }

                                                        pendingTrack = null
                                                    }
                                                ) {
                                                    Text("＋ $name")
                                                }
                                            }

                                            OutlinedTextField(
                                                value = newPlaylistName,
                                                onValueChange = {
                                                    newPlaylistName = it
                                                },
                                                label = {
                                                    Text("Новый плейлист")
                                                },
                                                singleLine = true
                                            )
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(
                                            onClick = {
                                                val name = newPlaylistName.trim()
                                                val track = pendingTrack

                                                if (name.isNotEmpty() && track != null) {
                                                    val updated =
                                                        playlists.toMutableMap()

                                                    updated[name] =
                                                        (updated[name].orEmpty() +
                                                            track.id).distinct()

                                                    playlists = updated
                                                    savePlaylists(updated)
                                                    selectedPlaylist = name
                                                }

                                                pendingTrack = null
                                                newPlaylistName = ""
                                            }
                                        ) {
                                            Text("Создать и добавить")
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(
                                            onClick = {
                                                pendingTrack = null
                                                newPlaylistName = ""
                                            }
                                        ) {
                                            Text("Отмена")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            }

    private fun installCrashLogger() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val crashFile = java.io.File(filesDir, "last_crash.txt")
                crashFile.writeText(
                    "Pure Music Player crash log\n" +
                        "Time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date())}\n" +
                        "Thread: ${thread.name}\n\n" +
                        error.stackTraceToString()
                )
            } catch (_: Exception) {
                // Never prevent Android's normal crash handling if logging fails.
            }
            previousHandler?.uncaughtException(thread, error)
        }
    }

    private fun loadEqualizerEnabled(): Boolean =
        getSharedPreferences("pure_music_player", MODE_PRIVATE)
            .getBoolean("eq_enabled", true)

    private fun loadEqualizerLevels(): List<Int> {
        val stored = getSharedPreferences("pure_music_player", MODE_PRIVATE)
            .getString("eq_levels", null)
        val values = stored?.split(",")?.mapNotNull { it.toIntOrNull() }
        return if (values?.size == 10) values.map { it.coerceIn(-12, 12) }
        else List(10) { 0 }
    }

    private fun loadEffectStrength(key: String, fallback: Int): Int =
        getSharedPreferences("pure_music_player", MODE_PRIVATE)
            .getInt("eq_$key", fallback).coerceIn(0, 100)

    private fun sendEqualizerSettings(
        enabled: Boolean,
        levels: List<Int>,
        bass: Int,
        virtualizer: Int
    ) {
        getSharedPreferences("pure_music_player", MODE_PRIVATE).edit()
            .putBoolean("eq_enabled", enabled)
            .putString("eq_levels", levels.joinToString(","))
            .putInt("eq_bass", bass)
            .putInt("eq_virtualizer", virtualizer)
            .apply()

        val intent = Intent(this, PlaybackService::class.java)
        intent.action = PlaybackService.ACTION_UPDATE_EQUALIZER
        intent.putExtra("eq_enabled", enabled)
        intent.putExtra("eq_levels", levels.toIntArray())
        intent.putExtra("bass_strength", bass)
        intent.putExtra("virtualizer_strength", virtualizer)
        startService(intent)
    }

    private fun loadEqualizerProfiles(): Map<String, List<Int>> {
        val stored = getSharedPreferences("pure_music_player", MODE_PRIVATE)
            .getString("eq_profiles", "{}") ?: "{}"
        return try {
            val json = JSONObject(stored)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val array = json.optJSONArray(name) ?: JSONArray()
                    val values = buildList {
                        for (i in 0 until array.length()) add(array.optInt(i))
                    }
                    if (values.size == 10) put(name, values.map { it.coerceIn(-12, 12) })
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveEqualizerProfiles(profiles: Map<String, List<Int>>) {
        val json = JSONObject()
        profiles.forEach { (name, values) ->
            val array = JSONArray()
            values.forEach { array.put(it) }
            json.put(name, array)
        }
        getSharedPreferences("pure_music_player", MODE_PRIVATE).edit()
            .putString("eq_profiles", json.toString())
            .apply()
    }

    private fun loadFavorites(): Set<Long> {
        val stored = getSharedPreferences(
            "pure_music_player",
            MODE_PRIVATE
        ).getString("favorites", "[]") ?: "[]"

        return try {
            val array = JSONArray(stored)

            buildSet {
                for (i in 0 until array.length()) {
                    add(array.optLong(i))
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun saveFavorites(favorites: Set<Long>) {
        val array = JSONArray()
        favorites.forEach { array.put(it) }

        getSharedPreferences("pure_music_player", MODE_PRIVATE)
            .edit()
            .putString("favorites", array.toString())
            .apply()
    }

    private fun loadPlaylists(): Map<String, List<Long>> {
        val stored = getSharedPreferences(
            "pure_music_player",
            MODE_PRIVATE
        ).getString("playlists", "{}") ?: "{}"

        return try {
            val json = JSONObject(stored)

            buildMap {
                val keys = json.keys()

                while (keys.hasNext()) {
                    val name = keys.next()
                    val array = json.optJSONArray(name) ?: JSONArray()

                    put(
                        name,
                        buildList {
                            for (i in 0 until array.length()) {
                                add(array.optLong(i))
                            }
                        }
                    )
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun savePlaylists(playlists: Map<String, List<Long>>) {
        val json = JSONObject()

        playlists.forEach { (name, ids) ->
            val array = JSONArray()
            ids.forEach { array.put(it) }
            json.put(name, array)
        }

        getSharedPreferences("pure_music_player", MODE_PRIVATE)
            .edit()
            .putString("playlists", json.toString())
            .apply()
    }

    private fun loadTracks(): List<Track> {
        if (ContextCompat.checkSelfPermission(this, permission) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        val result = mutableListOf<Track>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        // Keep the proven audio query minimal for better compatibility with
        // OEM MediaStore providers. Album names are loaded separately below.
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DURATION
        ).apply {
            if (Build.VERSION.SDK_INT >= 29) add(MediaStore.Audio.Media.RELATIVE_PATH)
            else add(MediaStore.Audio.Media.DATA)
        }.toTypedArray()

        try {
            contentResolver.query(
                collection,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val folderColumn = cursor.getColumnIndex(
                    if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH
                    else MediaStore.Audio.Media.DATA
                )

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val artist = cursor.getString(artistColumn)
                        ?.takeUnless { it.isBlank() || it == "<unknown>" }
                        ?: "Неизвестный исполнитель"

                    result += Track(
                        id = id,
                        title = cursor.getString(titleColumn)
                            ?.takeUnless { it.isBlank() }
                            ?: "Без названия",
                        artist = artist,
                        uri = ContentUris.withAppendedId(collection, id),
                        albumId = cursor.getLong(albumColumn),
                        album = "Неизвестный альбом",
                        dateAdded = cursor.getLong(dateAddedColumn),
                        durationMs = cursor.getLong(durationColumn).coerceAtLeast(0L),
                        folderPath = if (folderColumn >= 0) {
                            val rawPath = cursor.getString(folderColumn).orEmpty()
                            if (Build.VERSION.SDK_INT >= 29) rawPath.trimEnd('/').ifBlank { "Музыка" }
                            else rawPath.substringBeforeLast('/', "Музыка").ifBlank { "Музыка" }
                        } else "Музыка"
                    )
                }
            }
        } catch (error: Exception) {
            android.util.Log.e("PureMusicPlayer", "Не удалось прочитать MediaStore audio", error)
            return emptyList()
        }

        // Read album names in a separate query. If an OEM provider does not
        // expose the Albums collection correctly, tracks still remain visible.
        try {
            val albumNames = mutableMapOf<Long, String>()
            val albumProjection = arrayOf(
                MediaStore.Audio.Albums._ID,
                MediaStore.Audio.Albums.ALBUM
            )
            contentResolver.query(
                MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                albumProjection,
                null,
                null,
                "${MediaStore.Audio.Albums.ALBUM} ASC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Albums._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Albums.ALBUM)
                while (cursor.moveToNext()) {
                    val albumId = cursor.getLong(idColumn)
                    val albumName = cursor.getString(nameColumn)
                        ?.takeUnless { it.isBlank() || it == "<unknown>" }
                        ?: "Неизвестный альбом"
                    albumNames[albumId] = albumName
                }
            }

            for (index in result.indices) {
                val track = result[index]
                result[index] = track.copy(
                    album = albumNames[track.albumId] ?: "Неизвестный альбом"
                )
            }
        } catch (error: Exception) {
            android.util.Log.w("PureMusicPlayer", "Не удалось прочитать названия альбомов", error)
        }

        return result
    }

    private fun time(milliseconds: Long): String {
        val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(seconds / 60L, seconds % 60L)
    }

    override fun onDestroy() {
        controllerFuture?.let {
            MediaController.releaseFuture(it)
        }

        controllerFuture = null
        super.onDestroy()
    }
}


@Composable
private fun PlayerBottomNavigation(
    selectedTab: Int,
    accent: Color,
    mutedText: Color,
    panel: Color,
    panelRaised: Color,
    isGlassTheme: Boolean,
    isCompactLandscape: Boolean,
    modifier: Modifier = Modifier,
    onNavigate: (Int) -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth(0.92f)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .then(glassPanelModifier(panel, 18.dp, isGlassTheme))
            .border(
                width = 1.dp,
                color = panelRaised,
                shape = RoundedCornerShape(18.dp)
            )
            .padding(
                top = if (isCompactLandscape) 2.dp else 5.dp,
                bottom = if (isCompactLandscape) 2.dp else 6.dp
            ),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val navItems = listOf(
            Triple("⌂", "Главная", 0),
            Triple("♫", "Музыка", 1),
            Triple("≋", "Звук", 3),
            Triple("⚙", "Настройки", 4)
        )
        navItems.forEach { (symbol, label, index) ->
            val selected = selectedTab == index
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onNavigate(index) }
                    .padding(vertical = if (isCompactLandscape) 1.dp else 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isCompactLandscape) 24.dp else 32.dp)
                        .then(
                            if (selected) Modifier.background(
                                accent.copy(alpha = 0.12f),
                                RoundedCornerShape(11.dp)
                            ) else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = symbol,
                        color = if (selected) accent else mutedText,
                        fontSize = if (isCompactLandscape) 15.sp else 18.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = label,
                    color = if (selected) accent else mutedText,
                    fontSize = if (isCompactLandscape) 7.sp else 9.sp,
                    maxLines = 1
                )
                if (selected) {
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .background(accent, RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun PremiumSpectrum(isPlaying: Boolean) {
    val transition = rememberInfiniteTransition(label = "premium_spectrum")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spectrum_phase"
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
    ) {
        val barCount = 54
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(1.dp.toPx())
        val maxHeight = size.height * 0.78f

        for (index in 0 until barCount) {
            val wave = abs(sin(phase + index * 0.38f)).toFloat()
            val detail = abs(sin(phase * 1.55f + index * 0.77f)).toFloat()
            val level = if (isPlaying) {
                0.10f + wave * 0.48f + detail * 0.20f
            } else {
                0.10f + abs(sin(index * 0.63f)).toFloat() * 0.12f
            }
            // During rotation Compose can briefly measure this Canvas at 0 px height.
            // Keep the clamp bounds valid even when maxHeight is smaller than 2.dp.
            val minBarHeight = minOf(2.dp.toPx(), maxHeight)
            val barHeight = (maxHeight * level).coerceIn(minBarHeight, maxHeight)
            val x = index * (barWidth + gap)
            val y = (size.height - barHeight) / 2f
            val alpha = if (isPlaying) 0.48f + wave * 0.38f else 0.34f

            drawRoundRect(
                color = Accent.copy(alpha = alpha),
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}


@Composable
private fun AvMonogram(size: androidx.compose.ui.unit.Dp = 34.dp) {
    Image(
        painter = painterResource(id = R.drawable.av_monogram_transparent),
        contentDescription = "Золотой декоративный вензель",
        modifier = Modifier.size(size * 1.35f),
        contentScale = ContentScale.Fit
    )
}


@Composable
private fun SquareLibraryTile(
    title: String,
    subtitle: String,
    albumId: Long,
    themeSurface: Color,
    glass: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .then(if (glass) Modifier.border(1.dp, Color.White.copy(alpha = 0.32f), shape) else Modifier.border(1.dp, Color(0xFFD6B878), shape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.BottomStart
    ) {
        AlbumCover(albumId = albumId, modifier = Modifier.fillMaxSize(), themeSurface = themeSurface)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                .padding(horizontal = 9.dp, vertical = 8.dp)
        ) {
            Column {
                Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 9.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
