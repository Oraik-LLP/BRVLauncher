package com.oraik.brv

import android.content.*
import android.app.Activity
import android.graphics.*
import android.media.*
import android.media.session.*
import android.net.Uri
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.oraik.vinylz.Rules

// Session access only. Do not inspect, forward or save notifications.
class Sessions : NotificationListenerService()

class Playback(private val host: Activity, private val prefs: SharedPreferences, private val onChanged: () -> Unit) {
    private val manager = host.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(host, Sessions::class.java)
    var controller: MediaController? = null
    var info: MediaMetadata? = null
    var state: PlaybackState? = null
    val factory = FactoryMusic(host) { syncArtwork() }
    private val useFactory get() = factory.available && (factory.playing || (factory.title != null && state?.state != PlaybackState.STATE_PLAYING))
    val title get() = if (useFactory) factory.title else info?.description?.title?.toString()
    val artist get() = if (useFactory) factory.artist else info?.description?.subtitle?.toString()
    val source get() = when {
        useFactory -> "Factory BT Music"
        controller != null -> "Android media session"
        factory.available -> "Waiting for factory Bluetooth"
        !access -> "Music access is off"
        else -> "No active media session"
    }
    val artwork get() = cover
    val artworkStatus get() = when {
        cover != null -> "Cover available"
        useFactory -> "Factory Bluetooth exposes track text here. Try online cover search."
        !access -> "Enable Android media access to read cover art from media sessions."
        else -> "The current media session has supplied no cover."
    }
    val albumTone get() = tint
    val playing get() = if (useFactory) factory.playing else state?.state == PlaybackState.STATE_PLAYING
    val duration get() = if (useFactory) 0L else info?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val position get() = if (useFactory) -1L else state?.let {
        if (it.position < 0) -1L else Rules.position(it.position,it.lastPositionUpdateTime,
            SystemClock.elapsedRealtime(),it.playbackSpeed,playing,duration)
    } ?: -1L
    var access = false
    var cover: Bitmap? = null
    var tint: Int? = null
    private val events = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = update(metadata)
        override fun onPlaybackStateChanged(value: PlaybackState?) {
            state = value
            syncArtwork()
        }
        override fun onSessionDestroyed() = refresh()
    }
    private val changes = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }
    private val lookup = ArtworkLookup()
    private val uriExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private data class ArtworkSource(val uris: List<Uri>, val title: String?, val artist: String?)
    private var artworkSource: ArtworkSource? = null
    private var uriImage: Bitmap? = null
    private var nativeCover: Bitmap? = null
    private var lookupTrack: Pair<String?, String?>? = null
    private var lookupCover: Bitmap? = null
    private fun update(m: MediaMetadata?) {
        info = m
        nativeCover = m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: m?.description?.iconBitmap
        val uris = listOfNotNull(
            m?.description?.iconUri,
            m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.let(Uri::parse),
            m?.getString(MediaMetadata.METADATA_KEY_ART_URI)?.let(Uri::parse),
            m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)?.let(Uri::parse)
        ).filter { it.scheme == "content" }.distinct()
        val source = if (nativeCover == null && uris.isNotEmpty()) {
            ArtworkSource(uris, m?.description?.title?.toString(), m?.description?.subtitle?.toString())
        } else null
        if (source != artworkSource) {
            artworkSource = source
            uriImage = null
            if (source != null) uriExecutor.execute {
                val bitmap = source.uris.firstNotNullOfOrNull { uri -> loadCover(uri) }
                host.runOnUiThread {
                    if (!host.isDestroyed && artworkSource === source) {
                        uriImage = bitmap
                        syncArtwork()
                    }
                }
            }
        }
        syncArtwork()
    }

    private fun loadCover(uri: Uri): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(host.contentResolver, uri)) { decoder, info, _ ->
            val size = info.size
            val ratio = minOf(1f, 400f / maxOf(size.width, size.height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(maxOf(1, (size.width * ratio).toInt()), maxOf(1, (size.height * ratio).toInt()))
        }
    }.getOrNull()

    fun syncArtwork() {
        fun key(text: String?) = text?.substringBefore(',')?.trim()?.lowercase(java.util.Locale.ROOT)
        val desc = info?.description
        val matched = !useFactory || (title != null && artist != null &&
            key(title) == key(desc?.title?.toString()) && key(artist) == key(desc?.subtitle?.toString()))
        val supplied = if (matched) nativeCover ?: uriImage else null
        val track = title to artist
        val lookupOn = prefs.getBoolean("onlineArtwork", false)
        if (track != lookupTrack || !lookupOn || supplied != null) {
            lookup.cancel()
            lookupTrack = track
            lookupCover = null
        }
        displayCover(supplied ?: lookupCover)
        if (supplied == null && lookupOn && lookupCover == null) lookup.request(track.first,track.second) { result ->
            if (prefs.getBoolean("onlineArtwork", false) && track == (title to artist)) {
                lookupCover = result
                displayCover(result)
                onChanged()
            }
        }
        onChanged()
    }

    private fun displayCover(image: Bitmap?) {
        if (cover === image) return
        cover = image
        tint = image?.let { runCatching {
            val pixels = Bitmap.createScaledBitmap(it,16,16,true)
            val sample = if (pixels.config == Bitmap.Config.HARDWARE) pixels.copy(Bitmap.Config.ARGB_8888,false) else pixels
            val hues = FloatArray(20)
            val hsv = FloatArray(3)
            for (y in 0..15) for (x in 0..15) {
                Color.colorToHSV(sample.getPixel(x,y), hsv)
                hues[(hsv[0]/18).toInt()%20] += hsv[1]*hsv[2]
            }
            val best = hues.indices.maxBy { hues[it] }
            if (hues[best] < 1f) Color.GRAY else Color.HSVToColor(floatArrayOf(best*18f+9f,.82f,.95f))
        }.getOrNull() }
    }
    private fun refresh() {
        val all = runCatching { manager.getActiveSessions(listener) }.getOrNull()
        access = all != null
        val next = all?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all?.firstOrNull()
        controller?.unregisterCallback(events)
        controller = next
        next?.registerCallback(events)
        state = next?.playbackState
        update(next?.metadata)
    }
    fun start() {
        factory.start()
        runCatching { manager.addOnActiveSessionsChangedListener(changes,listener) }
        refresh()
    }
    fun stop() {
        factory.stop()
        lookup.cancel()
        manager.removeOnActiveSessionsChangedListener(changes)
        controller?.unregisterCallback(events)
    }
    fun close() { factory.close(); lookup.close(); uriExecutor.shutdownNow() }
    fun retry() {
        refresh()
        factory.requestTrack()
    }
    fun press(which: Int) {
        if ((useFactory || controller == null) && factory.press(which)) return
        val transport = controller?.transportControls
        if (transport == null) {
            val audio = host.getSystemService(AudioManager::class.java)
            val key = listOf(88,85,87)[which+1]
            for (action in 0..1) audio.dispatchMediaKeyEvent(android.view.KeyEvent(action,key))
        } else when(which) {
            -1 -> transport.skipToPrevious()
            1 -> transport.skipToNext()
            else -> if (playing) transport.pause() else transport.play()
        }
    }
}
