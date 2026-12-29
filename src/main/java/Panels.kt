package com.oraik.brv

import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.provider.Settings
import android.text.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlin.math.max

data class WallpaperDraft(
    var photo: Bitmap?,
    var foreground: Bitmap?,
    var depth: Boolean,
    var palette: Int,
    var zoom: Int,
    var panX: Int,
    var panY: Int,
    var clockY: Int,
    var clockSize: Int,
    var font: Int,
    var clockFinish: Int,
    var scene: Int
)

class Panels(private val home: Home) {
    private val base get() = home.theme.background
    private val surface get() = home.theme.panel
    private val accent get() = home.theme.accent
    private val white = 0xfffbf6f7.toInt()
    private val muted = 0xffc2b8c3.toInt()
    private val paletteNames = listOf("Scarlet","Ember","Apricot","Honey","Lime","Fern","Jade","Mint","Lagoon","Cyan",
        "Ice","Azure","Cobalt","Midnight","Violet","Iris","Orchid","Berry","Rose","Ruby")
    private var current: View? = null
    private var back: (() -> Unit)? = null
    private fun dp(n: Int) = (n * home.resources.displayMetrics.density + .5f).toInt()

    private fun rounded(color: Int, radius: Int = 16) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun column() = LinearLayout(home).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(home).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun text(value: String, size: Float, color: Int = white, bold: Boolean = false) = TextView(home).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun button(value: String, filled: Boolean = false, action: () -> Unit) = text(value, 15f, if (filled) base else white, true).apply {
        minHeight = dp(48)
        gravity = Gravity.CENTER
        setPadding(dp(16), 0, dp(16), 0)
        background = RippleDrawable(ColorStateList.valueOf(0x28ffffff), rounded(if (filled) accent else surface), null)
        setOnClickListener { action() }
        isFocusable = true
    }

    private fun LinearLayout.spacer(size: Int) { addView(View(home), if (orientation == LinearLayout.VERTICAL) 1 else dp(size), if (orientation == LinearLayout.VERTICAL) dp(size) else 1) }

    private fun replace(title: String, previous: (() -> Unit)? = null): LinearLayout {
        close()
        back = previous
        val root = column().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(surface, base))
            setPadding(dp(20),dp(12),dp(20),dp(12))
        }
        val bar = row()
        bar.addView(button(if (previous != null) "‹  Back" else "‹  Home") { goBack() })
        bar.spacer(20)
        bar.addView(text(title, 25f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(bar)
        root.spacer(12)
        home.root.addView(root, FrameLayout.LayoutParams(-1,-1))
        home.screen.visibility = View.INVISIBLE
        current = root
        return root
    }

    fun close() {
        val overlay = current ?: return
        home.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(overlay.windowToken,0)
        home.root.removeView(overlay)
        home.screen.visibility = View.VISIBLE
        current = null
        back = null
    }
    fun goBack(): Boolean {
        if (current == null) return false
        back?.invoke() ?: close()
        return true
    }

    private fun scroll(root: LinearLayout): LinearLayout {
        val content = column()
        root.addView(ScrollView(home).apply { addView(content); isFillViewport = true }, LinearLayout.LayoutParams(-1,0,1f))
        return content
    }

    private fun card(title: String, description: String, symbol: String? = null, action: () -> Unit) = column().apply {
        setPadding(dp(16),dp(14),dp(16),dp(14))
        background = RippleDrawable(ColorStateList.valueOf(0x24ffffff), rounded(surface,home.theme.radius.toInt()), null)
        minimumHeight = dp(90)
        if (symbol != null) {
            addView(text(symbol,27f,accent,true).apply {
                gravity = Gravity.CENTER
                background = rounded(0xff422c39.toInt(),12)
            },dp(46),dp(46))
            spacer(12)
        }
        addView(text(title,19f,bold = true))
        spacer(5)
        addView(text(description,13f,muted))
        isFocusable = true
        setOnClickListener { action() }
    }

    fun settings() {
        val body = scroll(replace("Settings"))
        val cards = listOf(
            card("Launcher settings","Wallpaper, clock and shortcuts","✦") { launcher() },
            card("Android settings","Network, apps and device preferences","⚙") { home.open(Intent(Settings.ACTION_SETTINGS)) },
            card("Car settings","Brightness, radio region and factory preferences","◈") { home.launch(7) },
            card("Music connection",home.music.source,"♫") { musicSettings() }
        )
        for (group in cards.chunked(2)) {
            val strip = row()
            group.forEachIndexed { index, view ->
                if (index > 0) strip.spacer(12)
                strip.addView(view,LinearLayout.LayoutParams(0,dp(150),1f))
            }
            body.addView(strip)
            body.spacer(12)
        }
    }

    fun launcher() {
        val root = replace("Launcher settings", ::settings)
        val themeBar = row()
        val currentTheme = if (home.glassActive) "BR-V Glass" else home.theme.name
        themeBar.addView(button("Theme  ·  $currentTheme") { themes() })
        themeBar.spacer(10)
        themeBar.addView(button("Next theme") {
            setTheme((home.prefs.getInt("theme",0)+1)%DriveTheme.choices.size)
            launcher()
        })
        root.addView(themeBar)
        root.spacer(10)
        val body = scroll(root)
        body.addView(card("Wallpaper & depth","Preview presets, import a photo and fine-tune the clock") { wallpaper() })
        body.spacer(8)
        body.addView(card("Shortcuts","Dock apps, ZLink5 and factory shortcuts") {
            val shortcuts = listOf(0,1,2,3,5,6,7)
            home.menu("Choose a shortcut",shortcuts.map(home::label)) { home.pick(shortcuts[it]) }
        })
        body.spacer(8)
        body.addView(card("Weather location","Set the city used by the clock and sky") { home.city() })
        body.spacer(8)
        body.addView(card("Default home app","Choose BR-V Home or the stock launcher") { home.open(Intent(Settings.ACTION_HOME_SETTINGS)) })
    }

    private fun setTheme(index: Int) {
        home.prefs.edit().putInt("theme",index).remove("glassActive").apply()
        home.screen.invalidate()
    }

    fun themes() {
        val root = replace("Themes", ::launcher)
        val tools = row()
        tools.addView(button("Import theme") { home.importTheme() })
        if (home.glassPack == null) {
            tools.spacer(8)
            tools.addView(button("Download themes") {
                home.open(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://oraik-llp.github.io/BRVLauncher/#glass")))
            })
        }
        root.addView(tools)
        root.spacer(10)
        val body = scroll(root)
        for (group in DriveTheme.choices.withIndex().toList().chunked(3)) {
            val strip = row()
            for ((index, theme) in group) {
                val tile = column().apply {
                    setPadding(dp(12),dp(10),dp(12),dp(10))
                    background = rounded(theme.panel,theme.radius.toInt())
                    addView(text(theme.name,17f,bold=true))
                    addView(text(theme.summary,12f,muted))
                    val sample = text("08:42",33f,theme.accent,true)
                    sample.typeface = home.clockFonts.get(theme.font)
                    addView(sample)
                    setOnClickListener { setTheme(index); close() }
                    isFocusable = true
                    if (!home.glassActive && theme == home.theme) contentDescription = theme.name + ", selected"
                }
                strip.addView(tile,LinearLayout.LayoutParams(0,dp(112),1f).apply { marginEnd=dp(8) })
            }
            repeat(3-group.size) { strip.addView(View(home),LinearLayout.LayoutParams(0,1,1f)) }
            body.addView(strip)
            body.spacer(8)
        }
        if (home.glassPack != null) {
            val status = if (home.glassActive) "Applied" else "Installed"
            body.addView(card("BR-V Glass", "$status  ·  Condensed and Editorial Serif") { glass() })
        }
    }

    fun glass(draft: GlassStyle = home.glassStyle) {
        val pack = home.glassPack ?: return themes()
        val root = replace("BR-V Glass", ::themes)
        root.background = glassBackground()
        val preview = glassPreview(pack,draft)
        root.addView(preview, LinearLayout.LayoutParams(-1,0,1f))
        root.spacer(8)
        val layout = row()
        for (choice in GlassLayout.entries) {
            layout.addView(button(choice.label,choice == draft.layout) { glass(draft.copy(layout=choice)) })
            layout.spacer(8)
        }
        val wallpaper = pack.wallpapers.getOrNull(draft.wallpaper) ?: "Current wallpaper"
        if (draft.wallpaperMode != GlassWallpaperMode.TIME) {
            layout.addView(button(wallpaper) { glassWallpapers(pack,draft) })
            layout.spacer(8)
        }
        layout.addView(button(draft.wallpaperMode.label) {
            val modes = GlassWallpaperMode.entries
            home.menu("Wallpaper mode", modes.map { it.label }) {
                glass(draft.copy(wallpaperMode = modes[it]))
            }
        })
        root.addView(layout)
        root.spacer(8)
        val actions = row()
        actions.addView(button(if (draft.depth) "Depth on" else "Depth off") { glass(draft.copy(depth=!draft.depth)) })
        actions.spacer(8)
        actions.addView(button(if (draft.showCar) "Car on" else "Car off") {
            glass(draft.copy(showCar = !draft.showCar))
        })
        actions.spacer(8)
        actions.addView(button("Clock "+draft.clockSize+"%") {
            val values = listOf(80,90,100,110)
            home.menu("Clock size",values.map { "$it%" }) { glass(draft.copy(clockSize=values[it])) }
        })
        actions.spacer(8)
        actions.addView(button("Remove") {
            android.app.AlertDialog.Builder(home).setTitle("Remove BR-V Glass?")
                .setMessage("You can import it again from the theme file.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Remove") { _,_ ->
                    if (home.removeGlass()) themes() else home.toast("Could not remove theme")
                }.show()
        })
        actions.addView(View(home),LinearLayout.LayoutParams(0,1,1f))
        actions.addView(button("Cancel") { themes() })
        actions.spacer(8)
        actions.addView(button("Apply",true) { home.activateGlass(draft); close() })
        root.addView(actions)
    }

    private fun glassPreview(pack: ThemePack, draft: GlassStyle, thumbnail: Bitmap? = null) = object : View(home) {
        override fun onDraw(canvas: Canvas) {
            home.screen.glass.draw(canvas,width,height,pack,draft,preview=true,wallpaperPreview=thumbnail)
        }
    }.apply {
        contentDescription = "Dashboard preview, "+draft.layout.label
        background = rounded(0xff101723.toInt(),16)
        clipToOutline = true
    }

    private fun glassWallpapers(pack: ThemePack, draft: GlassStyle) {
        val root = replace("BR-V Glass wallpapers") { glass(draft) }
        root.background = glassBackground()
        root.addView(row().apply {
            addView(button("Use current wallpaper",draft.wallpaper == -1) { glass(draft.copy(wallpaper=-1)) })
        })
        root.spacer(8)
        val body = scroll(root)
        val imageHeight = minOf(
            (home.screen.height - dp(252)).coerceAtLeast(dp(180))/2,
            (home.screen.width - dp(64)).coerceAtLeast(dp(320))*9/32
        )
        val imageWidth = imageHeight*16/9
        for (pair in pack.wallpapers.indices.toList().chunked(2)) {
            val strip = row().apply { gravity = Gravity.CENTER }
            for (index in pair) {
                val tile = column()
                val selected = index == draft.wallpaper
                val highlight = pack.accent(index)
                val thumbnail = pack.thumbnail(index)
                val preview = glassPreview(pack,draft.copy(wallpaper=index),thumbnail)
                preview.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                tile.addView(preview,LinearLayout.LayoutParams(-1,imageHeight))
                val title = pack.wallpapers[index]
                tile.background = RippleDrawable(ColorStateList.valueOf(0x24ffffff),
                    rounded(0xff222c39.toInt(),18).apply {
                        setStroke(dp(if (selected) 2 else 1),if (selected) highlight else 0x32ffffff)
                    },null)
                tile.setPadding(dp(3),dp(3),dp(3),dp(3))
                tile.addView(text(if (selected) "$title  ·  Selected" else title,17f,
                    if (selected) highlight else white,true).apply {
                    setPadding(dp(14),0,dp(12),0)
                    gravity = Gravity.CENTER_VERTICAL
                },LinearLayout.LayoutParams(-1,dp(44)))
                tile.isFocusable = true
                tile.setOnClickListener { glass(draft.copy(wallpaper=index)) }
                if (strip.childCount > 0) strip.spacer(16)
                strip.addView(tile,LinearLayout.LayoutParams(imageWidth+dp(6),-2))
            }
            body.addView(strip)
            body.spacer(12)
        }
    }

    private fun glassBackground() = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(0xff273244.toInt(),0xff101620.toInt()))

    fun musicSettings() {
        val body = scroll(replace("Music connection", ::settings))
        body.addView(card("Factory Bluetooth",home.music.source) { home.launch(6) })
        body.spacer(8)
        body.addView(card("Refresh playback","Request the current track from the stereo") {
            home.music.retry()
            home.toast(home.music.source)
            musicSettings()
        })
        body.spacer(8)
        body.addView(card("Android media access","For Spotify, YouTube Music and Android media sessions") {
            home.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        body.spacer(8)
        val lookup = home.prefs.getBoolean("onlineArtwork",false)
        body.addView(card("Online cover search  ·  "+if(lookup)"On" else "Off",
            "Find missing covers via MusicBrainz. Sends the track title and artist.") {
            home.prefs.edit().putBoolean("onlineArtwork",!lookup).apply()
            home.music.syncArtwork()
            musicSettings()
        })
        body.addView(text(home.music.artworkStatus, 14f, muted).apply { setPadding(dp(12),dp(8),dp(12),0) })
        body.spacer(8)
        val styles = listOf("Off","Spectrum bars","Bass ribbon","Playback pulse")
        body.addView(card("Visualizer",styles[home.prefs.getInt("visualizer",0).coerceIn(styles.indices)]) {
            home.menu("Music visualizer",styles) {
                home.selectVisual(it)
                musicSettings()
            }
        })
    }

    fun apps(slot: Int) {
        val root = replace(if (slot < 0) "All Apps" else "Choose an app", if (slot == 7) ::settings else null)
        val searchRow = row()
        val search = EditText(home).apply {
            hint = "Search apps"
            setTextColor(white)
            setHintTextColor(muted)
            textSize = 16f
            isSingleLine = true
            setPadding(dp(16),0,dp(16),0)
            background = rounded(surface)
        }
        searchRow.addView(search,LinearLayout.LayoutParams(0,dp(48),1f))
        if (slot >= 0) {
            searchRow.spacer(10)
            searchRow.addView(button("Restore default") { home.assign(slot,null); goBack() })
        }
        root.isFocusableInTouchMode = true
        root.requestFocus()
        root.addView(searchRow)
        root.spacer(10)
        val body = scroll(root)
        val render = { query: String ->
            body.removeAllViews()
            val list = home.apps.filter { it.first.contains(query.trim(),true) }
            if (list.isEmpty()) body.addView(text(if (query.isBlank()) "Looking for apps…" else "No matching apps",16f,muted))
            val columns = max(3,home.resources.configuration.screenWidthDp / 155).coerceAtMost(7)
            for (group in list.chunked(columns)) {
                val strip = row()
                for (entry in group) {
                    val tile = column().apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(5),dp(10),dp(5),dp(10))
                        background = RippleDrawable(ColorStateList.valueOf(0x33ffffff),rounded(surface),null)
                        isFocusable = true
                        contentDescription = entry.first
                        setOnClickListener {
                            if (slot < 0) home.open(Intent.makeMainActivity(entry.second))
                            else home.assign(slot,entry)
                            close()
                        }
                    }
                    val icon = ImageView(home).apply {
                        home.loadAppIcon(entry.second,this)
                    }
                    tile.addView(icon,dp(40),dp(40))
                    tile.spacer(6)
                    tile.addView(text(entry.first,14f,bold = true).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER
                    }, -1, -2)
                    strip.addView(tile,LinearLayout.LayoutParams(0,dp(94),1f).apply {
                        marginEnd = dp(8)
                    })
                }
                repeat(columns-group.size) { strip.addView(View(home),LinearLayout.LayoutParams(0,1,1f)) }
                body.addView(strip)
                body.spacer(8)
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s.toString()) }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        render("")
        if (home.apps.isEmpty()) home.refreshApps { if (current === root) render(search.text.toString()) }
    }

    fun wallpaper(photo: Bitmap? = home.screen.photo, foreground: Bitmap? = home.screen.front, imported: Boolean = false) {
        val prefs = home.prefs
        val draft = WallpaperDraft(photo, foreground, prefs.getBoolean("depth",true),
            prefs.getInt("palette",-1), if (imported) 100 else prefs.getInt("zoom",100),
            if (imported) 0 else prefs.getInt("panX",0), if (imported) 0 else prefs.getInt("panY",0),
            prefs.getInt("clockY",prefs.getInt("height",0)*22), prefs.getInt("clockSize",100),
            prefs.getInt("clockFont",-1),prefs.getInt("clockFinish",-1),prefs.getInt("scene",0))
        val root = replace("Wallpaper & depth", ::launcher)
        val split = row().apply { gravity = Gravity.TOP }
        root.addView(split,LinearLayout.LayoutParams(-1,0,1f))
        val left = column()
        split.addView(left,LinearLayout.LayoutParams(0,-1,1.15f))
        split.spacer(12)
        val preview = object : View(home) {
            override fun onDraw(canvas: Canvas) {
                home.screen.drawWallpaperPreview(canvas,width,height,draft)
            }
        }
        preview.contentDescription = "Live preview with depth clock"
        left.addView(preview,LinearLayout.LayoutParams(-1,0,1f))
        left.spacer(8)
        val actions = row()
        actions.addView(button("Import photo") { home.importWallpaper() })
        actions.spacer(8)
        actions.addView(button("Apply",true) { home.applyWallpaper(draft) })
        left.addView(actions)
        val controls = column().apply { setPadding(dp(12),0,dp(12),0) }
        val pane = ScrollView(home).apply { background = rounded(surface); addView(controls) }
        split.addView(pane,LinearLayout.LayoutParams(0,-1,1f))
        fun changed() { preview.invalidate() }
        val mode = text("",15f,accent,true)
        fun updateMode() {
            mode.text = when {
                draft.photo != null && draft.foreground == null -> "Photo · no clear foreground detected"
                draft.photo != null -> "Imported photo"
                draft.palette < 0 -> "BR-V · Adaptive sky"
                else -> "BR-V · " + paletteNames[draft.palette]
            }
        }
        controls.spacer(10)
        controls.addView(mode)
        updateMode()
        val depth = Switch(home).apply {
            text = "Depth effect"
            setTextColor(white)
            minHeight = dp(48)
            isChecked = draft.depth
            setOnCheckedChangeListener { _, checked -> draft.depth = checked; changed() }
        }
        controls.addView(depth)
        val fontLabel = button("Clock font") {
            val options = listOf("Match theme") + home.clockFonts.names
            home.menu("Clock font",options) { draft.font=it-1; changed() }
        }
        val fontRow = row()
        fontRow.addView(fontLabel)
        fontRow.spacer(8)
        fontRow.addView(button("Clock finish") {
            home.menu("Clock finish",listOf("Match theme","Solid","Glass","Theme tint")) {
                draft.clockFinish=it-1
                changed()
            }
        })
        controls.addView(fontRow)
        controls.spacer(8)
        val scenes = listOf("Mountain sunset","Alpine sunrise","Rainy city","Desert overlook","Change with the day")
        controls.addView(button("Choose scene") {
            home.menu("Wallpaper scene",scenes) {
                draft.scene=it
                draft.photo=null
                draft.foreground=null
                draft.palette=-1
                updateMode()
                changed()
            }
        })
        controls.addView(button("Adaptive BR-V scene") { draft.photo=null; draft.foreground=null; draft.palette=-1; updateMode(); changed() })
        val swatches = row()
        val colors = HorizontalScrollView(home).apply { addView(swatches); isHorizontalScrollBarEnabled = false }
        controls.spacer(8)
        controls.addView(colors)
        paletteNames.forEachIndexed { index, name ->
            val color = Color.HSVToColor(floatArrayOf(index*18f,.72f,.84f))
            val chip = button("") { draft.photo=null; draft.foreground=null; draft.palette=index; updateMode(); changed() }
            chip.contentDescription = name + " sky"
            chip.background = RippleDrawable(ColorStateList.valueOf(0x45ffffff),rounded(color,32),null)
            swatches.addView(chip,LinearLayout.LayoutParams(dp(46),dp(46)).apply { marginEnd = dp(6) })
        }
        fun slider(title: String, min: Int, max: Int, value: Int, change: (Int) -> Unit) {
            val label = text("$title  ·  $value",14f,muted)
            controls.spacer(9)
            controls.addView(label)
            controls.addView(SeekBar(home).apply {
                contentDescription = title
                this.max = max-min
                progress = value-min
                progressTintList = ColorStateList.valueOf(accent)
                thumbTintList = ColorStateList.valueOf(accent)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, user: Boolean) {
                        if (user) { change(progress+min); label.text = "$title  ·  ${progress+min}"; changed() }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
            })
        }
        slider("Clock size",70,115,draft.clockSize) { draft.clockSize = it }
        slider("Clock height",-65,55,draft.clockY) { draft.clockY = it }
        slider("Photo zoom",100,170,draft.zoom) { draft.zoom = it }
        slider("Photo horizontal",-100,100,draft.panX) { draft.panX = it }
        slider("Photo vertical",-100,100,draft.panY) { draft.panY = it }
    }
}
