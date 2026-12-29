package com.oraik.brv

import android.app.Instrumentation
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

// Emulator-only media source. No phone, audio output or network required.
class PlayerTest : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { start() }
    override fun onStart() {
        val paused = AtomicBoolean()
        val result = Bundle()
        val session = MediaSession(targetContext, "BRV sample")
        try {
            val activity = startActivitySync(Intent(targetContext,Home::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as Home
            val art = targetContext.assets.open("sky.png").use { BitmapFactory.decodeStream(it) }
            runOnMainSync {
                session.setCallback(object : MediaSession.Callback() {
                    override fun onPause() { paused.set(true) }
                })
                session.setMetadata(MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE,"Sunset Drive")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST,"Nova Lane")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION,228000)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,art).build())
                session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PAUSE)
                    .setState(PlaybackState.STATE_PLAYING,84000,1f).build())
                session.isActive=true
                if (!activity.prefs.getBoolean("album",false)) activity.toggle("album")
            }
            SystemClock.sleep(3000)
            runOnMainSync {
                result.putBoolean("art",activity.music.cover!=null && activity.music.tint!=null)
                result.putBoolean("progress",activity.music.playing && activity.music.position>84000)
                result.putString("title",activity.music.info?.description?.title?.toString())
                activity.music.press(0)
            }
            SystemClock.sleep(12000)
            result.putBoolean("pause",paused.get())
            val ok = paused.get() && result.getBoolean("art") && result.getBoolean("progress") && result.getString("title")=="Sunset Drive"
            session.release()
            finish(if(ok) -1 else 0,result)
        } catch (e:Throwable) {
            session.release()
            result.putString("error",e.toString())
            finish(0,result)
        }
    }
}
