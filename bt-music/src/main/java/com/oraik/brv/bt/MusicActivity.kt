package com.oraik.brv.bt

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

import com.oraik.brv.FactoryMusic
import com.oraik.brv.Playback
import java.util.Locale

class MusicActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("music", MODE_PRIVATE) }
    private val playback by lazy { Playback(this, prefs, ::refresh) }
    private var primary = 0xfffcf8fa.toInt()
    private var secondary = 0xffcac3ce.toInt()
    private var accent = 0xffffa69b.toInt()

    private lateinit var cover: ImageView
    private lateinit var coverPlaceholder: ImageView
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var source: TextView
    private lateinit var timing: TextView
    private lateinit var progress: ProgressBar
    private lateinit var play: TransportKey
    private var renderedArtwork: Bitmap? = null
    private val tick = object : Runnable {
        override fun run() {
            refreshProgress()
            progress.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        acceptLauncherTheme(intent)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildScreen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::progress.isInitialized) progress.removeCallbacks(tick)
        acceptLauncherTheme(intent)
        buildScreen()
        progress.post(tick)
    }

    override fun onStart() {
        super.onStart()
        playback.start()
        progress.removeCallbacks(tick)
        progress.post(tick)
    }

    override fun onStop() {
        progress.removeCallbacks(tick)
        playback.stop()
        super.onStop()
    }

    override fun onDestroy() {
        playback.close()
        super.onDestroy()
    }

    private fun acceptLauncherTheme(intent: Intent) {
        val mode = intent.getIntExtra("dashboardMode", -1)
        if (mode in 0..2) prefs.edit().putInt("dashboardMode", mode).apply()
    }

    private fun buildScreen() {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val selected = prefs.getInt("appearance", -1)
        val mode = if (selected >= 0) selected else prefs.getInt("dashboardMode", if (hour in 6..17) 0 else 1)
        val day = mode == 0
        primary = if (day) 0xff17202a.toInt() else Color.WHITE
        secondary = if (day) 0xff435364.toInt() else 0xffbbc5d1.toInt()
        accent = when (mode) {
            0 -> 0xff285778.toInt()
            2 -> 0xffff545b.toInt()
            else -> 0xffa6d5ff.toInt()
        }
        renderedArtwork = null
        val root = column().apply {
            setPadding(dp(24), dp(14), dp(24), dp(14))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                if (day) intArrayOf(0xfffafbfc.toInt(), 0xffced6df.toInt())
                else intArrayOf(0xff21272e.toInt(), 0xff040507.toInt()))
        }
        val bar = row()
        bar.addView(button("‹", "Back") { finish() })
        bar.addView(label("BR-V BT Music", 21f, primary, true).apply { setPadding(dp(14), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(button("Pair Bluetooth") { pairing() })
        bar.addView(button("Settings") { settings() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
        root.addView(bar)
        root.addView(View(this).apply { setBackgroundColor(accent) }, LinearLayout.LayoutParams(-1,dp(1)).apply { topMargin=dp(8) })
        val content = row()
        val configuration = resources.configuration
        val size = dp(minOf(configuration.screenHeightDp - 110, configuration.screenWidthDp * 2 / 5)
            .coerceIn(150, 500))
        val artPanel = FrameLayout(this).apply {
            background = surface(if (day) 0xffeef2f6.toInt() else 0xff151b21.toInt(), 14)
            clipToOutline = true
        }
        cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Album cover"
        }
        coverPlaceholder = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val scene = listOf("day.jpg","night.jpg","sport.jpg")[mode]
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
            assets.open(scene).use { setImageBitmap(android.graphics.BitmapFactory.decodeStream(it,null,options)) }
            contentDescription = "BR-V"
        }
        artPanel.addView(coverPlaceholder, FrameLayout.LayoutParams(-1, -1))
        artPanel.addView(cover, FrameLayout.LayoutParams(-1, -1))
        content.addView(artPanel, LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(22) })
        val controls = column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(10))
            background = surface(Color.TRANSPARENT, 14)
        }
        source = label("", 14f, accent, true).apply { maxLines = 1 }
        title = label("", if (configuration.screenHeightDp < 420) 22f else 31f, primary, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        artist = label("", 19f, secondary).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        controls.addView(source)
        controls.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        controls.addView(artist)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(accent)
        }
        controls.addView(progress, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(12) })
        timing = label("", 12f, secondary)
        controls.addView(timing)
        val transport = row().apply { gravity = Gravity.CENTER }
        fun transportKey(direction: Int, name: String): TransportKey {
            val key = TransportKey(this, direction, primary, accent)
            key.contentDescription = name
            key.isFocusable = true
            key.setOnClickListener { playback.press(direction) }
            transport.addView(key, LinearLayout.LayoutParams(0, dp(56), 1f))
            return key
        }
        transportKey(-1, "Previous track")
        play = transportKey(0, "Play")
        transportKey(1, "Next track")
        controls.addView(transport, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        content.addView(controls, LinearLayout.LayoutParams(0, -1, 1f))
        val center = FrameLayout(this)
        center.addView(content, FrameLayout.LayoutParams(-1, size, Gravity.CENTER))
        root.addView(center, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refresh()
    }

    private fun refresh() {
        val artwork = playback.artwork
        if (renderedArtwork !== artwork) {
            cover.setImageBitmap(artwork)
            renderedArtwork = artwork
        }
        coverPlaceholder.visibility = if (artwork == null) View.VISIBLE else View.GONE
        cover.visibility = if (artwork == null) View.GONE else View.VISIBLE
        source.text = playback.source
        source.setOnClickListener { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        title.text = playback.title ?: "Bluetooth audio"
        artist.text = playback.artist ?: if (playback.title == null) "Play something on your phone" else ""
        play.playing = playback.playing

        refreshProgress()
    }

    private fun refreshProgress() {
        val duration = playback.duration
        val position = playback.position
        val known = duration > 0 && position >= 0
        progress.visibility = if (known) View.VISIBLE else View.GONE
        timing.visibility = progress.visibility
        if (known) {
            progress.progress = (1000.0 * position.coerceAtMost(duration) / duration).toInt()
            timing.text = "${elapsed(position)}  /  ${elapsed(duration)}"
        }
    }

    private fun elapsed(ms: Long): String = String.format(Locale.getDefault(), "%d:%02d", ms / 60000, (ms / 1000) % 60)

    private fun pairing() {
        AlertDialog.Builder(this).setTitle("Pair Bluetooth")
            .setMessage("If your phone asks for the stereo’s PIN, enter 0000. Pairing and the active PIN are managed by the stereo.")
            .setPositiveButton("Open Bluetooth") { _, _ ->
                val factory = packageManager.getLaunchIntentForPackage(FactoryMusic.PACKAGE)
                if (factory == null || !open(factory)) open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun settings() {
        val online = prefs.getBoolean("onlineArtwork", false)
        val items = arrayOf("Appearance", "Android media access",
            "Online cover search · ${if (online) "On" else "Off"}", "Refresh playback", "Cover art status")
        AlertDialog.Builder(this).setTitle("Music settings")
            .setItems(items) { _, index ->
                when (index) {
                    0 -> appearance()
                    1 -> open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    2 -> onlineArtwork(online)
                    3 -> playback.retry()
                    4 -> AlertDialog.Builder(this).setTitle("Cover art status")
                        .setMessage(playback.artworkStatus).setPositiveButton("Close", null).show()
                }
            }.setNegativeButton("Close", null).show()
    }

    private fun appearance() {
        val selected = prefs.getInt("appearance", -1) + 1
        AlertDialog.Builder(this).setTitle("Lighting")
            .setSingleChoiceItems(arrayOf("Follow launcher", "Day", "Night", "VTEC"), selected) { dialog, index ->
                prefs.edit().putInt("appearance", index - 1).apply()
                dialog.dismiss()
                progress.removeCallbacks(tick)
                buildScreen()
                progress.post(tick)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun onlineArtwork(enabled: Boolean) {
        if (enabled) {
            prefs.edit().putBoolean("onlineArtwork", false).apply()
            playback.syncArtwork()
            return
        }
        AlertDialog.Builder(this).setTitle("Online cover search")
            .setMessage("Search MusicBrainz and Cover Art Archive when the stereo doesn’t provide artwork. Track title and artist are sent during the search.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Enable") { _, _ ->
                prefs.edit().putBoolean("onlineArtwork", true).apply()
                playback.syncArtwork()
            }.show()
    }

    private fun open(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Unavailable on this stereo", Toast.LENGTH_SHORT).show()
        false
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value + .5f).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun surface(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), accent and 0x55ffffff)
    }
    private fun button(value: String, description: String = value, action: () -> Unit) = label(value, 16f, primary, true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        minWidth = dp(54)
        setPadding(dp(14), 0, dp(14), 0)
        contentDescription = description
        background = RippleDrawable(ColorStateList.valueOf(0x44ffffff), surface(Color.TRANSPARENT, 9), null)
        isFocusable = true
        setOnClickListener { action() }
    }
}
