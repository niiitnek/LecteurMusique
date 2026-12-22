package com.local.musique.player

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.local.musique.data.AppDatabase
import com.local.musique.data.PlaybackState
import kotlinx.coroutines.*
import androidx.media3.common.util.UnstableApi

/** Possède le player. Sauvegarde et restaure la file, le titre et la position. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val db by lazy { AppDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // pause si casque débranché
            .build()

        // Sauvegarde à chaque changement important
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_POSITION_DISCONTINUITY
                    )
                ) save(p)
            }
        })
        session = MediaSession.Builder(this, player).setBitmapLoader(CoverBitmapLoader(this)).build()

        scope.launch { restore(player) }
        // Et toutes les 10 s pendant la lecture (position)
        scope.launch {
            while (isActive) {
                delay(10_000)
                if (player.isPlaying) save(player)
            }
        }
    }

    private fun save(p: Player, blocking: Boolean = false) {
        if (p.mediaItemCount == 0) return
        val state = PlaybackState(
            queueUris = (0 until p.mediaItemCount).joinToString("\n") { p.getMediaItemAt(it).mediaId },
            index = p.currentMediaItemIndex,
            positionMs = p.currentPosition
        )
        val dao = db.playbackStateDao()
        if (blocking) runBlocking(Dispatchers.IO) { dao.save(state) }
        else scope.launch(Dispatchers.IO) { dao.save(state) }
    }

    /** Recharge la file en pause, à la position sauvegardée. */
    private suspend fun restore(player: ExoPlayer) {
        val state = withContext(Dispatchers.IO) { db.playbackStateDao().get() } ?: return
        val uris = state.queueUris.split('\n').filter { it.isNotEmpty() }
        if (uris.isEmpty()) return
        val byUri = withContext(Dispatchers.IO) {
            uris.chunked(500).flatMap { db.trackDao().getByUris(it) }.associateBy { it.uri }
        }
        val items = uris.mapNotNull { byUri[it]?.toMediaItem() }
        if (items.isEmpty() || player.mediaItemCount > 0) return

        // Fichiers supprimés depuis : on les saute et on recale l'index
        val currentKept = uris.getOrNull(state.index)?.let { byUri.containsKey(it) } ?: false
        val index = uris.take(state.index).count { byUri.containsKey(it) }.coerceIn(0, items.lastIndex)
        player.setMediaItems(items, index, if (currentKept) state.positionMs else 0L)
        player.prepare() // prêt, mais sans lancer la lecture
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            save(player, blocking = true)
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }
}