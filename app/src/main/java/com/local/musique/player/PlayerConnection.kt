package com.local.musique.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.local.musique.data.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NowPlaying(
    val uri: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false
)

data class QueueItem(val title: String, val artist: String)
data class QueueState(val items: List<QueueItem> = emptyList(), val current: Int = -1)

/** Pont entre l'UI et le service de lecture. */
class PlayerConnection(context: Context) {
    private val future = MediaController.Builder(
        context, SessionToken(context, ComponentName(context, PlaybackService::class.java))
    ).buildAsync()
    private var controller: MediaController? = null

    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state
    private val _queue = MutableStateFlow(QueueState())
    val queue: StateFlow<QueueState> = _queue

    init {
        future.addListener({
            val c = future.get()
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events){
                    publish(player)
                    if(events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)){
                        publishQueue(player)
                    }
                }
            })
            publish(c)
            publishQueue(c)
        }, ContextCompat.getMainExecutor(context))
    }

    private fun publish(p: Player) {
        val md = p.currentMediaItem?.mediaMetadata
        _state.value = NowPlaying(
            uri = p.currentMediaItem?.mediaId,
            title = md?.title?.toString(),
            artist = md?.artist?.toString(),
            album = md?.albumTitle?.toString(),
            isPlaying = p.isPlaying,
            durationMs = p.duration.coerceAtLeast(0L),
            hasNext = p.hasPreviousMediaItem(),
            hasPrevious = p.hasPreviousMediaItem()
        )
    }

    /** Joue la liste à partir de l'index choisi. */
    fun play(tracks: List<Track>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(tracks.map { it.toMediaItem() }, index, 0L)
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun position(): Long = controller?.currentPosition ?: 0L
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }

    private fun publishQueue(p: Player) {
        _queue.value = QueueState(
            items = List(p.mediaItemCount) { i ->
                val md = p.getMediaItemAt(i).mediaMetadata
                QueueItem(md.title?.toString().orEmpty(), md.artist?.toString().orEmpty())
            },
            current = p.currentMediaItemIndex
        )
    }

    /** Insère juste après le titre en cours (ou lance la lecture si la file est vide). */
    fun playNext(tracks: List<Track>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(tracks, 0); return }
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map { it.toMediaItem() })
    }

    /** Ajoute à la fin de la file. */
    fun addToQueue(tracks: List<Track>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(tracks, 0); return }
        c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun jumpTo(index: Int) { controller?.let { it.seekToDefaultPosition(index); it.play() } }
    fun removeAt(index: Int) { controller?.removeMediaItem(index) }
    fun moveItem(from: Int, to: Int) { controller?.moveMediaItem(from, to) }

    fun release() {
        MediaController.releaseFuture(future)
        controller = null
    }
}

fun Track.toMediaItem() = MediaItem.Builder()
    .setMediaId(uri)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(android.net.Uri.parse(uri))
            .build()
    )
    .build()