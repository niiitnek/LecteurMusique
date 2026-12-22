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
import com.local.musique.data.TrackDao
import com.local.musique.player.PlayerConnection
import com.local.musique.scanner.MediaStoreScanner
import com.local.musique.ui.*

class MainActivity : ComponentActivity() {
    private lateinit var player: PlayerConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dao = AppDatabase.get(this).trackDao()
        player = PlayerConnection(this)
        val playlistDao = AppDatabase.get(this).playlistDao()
        setContent {
            val scheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalPlaylistDao provides playlistDao){ Home(dao, player) }}
            }
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

@Composable
fun Home(dao: TrackDao, player: PlayerConnection) {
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
    val albums = remember(tracks) { groupAlbums(tracks) }
    val artists = remember(tracks) { groupArtists(tracks) }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<AlbumGroup?>(null) }
    var artist by remember { mutableStateOf<ArtistGroup?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val shownTracks = remember(tracks, query) { tracks.matching(query) }
    val shownAlbums = remember(albums, query) { albums.filter { matches("${it.name} ${it.artist}", query) } }
    val shownArtists = remember(artists, query) { artists.filter { matches(it.name, query) } }
    val queue by player.queue.collectAsStateWithLifecycle()
    var showQueue by remember { mutableStateOf(false) }

    LaunchedEffect(granted) {
        if (granted) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            dao.upsertAll(MediaStoreScanner(ctx).scan())
        }
    }

    // Retour : lecteur, puis album, puis artiste
    BackHandler(enabled = showQueue || showPlayer || album != null || artist != null) {
        when {
            showQueue -> showQueue = false
            showPlayer -> showPlayer = false
            album != null -> album = null
            else -> artist = null
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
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

            showQueue -> QueueScreen(queue,player){ showQueue = false }
            showPlayer -> NowPlayingScreen(now, player,{ showPlayer = false }, {showQueue = true})

            else -> {
                val a = album
                val ar = artist
                if (a == null && ar == null) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Rechercher") },
                        trailingIcon = {
                            if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("Effacer") }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                Box(Modifier.weight(1f)) {
                    when {
                        a != null -> AlbumDetail(a, player) { list, i -> player.play(list, i) }
                        ar != null -> ArtistDetail(ar, player, { album = it }) { list, i -> player.play(list, i) }
                        tab == 0 -> TitlesTab(shownTracks, player) { player.play(shownTracks, it) }
                        tab == 1 -> AlbumsTab(shownAlbums) { album = it }
                        else -> ArtistsTab(shownArtists) { artist = it }
                    }
                    val empty = query.isNotBlank() && a == null && ar == null && when (tab) {
                        0 -> shownTracks.isEmpty()
                        1 -> shownAlbums.isEmpty()
                        else -> shownArtists.isEmpty()
                    }
                    if (empty) Text("Aucun résultat", Modifier.padding(16.dp))
                }
                if (now.title != null) {
                    MiniPlayer(now, { showPlayer = true }, { player.togglePlay() })
                }
                NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                    listOf("Titres", "Albums", "Artistes").forEachIndexed { i, label ->
                        NavigationBarItem(
                            selected = tab == i && album == null && artist == null,
                            onClick = { tab = i; album = null; artist = null },
                            icon = {},
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }
}