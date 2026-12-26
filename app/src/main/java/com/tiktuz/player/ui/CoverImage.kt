package com.tiktuz.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest

@Composable
fun CoverImage(
    coverArtId: String?,
    coverUrl: String?,
    sizePx: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cacheKey = remember(coverArtId, sizePx) {
        if (coverArtId.isNullOrBlank()) null else "cover_${coverArtId}_$sizePx"
    }
    val request = remember(coverUrl, cacheKey) {
        ImageRequest.Builder(context)
            .data(coverUrl)
            .apply {
                if (cacheKey != null) {
                    memoryCacheKey(cacheKey)
                    diskCacheKey(cacheKey)
                }
            }
            .crossfade(false)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}
