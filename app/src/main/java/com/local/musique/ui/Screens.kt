package com.local.musique.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.musique.data.Playlist
import com.local.musique.data.PlaylistDao
import com.local.musique.data.PlaylistSummary
import com.local.musique.data.Track
import com.local.musique.player.NowPlaying
import com.local.musique.player.PlayerConnection
import com.local.musique.player.QueueState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/** Accès aux playlists pour tous les écrans (fourni par MainActivity). */
val LocalPlaylistDao = staticCompositionLocalOf<PlaylistDao> { error("PlaylistDao non fourni") }

// ---------- Données regroupées ----------

data class AlbumGroup(val name: String, val artist: String, val tracks: List<Track>)
data class ArtistGroup(val name: String, val tracks: List<Track>, val albums: List<AlbumGroup>)

/** Regroupe par album ; pistes triées disque, piste, titre. */
fun groupAlbums(tracks: List<Track>): List<AlbumGroup> =
    tracks.groupBy { it.album to it.albumArtist.orEmpty() }
        .map { (key, list) ->
            val artists = list.map { it.artist }.distinct()
            AlbumGroup(
                name = key.first,
                artist = key.second.ifBlank { if (artists.size == 1) artists[0] else "Artistes variés" },
                tracks = list.sortedWith(
                    compareBy<Track>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() })
                )
            )
        }
        .sortedBy { it.name.lowercase() }

fun groupArtists(tracks: List<Track>): List<ArtistGroup> =
    tracks.groupBy { it.artist }
        .map { (name, list) -> ArtistGroup(name, list, groupAlbums(list)) }
        .sortedBy { it.name.lowercase() }

// ---------- Recherche ----------

private val accents = Regex("\\p{InCombiningDiacriticalMarks}+")

/** Minuscules, sans accents : sert à chercher. */
fun norm(s: String): String =
    accents.replace(java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD), "")
        .lowercase().trim()

/** Tous les mots de la recherche doivent apparaître dans le texte. */
fun matches(text: String, query: String): Boolean {
    val terms = norm(query).split(' ').filter { it.isNotEmpty() }
    if (terms.isEmpty()) return true
    val h = norm(text)
    return terms.all { h.contains(it) }
}

/** Titres filtrés, classés par pertinence : titre, puis artiste, puis album. */
fun List<Track>.matching(query: String): List<Track> {
    val q = norm(query)
    if (q.isEmpty()) return this
    return mapNotNull { t ->
        val rank = when {
            norm(t.title).startsWith(q) -> 0
            matches(t.title, query) -> 1
            matches(t.artist, query) -> 2
            matches("${t.title} ${t.artist} ${t.album}", query) -> 3
            else -> null
        }
        rank?.let { it to t }
    }.sortedWith(
        compareBy<Pair<Int, Track>>({ it.first }, { norm(it.second.title) })
    ).map { it.second }
}

// ---------- Utilitaires ----------

fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

private fun toast(ctx: Context, msg: String) =
    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    title: String,
    sub: String,
    lead: String? = null,
    cover: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (lead != null) {
            Text(lead, Modifier.width(44.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if(cover != null){
            CoverImage(cover, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                sub, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------- Dialogues ----------

@Composable
fun NameDialog(
    title: String,
    initial: String = "",
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nom") }) },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

/** Choisir une playlist (ou en créer une) pour y ajouter des titres. */
@Composable
fun AddToPlaylistDialog(uris: List<String>, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val dao = LocalPlaylistDao.current
    val scope = rememberCoroutineScope()
    val lists by dao.observeSummaries().collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        NameDialog(
            title = "Nouvelle playlist",
            confirmLabel = "Créer",
            onConfirm = { n ->
                scope.launch {
                    val id = dao.insert(Playlist(name = n))
                    dao.addTracks(id, uris)
                    onDone(n)
                }
            },
            onDismiss = { creating = false }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Ajouter à une playlist") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    lists.forEach { p ->
                        TextButton(
                            onClick = {
                                scope.launch {
                                    dao.addTracks(p.id, uris)
                                    onDone(p.name)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("${p.name} (${p.count})", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    TextButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("+ Nouvelle playlist")
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
        )
    }
}

/** Ligne de titre : toucher = lire ; appui long = menu (file, playlist, retirer). */
@Composable
fun TrackItem(
    track: Track,
    sub: String,
    player: PlayerConnection,
    lead: String? = null,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    Box {
        TrackRow(
            track.title, sub, lead,
            cover = if(lead == null) track.uri else null,
            onLongClick = { open = true }, onClick = onClick
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Lire ensuite") }, onClick = {
                open = false
                player.playNext(listOf(track))
                toast(ctx, "Lecture ensuite")
            })
            DropdownMenuItem(text = { Text("Ajouter à la file") }, onClick = {
                open = false
                player.addToQueue(listOf(track))
                toast(ctx, "Ajouté à la file")
            })
            DropdownMenuItem(text = { Text("Ajouter à une playlist") }, onClick = {
                open = false
                picker = true
            })
            if (onRemove != null) {
                DropdownMenuItem(text = { Text("Retirer de la playlist") }, onClick = {
                    open = false
                    onRemove()
                })
            }
        }
    }
    if (picker) {
        AddToPlaylistDialog(
            uris = listOf(track.uri),
            onDone = { n -> picker = false; toast(ctx, "Ajouté à $n") },
            onDismiss = { picker = false }
        )
    }
}

@Composable
private fun QueueButtons(tracks: List<Track>, player: PlayerConnection) {
    val ctx = LocalContext.current
    var picker by remember { mutableStateOf(false) }
    TextButton(onClick = { player.playNext(tracks); toast(ctx, "Lecture ensuite") }) { Text("Ensuite") }
    TextButton(onClick = { player.addToQueue(tracks); toast(ctx, "Ajouté à la file") }) { Text("À la file") }
    TextButton(onClick = { picker = true }) { Text("Playlist") }
    if (picker) {
        AddToPlaylistDialog(
            uris = tracks.map { it.uri },
            onDone = { n -> picker = false; toast(ctx, "Ajouté à $n") },
            onDismiss = { picker = false }
        )
    }
}

// ---------- Onglets ----------

@Composable
fun TitlesTab(tracks: List<Track>, player: PlayerConnection, onPlay: (Int) -> Unit) {
    LazyColumn {
        itemsIndexed(tracks, key = { _, t -> t.uri }) { i, t ->
            TrackItem(t, "${t.artist} · ${t.album}", player) { onPlay(i) }
        }
    }
}

@Composable
fun AlbumsTab(albums: List<AlbumGroup>, onOpen: (AlbumGroup) -> Unit) {
    LazyColumn {
        items(albums) { a ->
            TrackRow(a.name, "${a.artist} · ${a.tracks.size} titres",
                     cover = a.tracks.first().uri) { onOpen(a) }
        }
    }
}

@Composable
fun ArtistsTab(artists: List<ArtistGroup>, onOpen: (ArtistGroup) -> Unit) {
    LazyColumn {
        items(artists) { a ->
            TrackRow(a.name, "${a.albums.size} albums · ${a.tracks.size} titres") { onOpen(a) }
        }
    }
}

@Composable
fun PlaylistsTab(query: String, onOpen: (PlaylistSummary) -> Unit) {
    val dao = LocalPlaylistDao.current
    val scope = rememberCoroutineScope()
    val all by dao.observeSummaries().collectAsStateWithLifecycle(emptyList())
    val lists = remember(all, query) { all.filter { matches(it.name, query) } }
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        NameDialog(
            title = "Nouvelle playlist",
            confirmLabel = "Créer",
            onConfirm = { n -> scope.launch { dao.insert(Playlist(name = n)) }; creating = false },
            onDismiss = { creating = false }
        )
    }
    LazyColumn {
        item {
            TextButton(onClick = { creating = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("+ Nouvelle playlist")
            }
        }
        items(lists) { p -> TrackRow(p.name, "${p.count} titres") { onOpen(p) } }
    }
}

// ---------- Détails ----------

@Composable
fun AlbumDetail(album: AlbumGroup, player: PlayerConnection, onPlay: (List<Track>, Int) -> Unit) {
    val multiDisc = album.tracks.map { it.discNumber }.distinct().size > 1
    LazyColumn {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(album.name, style = MaterialTheme.typography.headlineSmall)
                Text("${album.artist} · ${album.tracks.size} titres")
                CoverImage(album.tracks.first().uri, Modifier.size(180.dp), px = 512, corner = 12.dp)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { onPlay(album.tracks, 0) }) { Text("Tout lire") }
                Row(verticalAlignment = Alignment.CenterVertically) { QueueButtons(album.tracks, player) }
            }
        }
        itemsIndexed(album.tracks) { i, t ->
            val n = if (t.trackNumber > 0) t.trackNumber.toString() else "–"
            TrackItem(t, fmt(t.durationMs), player, lead = if (multiDisc) "${t.discNumber}.$n" else n) {
                onPlay(album.tracks, i)
            }
        }
    }
}

@Composable
fun ArtistDetail(
    artist: ArtistGroup,
    player: PlayerConnection,
    onOpenAlbum: (AlbumGroup) -> Unit,
    onPlay: (List<Track>, Int) -> Unit
) {
    val all = remember(artist) { artist.albums.flatMap { it.tracks } }
    LazyColumn {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(artist.name, style = MaterialTheme.typography.headlineSmall)
                Text("${artist.albums.size} albums · ${artist.tracks.size} titres")
                Spacer(Modifier.height(8.dp))
                Button(onClick = { onPlay(all, 0) }) { Text("Tout lire") }
                Row(verticalAlignment = Alignment.CenterVertically) { QueueButtons(all, player) }
            }
        }
        items(artist.albums) { a ->
            TrackRow(a.name, "${a.tracks.size} titres", cover = a.tracks.first().uri)
            { onOpenAlbum(a) }
        }
    }
}

@Composable
fun PlaylistDetail(
    playlist: PlaylistSummary,
    player: PlayerConnection,
    onPlay: (List<Track>, Int) -> Unit,
    onGone: () -> Unit
) {
    val dao = LocalPlaylistDao.current
    val scope = rememberCoroutineScope()
    val name by dao.observeName(playlist.id).collectAsStateWithLifecycle(playlist.name)
    val entries by dao.observeEntries(playlist.id).collectAsStateWithLifecycle(emptyList())
    val tracks = remember(entries) { entries.map { it.track } }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    if (renaming) {
        NameDialog(
            title = "Renommer",
            initial = name.orEmpty(),
            confirmLabel = "OK",
            onConfirm = { n -> scope.launch { dao.rename(playlist.id, n) }; renaming = false },
            onDismiss = { renaming = false }
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Supprimer la playlist ?") },
            text = { Text(name.orEmpty()) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    scope.launch {
                        dao.delete(playlist.id)
                        onGone()
                    }
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Annuler") } }
        )
    }

    LazyColumn {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(name.orEmpty(), style = MaterialTheme.typography.headlineSmall)
                Text("${entries.size} titres")
                Spacer(Modifier.height(8.dp))
                Button(onClick = { onPlay(tracks, 0) }, enabled = tracks.isNotEmpty()) { Text("Tout lire") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { renaming = true }) { Text("Renommer") }
                    TextButton(onClick = { deleting = true }) { Text("Supprimer") }
                }
                if (tracks.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) { QueueButtons(tracks, player) }
                }
            }
        }
        if (entries.isEmpty()) {
            item { Text("Playlist vide : appui long sur un titre → Ajouter à une playlist", Modifier.padding(16.dp)) }
        }
        itemsIndexed(entries, key = { _, e -> e.position }) { i, e ->
            TrackItem(
                e.track, "${e.track.artist} · ${e.track.album}", player,
                onRemove = { scope.launch { dao.removeAt(playlist.id, e.position) } }
            ) { onPlay(tracks, i) }
        }
    }
}

// ---------- Lecteur ----------

@Composable
fun MiniPlayer(now: NowPlaying, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(now.uri, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(now.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                now.artist.orEmpty(), style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onToggle) { Text(if (now.isPlaying) "Pause" else "Lecture") }
    }
}

/** Panneau « verre » : fond clair translucide et liseré fin. Sans effet si `glass` est faux. */
@Composable
private fun GlassPanel(glass: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (glass) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier.clip(shape)
                .background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
fun NowPlayingScreen(
    now: NowPlaying,
    player: PlayerConnection,
    onClose: () -> Unit,
    onQueue: () -> Unit,
    style: PlayerStyle = PlayerStyle.SOLID
) {
    val ctx = LocalContext.current
    var pos by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    var bg by remember { mutableStateOf<Bitmap?>(null) }

    val overImage = style != PlayerStyle.SOLID
    val glass = style == PlayerStyle.GLASS

    // Pochette en grand pour le fond (l'ancienne reste affichée jusqu'au chargement de la nouvelle)
    LaunchedEffect(now.uri, style) {
        val u = now.uri
        bg = if (!overImage || u == null) null else CoverCache.load(ctx, u, 600)
    }
    LaunchedEffect(now.title, now.isPlaying) {
        while (true) {
            if (!dragging) pos = player.position()
            delay(500)
        }
    }
    val max = maxOf(now.durationMs, 1L).toFloat()
    val value = (if (dragging) drag else pos.toFloat()).coerceIn(0f, max)

    // Sur une image : thème sombre local et texte blanc, pour rester lisible
    val outer = MaterialTheme.colorScheme
    MaterialTheme(colorScheme = if (overImage) darkColorScheme() else outer) {
        Surface(
            color = if (overImage) Color.Black else outer.surface,
            contentColor = if (overImage) Color.White else outer.onSurface,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                if (overImage) {
                    Crossfade(targetState = bg, animationSpec = tween(800), label = "playerBg") { b ->
                        if (b != null) {
                            Image(
                                bitmap = b.asImageBitmap(), contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().blur(48.dp, BlurredEdgeTreatment.Unbounded)
                            )
                        } else {
                            Box(Modifier.fillMaxSize().background(Color(0xFF1C1C22)))
                        }
                    }
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) // voile de lisibilité
                }
                Column(
                    Modifier.fillMaxSize().systemBarsPadding()
                        .verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onClose) { Text("Fermer") }
                        TextButton(onClick = onQueue) { Text("File d'attente") }
                    }
                    CoverImage(
                        now.uri, Modifier.fillMaxWidth(0.8f).aspectRatio(1f),
                        px = 600, corner = 16.dp
                    )
                    Spacer(Modifier.height(16.dp))
                    GlassPanel(glass, Modifier.fillMaxWidth()) {
                        Text(
                            now.title.orEmpty(), style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center, maxLines = 2
                        )
                        Text(
                            "${now.artist.orEmpty()} · ${now.album.orEmpty()}",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center, maxLines = 2
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    GlassPanel(glass, Modifier.fillMaxWidth()) {
                        Slider(
                            value = value,
                            onValueChange = { dragging = true; drag = it },
                            onValueChangeFinished = {
                                player.seekTo(drag.toLong()); pos = drag.toLong(); dragging = false
                            },
                            valueRange = 0f..max
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fmt(value.toLong()), style = MaterialTheme.typography.bodySmall)
                            Text(fmt(now.durationMs), style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { player.previous() }, enabled = now.hasPrevious) { Text("Précédent") }
                            Button(onClick = { player.togglePlay() }) { Text(if (now.isPlaying) "Pause" else "Lecture") }
                            TextButton(onClick = { player.next() }, enabled = now.hasNext) { Text("Suivant") }
                        }
                    }
                }
            }
        }
    }
}

// ---------- File d'attente ----------

@Composable
fun QueueScreen(queue: QueueState, player: PlayerConnection, onClose: () -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(queue.current) {
        if (queue.items.isNotEmpty()) listState.scrollToItem(queue.current.coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Retour") }
            Text(
                "File d'attente · ${queue.items.size}",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)
            )
        }
        if (queue.items.isEmpty()) {
            Text("File vide", Modifier.padding(16.dp))
        }
        LazyColumn(state = listState) {
            itemsIndexed(queue.items) { i, q ->
                var menu by remember { mutableStateOf(false) }
                val current = i == queue.current
                val accent = if (current) MaterialTheme.colorScheme.primary else Color.Unspecified
                Row(
                    Modifier.fillMaxWidth().clickable { player.jumpTo(i) }
                        .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (current) "►" else "${i + 1}", Modifier.width(36.dp),
                        color = if (current) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(Modifier.weight(1f)) {
                        Text(q.title, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            q.artist, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        TextButton(onClick = { menu = true }) { Text("⋮") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Monter") }, enabled = i > 0,
                                onClick = { menu = false; player.moveItem(i, i - 1) }
                            )
                            DropdownMenuItem(
                                text = { Text("Descendre") }, enabled = i < queue.items.size - 1,
                                onClick = { menu = false; player.moveItem(i, i + 1) }
                            )
                            DropdownMenuItem(
                                text = { Text("Retirer") },
                                onClick = { menu = false; player.removeAt(i) }
                            )
                        }
                    }
                }
            }
        }
    }
}