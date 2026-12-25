package tv.own.owntv.player

import android.content.Context
import android.graphics.Bitmap
import okhttp3.OkHttpClient
import tv.own.owntv.core.files.AudioDetails
import tv.own.owntv.core.files.AudioLyrics
import tv.own.owntv.core.files.AudioTags

/*
 * What every audio screen (the TV's HUD and top-bar bar, the phone's player) shows for the track now
 * playing, in one lookup order: the file itself and the files beside it, then the free online
 * services when their setting is on. [http] is the app's shared client, so the online lookups follow
 * the user's proxy and DNS.
 */

suspend fun audioTags(context: Context, meta: MediaMeta): AudioTags? =
    meta.localFile?.let { AudioDetails.tags(context, it) }

suspend fun audioArtwork(context: Context, meta: MediaMeta, tags: AudioTags?, online: Boolean, http: OkHttpClient): Bitmap? =
    tags?.let { AudioDetails.artwork(context, it, meta.sidecar(meta.audioCoverFile), online, http) }

suspend fun audioLyrics(context: Context, meta: MediaMeta, tags: AudioTags?, online: Boolean, http: OkHttpClient): AudioLyrics? {
    val file = meta.localFile ?: return null
    return tags?.let { AudioDetails.lyrics(context, file, it, meta.sidecar(meta.audioLyricsFile), online, http) }
}

/** Temporary shim kept until Step 22 migrates mobile/. */
suspend fun OwnTVPlayer.audioTags(meta: MediaMeta): AudioTags? = audioTags(appContext, meta)

/** Temporary shim kept until Step 22 migrates mobile/. */
suspend fun OwnTVPlayer.audioArtwork(meta: MediaMeta, tags: AudioTags?, online: Boolean, http: OkHttpClient): Bitmap? =
    audioArtwork(appContext, meta, tags, online, http)

/** Temporary shim kept until Step 22 migrates mobile/. */
suspend fun OwnTVPlayer.audioLyrics(meta: MediaMeta, tags: AudioTags?, online: Boolean, http: OkHttpClient): AudioLyrics? =
    audioLyrics(appContext, meta, tags, online, http)

/** [location] readable on this device: itself, or a server file's local copy. */
private suspend fun MediaMeta.sidecar(location: String?): String? =
    location?.let { fetchSidecar?.invoke(it) ?: it.takeUnless { fetchSidecar != null } }
