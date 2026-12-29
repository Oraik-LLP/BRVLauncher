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
    val music by lazy { Playback(this) }
    lateinit var screen: Dashboard
    val defaults = listOf("Settings","Maps","Music","Radio","All Apps","ZLink5","BT Music")
    private var apps = listOf<Pair<String,ComponentName>>()
    fun label(i:Int) = prefs.getString("label$i",defaults[i])!!
    fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    fun open(intent:Intent) {
        try { startActivity(intent) } catch (_:Exception) { toast("Unavailable on this stereo") }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        screen = Dashboard(this)
        setContentView(screen)
        loadScene()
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
        thread {
            val entries = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
                .filter { it.activityInfo.packageName != packageName }
                .map { it.loadLabel(packageManager).toString() to ComponentName(it.activityInfo.packageName,it.activityInfo.name) }
                .sortedBy { it.first.lowercase() }
            runOnUiThread { apps = entries }
        }
    }
    override fun onStop(){ screen.stop(); music.stop(); super.onStop() }
    override fun onNewIntent(intent:Intent){ super.onNewIntent(intent); screen.page(0) }
    @Deprecated("Home")
    override fun onBackPressed(){ screen.page(0) }
    fun menu(title:String,items:List<String>,action:(Int)->Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()){_,i->action(i)}
            .setNegativeButton("Close",null).show()
    }
    fun pick(slot:Int=-1) {
        val entries=apps
        val options=entries.map{it.first}
        menu(if(slot<0)"All Apps" else "Choose shortcut", if(slot<0) options else listOf("Restore "+defaults[slot])+options) { n->
            if(slot<0) open(Intent.makeMainActivity(entries[n].second))
            else {
                val item=entries.getOrNull(n-1)
                prefs.edit().putString("slot$slot",item?.second?.flattenToString()).putString("label$slot",item?.first).apply()
                screen.invalidate()
            }
        }
    }
    fun launch(i:Int) {
        val custom=prefs.getString("slot$i",null)?.let { ComponentName.unflattenFromString(it) }
        if(custom!=null) { open(Intent.makeMainActivity(custom)); return }
        when(i){
            0 -> settings()
            2 -> screen.page(1)
            4 -> pick()
            else -> {
                val match=when(i){
                    1 -> Regex("maps|waze",RegexOption.IGNORE_CASE)
                    3 -> Regex("radio|^fm$",RegexOption.IGNORE_CASE)
                    5 -> Regex("zlink|tlink",RegexOption.IGNORE_CASE)
                    else -> Regex("bluetooth|bt music|btmusic",RegexOption.IGNORE_CASE)
                }
                val app=apps.firstOrNull { match.containsMatchIn(it.first) }
                if(app==null) pick(i) else open(Intent.makeMainActivity(app.second))
            }
        }
    }
    fun settings() {
        menu("BR-V Home",listOf("Wallpaper & depth","Dock shortcuts","Music access • Android media sessions",
            "Factory Bluetooth player","Weather location","System settings","Default home app","Bluetooth settings")){ i->
            when(i){
                0-> wallpaperMenu()
                1->menu("Choose a position",listOf("Left • "+label(0),label(1),label(2),label(3),"ZLink5 shortcut","Bluetooth player")) {
                    pick(if(it<4)it else it+1)
                }
                2-> open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                3-> launch(6)
                4-> city()
                5-> open(Intent(Settings.ACTION_SETTINGS))
                6-> open(Intent(Settings.ACTION_HOME_SETTINGS))
                7-> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
        }
    }
    fun toggle(key:String,initial:Boolean=false) {
        prefs.edit().putBoolean(key,!prefs.getBoolean(key,initial)).apply()
        screen.changeSky()
    }
    private fun wallpaperMenu(){
        menu("Wallpaper & depth",listOf("BR-V • Automatic sky","BR-V • 20 sky colors","Import from Gallery or Files",
            if(prefs.getBoolean("depth",true))"☑ Depth effect" else "☐ Depth effect","Adjust clock height")){
            when(it){
                0-> scene(-1)
                1-> menu("Sky palette",listOf("Scarlet","Ember","Apricot","Honey","Lime","Fern","Jade","Mint","Lagoon","Cyan","Ice","Azure","Cobalt","Midnight","Violet","Iris","Orchid","Berry","Rose","Ruby")){ n->scene(n) }
                2->startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),42)
                3->toggle("depth",true)
                4->menu("Clock height",listOf("High","Standard","Low")){ n->prefs.edit().putInt("height",n-1).apply();screen.invalidate()}
            }
        }
    }
    private fun scene(n:Int){
        prefs.edit().putBoolean("custom",false).putInt("palette",n).apply()
        screen.photo=null; screen.front=null;screen.changeSky()
    }
    private fun loadScene(){
        thread {
            fun asset(name:String)=assets.open(name).use { BitmapFactory.decodeStream(it) }
            val back=asset("sky.png")
            val auto=asset("car.png")
            val photo=if(prefs.getBoolean("custom",false)) BitmapFactory.decodeFile(File(filesDir,"photo.png").path) else null
            val fg=photo?.let { BitmapFactory.decodeFile(File(filesDir,"front.png").path) }
            runOnUiThread {screen.sky=back;screen.car=auto;screen.photo=photo;screen.front=fg;screen.changeSky()}
        }
    }
    @Deprecated("Gallery")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        val uri=data?.data?:return
        if(requestCode!=42 || resultCode!=RESULT_OK)return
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
                    val previous=screen.photo; val old=screen.front
                    screen.photo=photo;screen.front=fg;screen.changeSky()
                    fun undo(){screen.photo=previous;screen.front=old;screen.changeSky()}
                    val box=CheckBox(this).apply {
                        text=if(fg==null)"No clear subject • flat wallpaper" else "Depth effect"
                        isEnabled=fg!=null;isChecked=fg!=null
                        setOnCheckedChangeListener {_,on->screen.front=if(on)fg else null; screen.invalidate()}
                    }
                    val dialog=AlertDialog.Builder(this).setView(box).setNegativeButton("Cancel"){_,_->undo()}
                        .setOnCancelListener{undo()}.setPositiveButton("Apply"){_,_->
                            val depth=box.isChecked
                            screen.front=fg
                            prefs.edit().putBoolean("depth",depth).apply()
                            thread {
                                runCatching {
                                    fun save(img:Bitmap,file:String) = File(filesDir,file).outputStream().use { check(img.compress(Bitmap.CompressFormat.PNG,100,it)) }
                                    save(photo,"photo.png")
                                    if(fg!=null)save(fg,"front.png") else File(filesDir,"front.png").delete()
                                    prefs.edit().putBoolean("custom",true).apply()
                                }.onFailure {runOnUiThread { toast("Could not save wallpaper") }}
                            }
                        }.show()
                    dialog.window?.apply {setGravity(Gravity.RIGHT);setDimAmount(0f);setLayout((screen.width*.42).toInt(),-2)}
                }
            }.onFailure {runOnUiThread {toast("Could not read image")}}
        }
    }
    private fun city(){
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
}
