package com.local.musique.scanner

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore.Audio.Media
import com.local.musique.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreScanner(private val context: Context) {

    suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val proj = arrayOf(
            Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ARTIST,
            Media.DISC_NUMBER, Media.CD_TRACK_NUMBER, Media.DURATION,
            Media.MIME_TYPE, Media.BITRATE, Media.DATE_ADDED
        )
        val out = mutableListOf<Track>()
        context.contentResolver.query(
            Media.EXTERNAL_CONTENT_URI, proj, "${Media.IS_MUSIC} != 0", null, null
        )?.use { c ->
            val id = c.getColumnIndexOrThrow(Media._ID)
            val title = c.getColumnIndexOrThrow(Media.TITLE)
            val artist = c.getColumnIndexOrThrow(Media.ARTIST)
            val album = c.getColumnIndexOrThrow(Media.ALBUM)
            val albumArtist = c.getColumnIndexOrThrow(Media.ALBUM_ARTIST)
            val disc = c.getColumnIndexOrThrow(Media.DISC_NUMBER)
            val trk = c.getColumnIndexOrThrow(Media.CD_TRACK_NUMBER)
            val dur = c.getColumnIndexOrThrow(Media.DURATION)
            val mime = c.getColumnIndexOrThrow(Media.MIME_TYPE)
            val br = c.getColumnIndexOrThrow(Media.BITRATE)
            val added = c.getColumnIndexOrThrow(Media.DATE_ADDED)

            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, c.getLong(id))
                out += Track(
                    uri = uri.toString(),
                    title = c.getString(title) ?: "Sans titre",
                    artist = c.getString(artist).clean("Artiste inconnu"),
                    album = c.getString(album).clean("Album inconnu"),
                    albumArtist = c.getString(albumArtist),
                    discNumber = c.getString(disc).leadingInt(1),
                    trackNumber = c.getString(trk).leadingInt(0),
                    durationMs = c.getLong(dur),
                    mimeType = c.getString(mime),
                    bitrate = if (c.isNull(br)) null else c.getInt(br),
                    sampleRate = null, // via les tags, plus tard
                    dateAdded = c.getLong(added)
                )
            }
        }
        out
    }
    private fun String?.clean(default: String) =
        if(isNullOrBlank() || this == "<unknow>") default else this

    private fun String?.leadingInt(default: Int) =
        this?.takeWhile { it.isDigit() }?.toIntOrNull() ?: default
}
