package com.oraik.brv

import android.content.*
import android.app.Activity
import android.os.*
import java.util.concurrent.Executors

/** Nowada's BC03 music interface. Absent on other head units. */
class FactoryMusic(private val home: Activity, private val changed: () -> Unit) {
    companion object {
        const val PACKAGE = "com.bt.bc03"
        private const val SERVICE = "com.bt.ACTION_START_SERVICE"
        private const val INTERFACE = "com.bt.BTFeature"
        private const val TRACK = "com.bt.ACTION_AVRCP_MUSIC_ID3"
        private const val PLAY = "com.bt.ACTION_BT_MUSIC_PLAY"
        private const val PAUSE = "com.bt.ACTION_BT_MUSIC_PAUSE"
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var registered = false
    private var bound = false
    private var service: IBinder? = null
    var title: String? = null
        private set
    var artist: String? = null
        private set
    var playing = false
        private set
    val available get() = registered

    private val updates = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                TRACK -> {
                    title = intent.getStringExtra("extra_avrcp_id3_title")?.take(200)?.ifBlank { null }
                    artist = intent.getStringExtra("extra_avrcp_id3_artist")?.take(200)?.ifBlank { null }
                }
                PLAY -> { playing = true; requestTrack() }
                PAUSE -> playing = false
            }
            changed()
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            worker.execute {
                val supported = runCatching { binder.interfaceDescriptor == INTERFACE }.getOrDefault(false)
                home.runOnUiThread {
                    if (!registered || !bound || !supported) return@runOnUiThread
                    service = binder
                    requestTrack()
                    transact(24) { value -> playing = value != 0; changed() }
                }
            }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            service = null
            playing = false
            changed()
        }
    }

    fun start() {
        if (registered) return
        if (runCatching { home.packageManager.getApplicationInfo(PACKAGE, 0) }.isFailure) return
        val filter = IntentFilter().apply { addAction(TRACK); addAction(PLAY); addAction(PAUSE) }
        registered = runCatching {
            if (Build.VERSION.SDK_INT >= 33) home.registerReceiver(updates, filter, Context.RECEIVER_EXPORTED)
            else home.registerReceiver(updates, filter)
        }.isSuccess
        if (!registered) return
        bound = runCatching {
            home.bindService(Intent(SERVICE).setPackage(PACKAGE), connection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
    }

    fun stop() {
        if (bound) home.unbindService(connection)
        if (registered) home.unregisterReceiver(updates)
        bound = false
        registered = false
        service = null
        playing = false
    }

    fun close() { worker.shutdownNow() }

    fun requestTrack() { transact(60) }

    fun press(which: Int): Boolean {
        val command = when (which) {
            -1 -> 3
            1 -> 2
            else -> if (playing) 1 else 0
        }
        return transact(23, command)
    }

    private fun transact(code: Int, argument: Int? = null, onResult: ((Int) -> Unit)? = null): Boolean {
        val binder = service ?: return false
        worker.execute {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(INTERFACE)
                if (argument != null) data.writeInt(argument)
                if (binder.transact(code, data, reply, 0)) {
                    reply.readException()
                    if (onResult != null && reply.dataAvail() >= 4) {
                        val value = reply.readInt()
                        home.runOnUiThread { if (service === binder) onResult(value) }
                    }
                }
            } catch (_: Exception) {
                home.runOnUiThread { if (service === binder) { service = null; changed() } }
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
        return true
    }
}
