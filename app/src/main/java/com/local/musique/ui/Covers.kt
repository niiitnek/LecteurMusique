package com.local.musique.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import androidx.compose.ui.graphics.Color

/** Cache mémoire des pochettes (32 Mo) + mémorisation des titres sans pochette. */
object CoverCache {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val missing = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun key(uri: String, px: Int) = "$uri@$px"

    fun peek(uri: String?, px: Int): Bitmap? = uri?.let { cache.get(key(it, px)) }

    suspend fun load(ctx: Context, uri: String, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        val k = key(uri, px)
        cache.get(k)?.let { return@withContext it }
        if (k in missing) return@withContext null
        try {
            ctx.contentResolver.loadThumbnail(Uri.parse(uri), Size(px, px), null)
                .also { cache.put(k, it) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            missing.add(k)
            null
        }
    }

    private val palettes = java.util.concurrent.ConcurrentHashMap<String, List<Color>>()

    /** 4 couleurs de la pochette (vive, vive sombre, neutre, neutre sombre). */
    suspend fun colorsFor(ctx: Context, uri: String): List<Color>? {
        palettes[uri]?.let { return it }
        val bmp = load(ctx, uri, 192) ?: return null
        val colors = withContext(Dispatchers.Default) {
            // Palette lit les pixels : il lui faut un bitmap non « hardware »
            val src = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
            val p = Palette.from(src).maximumColorCount(24).generate()
            val dom = p.getDominantColor(0xFF444444.toInt())
            listOf(
                p.getVibrantColor(dom),
                p.getDarkVibrantColor(dom),
                p.getMutedColor(dom),
                p.getDarkMutedColor(dom)
            ).map { Color(tame(it)) }
        }
        palettes[uri] = colors
        return colors
    }

    /** Assombrit les couleurs très claires pour que le texte reste lisible. */
    private fun tame(argb: Int): Int =
        if (ColorUtils.calculateLuminance(argb) > 0.55)
            ColorUtils.blendARGB(argb, android.graphics.Color.BLACK, 0.4f)
        else argb
}

/** Pochette carrée ; affiche ♪ si le titre n'en a pas. La taille se donne via `modifier`. */
@Composable
fun CoverImage(uri: String?, modifier: Modifier = Modifier, px: Int = 192, corner: Dp = 8.dp) {
    val ctx = LocalContext.current
    var bmp by remember(uri) { mutableStateOf(CoverCache.peek(uri, px)) }
    LaunchedEffect(uri) {
        if (bmp == null && uri != null) bmp = CoverCache.load(ctx, uri, px)
    }
    Box(
        modifier.clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("♪", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}