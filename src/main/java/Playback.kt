package com.oraik.brv

import android.content.*
import android.graphics.*
import android.media.*
import android.media.session.*
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.oraik.vinylz.Rules

// Session access only. Do not inspect, forward or save notifications.
class Sessions : NotificationListenerService()

class Playback(val host: Home) {
    private val manager = host.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(host, Sessions::class.java)
    var controller: MediaController? = null
    var info: MediaMetadata? = null
    var state: PlaybackState? = null
    val playing get() = state?.state == PlaybackState.STATE_PLAYING
    val duration get() = info?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val position get() = state?.let {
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
            host.screen.invalidate()
        }
        override fun onSessionDestroyed() = refresh()
    }
    private val changes = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }
    private fun update(m: MediaMetadata?) {
        info = m
        val image = m?.description?.iconBitmap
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
        host.screen.changeSky()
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
        runCatching { manager.addOnActiveSessionsChangedListener(changes,listener) }
        refresh()
    }
    fun stop() {
        manager.removeOnActiveSessionsChangedListener(changes)
        controller?.unregisterCallback(events)
    }
    fun press(which: Int) {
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
