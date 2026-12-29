package com.oraik.brv

import android.app.*
import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import com.oraik.vinylz.SubjectModel
import java.io.File
import kotlin.concurrent.thread
import org.json.JSONObject
import java.net.URL

class Home : Activity() {
    val prefs by lazy { getSharedPreferences("home",0) }
    val music by lazy { Playback(this, prefs) { screen.changeSky() } }
    val motion by lazy { AudioMotion(this) }
    val clockFonts by lazy { ClockFonts(this) }
    val theme get() = DriveTheme.choices[prefs.getInt("theme",0).coerceIn(DriveTheme.choices.indices)]
    private val packStore by lazy { ThemePackStore(this) }
    var glassPack: ThemePack? = null
        private set
    val glassActive get() = glassPack != null && prefs.getBoolean("glassActive",false)
    var glassStyle = GlassStyle()
        private set
    private var importingTheme = false
    lateinit var screen: Dashboard
    lateinit var root: FrameLayout
    private val panels by lazy { Panels(this) }
    val defaults = listOf("Settings","Maps","Music","Radio","All Apps","ZLink5","BT Music","Car settings")
    var apps = listOf<Pair<String,ComponentName>>()
        private set
    private var savingWallpaper = false
    private val iconWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val iconCache = android.util.LruCache<ComponentName, android.graphics.drawable.Drawable.ConstantState>(96)
    fun loadAppIcon(component: ComponentName, view: ImageView) {
        val cached = iconCache.get(component)
        if (cached != null) { view.setImageDrawable(cached.newDrawable(resources)); return }
        iconWorker.execute {
            val drawable = runCatching { packageManager.getActivityIcon(component) }.getOrNull()
            drawable?.constantState?.let { iconCache.put(component,it) }
            runOnUiThread { if (!isDestroyed && view.isAttachedToWindow) view.setImageDrawable(drawable) }
        }
    }
    fun label(i:Int) = prefs.getString("label$i",defaults[i])!!
    fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    fun open(intent:Intent) {
        try { startActivity(intent) } catch (_:Exception) { toast("Unavailable on this stereo") }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        glassPack = packStore.load()
        if (glassPack == null && prefs.getBoolean("glassActive",false)) {
            prefs.edit().remove("glassActive").apply()
        }
        glassStyle = GlassStyle.read(prefs)
        screen = Dashboard(this)
        root = FrameLayout(this)
        root.addView(screen, FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        loadScene()
        receiveImage(intent)
    }
    override fun onWindowFocusChanged(hasFocus:Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus) window.decorView.systemUiVisibility = 5894
    }
    override fun onStart(){
        super.onStart()
        music.start()
        screen.start()
        weather()
        refreshApps()
    }
    fun refreshApps(after: () -> Unit = {}) {
        thread {
            val entries = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
                .filter { it.activityInfo.packageName != packageName }
                .map { it.loadLabel(packageManager).toString() to ComponentName(it.activityInfo.packageName,it.activityInfo.name) }
                .distinctBy { it.first.lowercase() to it.second.packageName }
                .sortedBy { it.first.lowercase() }
            runOnUiThread {
                if (!isDestroyed) { apps = entries; after() }
            }
        }
    }
    override fun onStop(){ screen.stop(); motion.stop(); music.stop(); super.onStop() }
    override fun onDestroy() { iconWorker.shutdownNow(); music.close(); super.onDestroy() }
    override fun onNewIntent(intent:Intent){ super.onNewIntent(intent); panels.close(); screen.page(0); receiveImage(intent) }
    @Deprecated("Home")
    override fun onBackPressed(){ if (!panels.goBack()) screen.page(0) }
    fun menu(title:String,items:List<String>,action:(Int)->Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()){_,i->action(i)}
            .setNegativeButton("Close",null).show()
    }
    fun pick(slot:Int=-1) = panels.apps(slot)
    fun assign(slot:Int, item:Pair<String,ComponentName>?) {
        prefs.edit().putString("slot$slot",item?.second?.flattenToString()).putString("label$slot",item?.first).apply()
        screen.invalidate()
    }
    fun launch(i:Int) {
        val custom=prefs.getString("slot$i",null)?.let { ComponentName.unflattenFromString(it) }
        if(custom!=null) { open(Intent.makeMainActivity(custom)); return }
        when(i){
            0 -> settings()
            2 -> openMusic()
            4 -> pick()
            else -> {
                val match=when(i){
                    1 -> Regex("maps|waze",RegexOption.IGNORE_CASE)
                    3 -> Regex("radio|^fm$",RegexOption.IGNORE_CASE)
                    5 -> Regex("zlink|tlink",RegexOption.IGNORE_CASE)
                    6 -> Regex("bt\\s*music|bluetooth\\s*(music|audio)",RegexOption.IGNORE_CASE)
                    else -> Regex("^(car|vehicle)\\s*settings?$",RegexOption.IGNORE_CASE)
                }
                val app=apps.firstOrNull { match.containsMatchIn(it.first) }
                if(app==null) pick(i) else open(Intent.makeMainActivity(app.second))
            }
        }
    }
    fun openMusic() {
        val module = Intent(BtMusicModule.ACTION).setPackage(BtMusicModule.PACKAGE)
            .putExtra(BtMusicModule.THEME, if (glassActive) "glass" else "stock")
            .putExtra(BtMusicModule.ACCENT, glassPack?.takeIf { glassActive }?.accent(glassStyle.wallpaper) ?: theme.accent)
        try {
            startActivity(module)
        } catch (_: ActivityNotFoundException) {
            screen.page(1)
        } catch (_: SecurityException) {
            screen.page(1)
        }
    }
    fun settings() = panels.settings()
    fun wallpaper() = panels.wallpaper()
    fun editGlass() = panels.glass()
    fun importTheme() {
        if (importingTheme) return
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), THEME_PICKER)
        } catch (_: ActivityNotFoundException) {
            toast("No file picker installed")
        }
    }

    private fun installTheme(uri: Uri) {
        if (importingTheme || uri.scheme != "content") return
        importingTheme = true
        toast("Importing theme…")
        thread {
            val result = runCatching {
                requireNotNull(contentResolver.openInputStream(uri)).use(packStore::install)
            }
            runOnUiThread {
                importingTheme = false
                if (isDestroyed || isFinishing) return@runOnUiThread
                result.onSuccess {
                    glassPack = it
                    screen.invalidate()
                    panels.themes()
                    toast("BR-V Glass installed")
                }.onFailure { toast("Could not import a compatible BR-V Glass theme file") }
            }
        }
    }

    fun activateGlass(style: GlassStyle) {
        if (glassPack == null) return
        glassStyle = style
        prefs.edit().putBoolean("glassActive", true)
            .putBoolean("glassSerif", style.layout == GlassLayout.SERIF)
            .putInt("glassWallpaper", style.wallpaper)
            .putBoolean("glassDepth", style.depth)
            .putInt("glassClockSize", style.clockSize)
            .putBoolean("glassShowCar", style.showCar)
            .putString("glassWallpaperMode", style.wallpaperMode.name).apply()
        screen.page(0)
    }

    fun removeGlass(): Boolean {
        if (importingTheme) return false
        return runCatching { packStore.remove() }.onSuccess {
            prefs.edit().remove("glassActive").apply()
            glassPack = null
            screen.page(0)
        }.isSuccess
    }
    fun musicSettings() = panels.musicSettings()
    fun selectVisual(style: Int) {
        prefs.edit().putInt("visualizer",style).apply()
        if (style in 1..2 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),81)
        }
    }
    fun toggle(key:String,initial:Boolean=false) {
        prefs.edit().putBoolean(key,!prefs.getBoolean(key,initial)).apply()
        screen.changeSky()
    }
    fun importWallpaper() {
        openPicker()
    }
    @Suppress("DEPRECATION")
    private fun openPicker() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),42)
        } catch (_: ActivityNotFoundException) { toast("No image picker installed") }
    }
    @Suppress("DEPRECATION")
    private fun receiveImage(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND) {
            val image = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (image != null && image.scheme == "content") decodeWallpaper(image)
        }
    }

    fun applyWallpaper(draft: WallpaperDraft) {
        if (savingWallpaper) return
        savingWallpaper = true
        val old = prefs.getString("imageKey",null)
        val key = java.util.UUID.randomUUID().toString()
        val photo = draft.photo
        val foreground = draft.foreground
        val saved = draft.copy()
        thread {
            val result = runCatching {
                fun save(img:Bitmap, suffix:String) {
                    File(filesDir,"$key-$suffix.png").outputStream().use { check(img.compress(Bitmap.CompressFormat.PNG,100,it)) }
                }
                if (photo != null) {
                    save(photo,"photo")
                    if (foreground != null) save(foreground,"front")
                }
                check(prefs.edit().putString("imageKey",if(photo != null)key else null)
                    .putBoolean("custom",photo != null).putBoolean("depth",saved.depth)
                    .putInt("palette",saved.palette).putInt("zoom",saved.zoom).putInt("panX",saved.panX)
                    .putInt("panY",saved.panY).putInt("clockY",saved.clockY).putInt("clockSize",saved.clockSize)
                    .putInt("clockFont",saved.font).putInt("clockFinish",saved.clockFinish).putInt("scene",saved.scene).commit())
                if (old != null && old != key) {
                    File(filesDir,"$old-photo.png").delete()
                    File(filesDir,"$old-front.png").delete()
                }
            }
            runOnUiThread {
                savingWallpaper = false
                if (isDestroyed) return@runOnUiThread
                if (result.isSuccess) {
                    screen.photo=photo
                    screen.front=foreground
                    screen.changeSky()
                    panels.close()
                } else toast("Could not save wallpaper")
            }
        }
    }
    private fun loadScene(){
        thread {
            fun asset(name:String)=assets.open(name).use { BitmapFactory.decodeStream(it) }
            val back=asset("sky.png")
            val auto=asset("car.png")
            val prefix=prefs.getString("imageKey",null)?.let { "$it-" }.orEmpty()
            val photo=if(prefs.getBoolean("custom",false)) BitmapFactory.decodeFile(File(filesDir,"${prefix}photo.png").path) else null
            val fg=photo?.let { BitmapFactory.decodeFile(File(filesDir,"${prefix}front.png").path) }
            runOnUiThread {screen.sky=back;screen.car=auto;screen.photo=photo;screen.front=fg;screen.changeSky()}
            val scenes = (1..3).map { index -> runCatching { asset("scene-$index.webp") }.getOrNull() }
            runOnUiThread { if (!isDestroyed) { screen.scenes=scenes; screen.invalidate() } }
        }
    }
    @Deprecated("Gallery")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        val uri=data?.data?:return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            42 -> decodeWallpaper(uri)
            THEME_PICKER -> installTheme(uri)
        }
    }
    private fun decodeWallpaper(uri: Uri) {
        toast("Preparing wallpaper…")
        thread {
            runCatching {
                val photo=ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,uri)){ decoder,info,_->
                    decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                    val size=info.size
                    val scale=minOf(1f,1400f/maxOf(size.width,size.height))
                    decoder.setTargetSize(maxOf(1,(size.width*scale).toInt()),maxOf(1,(size.height*scale).toInt()))
                }
                val mask=runCatching { SubjectModel(this).alpha(photo) }.getOrNull()
                val fg=mask?.let {
                    Bitmap.createBitmap(photo.width,photo.height,Bitmap.Config.ARGB_8888).also { result->
                        val c=Canvas(result)
                        c.drawBitmap(photo,0f,0f,null)
                        c.drawBitmap(it,null,Rect(0,0,photo.width,photo.height),Paint(3).apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
                    }
                }
                runOnUiThread {
                    if(isDestroyed || isFinishing)return@runOnUiThread
                    panels.wallpaper(photo,fg,imported=true)
                }
            }.onFailure {runOnUiThread {toast("Could not read image")}}
        }
    }
    fun city(){
        val input=EditText(this).apply{hint="City";setText(prefs.getString("city",""));setSingleLine()}
        AlertDialog.Builder(this).setTitle("Weather via Open-Meteo").setMessage("Enter a city for hourly updates. Leave blank to use only local time.")
            .setView(input).setPositiveButton("Save"){_,_->
                prefs.edit().putString("city",input.text.toString().trim()).remove("at").remove("temp").apply()
                screen.changeSky();weather()
            }.setNegativeButton("Cancel",null).show()
    }
    private var attempt=0L
    private var lastCity=""
    fun weather(){
        val name=prefs.getString("city","").orEmpty()
        val now=System.currentTimeMillis()
        if(name.isBlank() || now-prefs.getLong("at",0)<3600000 || (lastCity==name && now-attempt<300000))return
        lastCity=name;attempt=now
        thread {
            runCatching {
                fun json(url:String)=URL(url).openConnection().apply{connectTimeout=5000;readTimeout=5000}
                    .getInputStream().bufferedReader().use { JSONObject(it.readText()) }
                val place=json("https://geocoding-api.open-meteo.com/v1/search?name="+Uri.encode(name)+"&count=1").getJSONArray("results").getJSONObject(0)
                val current=json("https://api.open-meteo.com/v1/forecast?latitude="+place.getDouble("latitude")+"&longitude="+place.getDouble("longitude")+"&current=temperature_2m,weather_code").getJSONObject("current")
                if(name==prefs.getString("city","")) {
                    prefs.edit().putLong("at",now).putInt("code",current.getInt("weather_code")).putString("temp",current.getDouble("temperature_2m").toInt().toString()+"°C").apply()
                    runOnUiThread{screen.changeSky()}
                }
            }
        }
    }

    private companion object {
        const val THEME_PICKER = 43
    }
}
