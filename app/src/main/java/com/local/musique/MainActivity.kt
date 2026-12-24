package com.local.musique

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.musique.data.AppDatabase
import com.local.musique.data.PlaylistSummary
import com.local.musique.data.TrackDao
import com.local.musique.player.PlayerConnection
import com.local.musique.scanner.MediaStoreScanner
import com.local.musique.ui.*
import com.local.musique.data.sync
import androidx.activity.SystemBarStyle

class MainActivity : ComponentActivity() {
    private lateinit var player: PlayerConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = AppDatabase.get(this)
        val dao = db.trackDao()
        val playlistDao = db.playlistDao()
        player = PlayerConnection(this)
        val settings = SettingsStore(this)
        setContent {
            val dark = isDarkTheme(settings.mode)
            // Icônes de la barre d'état adaptées au thème choisi
            DisposableEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(transparent, transparent) { dark },
                    navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { dark }
                )
                onDispose {}
            }
            MaterialTheme(colorScheme = appColorScheme(settings.mode, settings.accent)) {
                Surface(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalPlaylistDao provides playlistDao) {
                        Home(dao, player, settings)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

@Composable
fun Home(dao: TrackDao, player: PlayerConnection, settings: SettingsStore) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val tracks by dao.observeAll().collectAsStateWithLifecycle(emptyList())
    val now by player.state.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val albums = remember(tracks) { groupAlbums(tracks) }
    val artists = remember(tracks) { groupArtists(tracks) }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<AlbumGroup?>(null) }
    var artist by remember { mutableStateOf<ArtistGroup?>(null) }
    var playlist by remember { mutableStateOf<PlaylistSummary?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    var query by rememberSaveable { mutableStateOf("") }
    val shownTracks = remember(tracks, query) { tracks.matching(query) }
    val shownAlbums = remember(albums, query) { albums.filter { matches("${it.name} ${it.artist}", query) } }
    val shownArtists = remember(artists, query) { artists.filter { matches(it.name, query) } }

    LaunchedEffect(granted) {
        if (granted) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            dao.sync(MediaStoreScanner(ctx).scan())
        }
    }

    // Retour : file, lecteur, album, playlist, artiste
    BackHandler(enabled = showSettings || showQueue || showPlayer || album != null || playlist != null || artist != null) {
        when {
            showSettings -> showSettings = false
            showQueue -> showQueue = false
            showPlayer -> showPlayer = false
            album != null -> album = null
            playlist != null -> playlist = null
            else -> artist = null
        }
    }

    Column(
        Modifier.fillMaxSize()
            then(if (showPlayer && !showQueue) Modifier else Modifier.systemBarsPadding())
            .imePadding()
    ){
        when {
            !granted -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Accès à la musique requis")
                Spacer(Modifier.height(8.dp))
                Button(onClick = { launcher.launch(Manifest.permission.READ_MEDIA_AUDIO) }) {
                    Text("Autoriser")
                }
            }
            showSettings -> SettingsScreen(settings){ showSettings = false }

            showQueue -> QueueScreen(queue, player) { showQueue = false }

            showPlayer -> NowPlayingScreen(now, player, { showPlayer = false }, { showQueue = true }, settings.style)

            else -> {
                val a = album
                val ar = artist
                val pl = playlist
                val onTabs = a == null && ar == null && pl == null

                if (onTabs) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            placeholder = { Text("Rechercher") },
                            trailingIcon = {
                                if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("Effacer") }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showSettings = true }) { Text("Réglages") }
                    }
                }
                Box(Modifier.weight(1f)) {
                    when {
                        a != null -> AlbumDetail(a, player) { list, i -> player.play(list, i) }
                        pl != null -> PlaylistDetail(pl, player, { list, i -> player.play(list, i) }) {
                            playlist = null
                        }
                        ar != null -> ArtistDetail(ar, player, { album = it }) { list, i -> player.play(list, i) }
                        tab == 0 -> TitlesTab(shownTracks, player) { player.play(shownTracks, it) }
                        tab == 1 -> AlbumsTab(shownAlbums) { album = it }
                        tab == 2 -> ArtistsTab(shownArtists) { artist = it }
                        else -> PlaylistsTab(query) { playlist = it }
                    }
                    val empty = query.isNotBlank() && onTabs && when (tab) {
                        0 -> shownTracks.isEmpty()
                        1 -> shownAlbums.isEmpty()
                        2 -> shownArtists.isEmpty()
                        else -> false
                    }
                    if (empty) Text("Aucun résultat", Modifier.padding(16.dp))
                }
                if (now.title != null) {
                    MiniPlayer(now, { showPlayer = true }, { player.togglePlay() })
                }
                NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                    listOf("Titres", "Albums", "Artistes", "Playlists").forEachIndexed { i, label ->
                        NavigationBarItem(
                            selected = tab == i && onTabs,
                            onClick = { tab = i; album = null; artist = null; playlist = null },
                            icon = {},
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }
}