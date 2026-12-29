package com.oraik.brv

import android.graphics.*
import android.view.*
import android.animation.*
import android.provider.Settings
import android.content.Intent
import android.text.TextUtils
import android.text.TextPaint
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

class Dashboard(val home:Home):View(home) {
    var car:Bitmap?=null
    var sky:Bitmap?=null
    var scenes: List<Bitmap?> = emptyList()
    var photo:Bitmap?=null
    var front:Bitmap?=null
    private val p=TextPaint(3)
    private val prefs=home.prefs
    private val music get()=home.music
    private var mode=0
    private val white=Color.WHITE
    private val dim=0xffc2bec8.toInt()
    private val coral get() = home.theme.accent
    private val dark get() = home.theme.background
    private val layouts = HomeLayout.entries.associateWith(HomeGeometry::forLayout)
    private val geometry get() = layouts.getValue(home.theme.layout)
    val glass by lazy { GlassDashboard(home,this) }
    private val ribbon = Path()
    private val minute=SimpleDateFormat("HH:mm",Locale.US)
    private val date=SimpleDateFormat("EEE, d MMM",Locale.getDefault())
    private val seconds=SimpleDateFormat("ss",Locale.US)
    private var tone=0
    private var target=-1
    private var animation:ValueAnimator?=null
    private var lastMinute=-1L
    private val tick=object:Runnable{
        override fun run(){
            val now=System.currentTimeMillis()
            if(now/60000!=lastMinute){
                lastMinute=now/60000
                home.weather()
                changeSky()
            }
            if((mode==2 || music.playing) && isShown)invalidate()
            postDelayed(this,1000-now%1000)
        }
    }
    private val animateMusic=object:Runnable{
        override fun run() {
            val style=prefs.getInt("visualizer",0)
            val enabled=isShown && mode!=2 && (mode==1 || !home.glassActive) && music.playing && style!=0
            home.motion.update(enabled && style in 1..2)
            if(enabled)invalidate()
            postDelayed(this,if(enabled)55 else 350)
        }
    }
    fun start(){removeCallbacks(tick);removeCallbacks(animateMusic);post(tick);post(animateMusic)}
    fun stop(){removeCallbacks(tick);removeCallbacks(animateMusic);animation?.end()}
    private val fresh get()=System.currentTimeMillis()-prefs.getLong("at",0L)<7200000
    fun changeSky(){
        val hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val fixed=prefs.getInt("palette",-1)
        val weather=when{
            hour<5 || hour>=20 -> 0xff142249.toInt()
            fresh && prefs.getInt("code",0)>=3 -> 0xff45546d.toInt()
            hour<8 -> 0xffe77c58.toInt()
            hour<17 -> 0xff388bd9.toInt()
            hour<19 -> 0xffef5335.toInt()
            else -> 0xff653a91.toInt()
        }
        val next=when{
            fixed>=0->Color.HSVToColor(floatArrayOf(fixed*18f,.8f,.85f))
            prefs.getBoolean("album",false)->music.albumTone?:weather
            else->weather
        }
        if(next!=target){
            target=next
            animation?.cancel()
            if(tone==0 || !isShown)tone=next
            else animation=ValueAnimator.ofArgb(tone,next).apply{
                duration=420
                addUpdateListener{tone=it.animatedValue as Int;invalidate()}
                start()
            }
        }
        invalidate()
    }
    fun page(n:Int){
        mode=n
        invalidate()
    }
    private fun paint(color:Int){
        p.reset();p.isAntiAlias=true;p.isFilterBitmap=true;p.color=color
    }
    private fun Canvas.box(x:Float,y:Float,w:Float,h:Float,color:Int,r:Float=22f){
        paint(color);drawRoundRect(x,y,x+w,y+h,r,r,p)
    }
    private fun Canvas.txt(s:String,x:Float,y:Float,size:Float,color:Int=white,center:Boolean=false,max:Float=1200f,bold:Boolean=false){
        paint(color);p.textSize=size;p.typeface=if(bold)Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium",0)
        p.textAlign=if(center) Paint.Align.CENTER else Paint.Align.LEFT
        drawText(TextUtils.ellipsize(s,p,max,TextUtils.TruncateAt.END).toString(),x,y,p)
    }
    private fun Canvas.image(b:Bitmap?,r:RectF,radius:Float=0f){
        if(b==null)return
        paint(white)
        val scale=max(r.width()/b.width,r.height()/b.height)
        val dx=(r.width()-scale*b.width)/2
        val dy=(r.height()-scale*b.height)/2
        save()
        if(radius==0f)clipRect(r) else clipPath(Path().apply{addRoundRect(r,radius,radius,Path.Direction.CW)})
        drawBitmap(b,null,RectF(r.left+dx,r.top+dy,r.right-dx,r.bottom-dy),p);restore()
    }
    fun drawWallpaperPreview(canvas: Canvas, width: Int, height: Int, draft: WallpaperDraft) {
        val scale = min(width/680f,height/535f)
        canvas.drawColor(dark)
        canvas.save()
        canvas.translate((width-680*scale)/2,(height-535*scale)/2)
        canvas.scale(scale,scale)
        canvas.scene(false,draft)
        canvas.restore()
    }

    private fun Canvas.scene(full:Boolean, draft: WallpaperDraft? = null, proportions: Float = 1f){
        save()
        if(full)scale(1200f/680,675f/535)
        val bounds=RectF(0f,0f,680f,535f)
        val selectedPhoto=if(draft == null) photo else draft.photo
        val selectedFront=if(draft == null) front else draft.foreground
        val selectedPalette=draft?.palette ?: prefs.getInt("palette",-1)
        val sceneIndex=draft?.scene ?: prefs.getInt("scene",0)
        val hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val resolvedScene=if(sceneIndex==4) {
            when(hour) { in 5..8 -> 1; in 9..16 -> 3; in 17..19 -> 0; else -> 2 }
        } else sceneIndex
        val zoom=(draft?.zoom ?: prefs.getInt("zoom",100))/100f
        val panX=(draft?.panX ?: prefs.getInt("panX",0))/100f
        val panY=(draft?.panY ?: prefs.getInt("panY",0))/100f
        fun photoLayer(bitmap: Bitmap?) {
            if (bitmap == null) return
            val scale=max(bounds.width()/bitmap.width,bounds.height()/bitmap.height)*zoom
            val overflowX=bitmap.width*scale-bounds.width()
            val overflowY=bitmap.height*scale-bounds.height()
            val x=-overflowX*(1+panX)/2
            val y=-overflowY*(1+panY)/2
            save()
            clipRect(bounds)
            paint(white)
            drawBitmap(bitmap,null,RectF(x,y,x+bitmap.width*scale,y+bitmap.height*scale),p)
            restore()
        }
        if(selectedPhoto!=null)photoLayer(selectedPhoto) else image(scenes.getOrNull(resolvedScene-1) ?: sky,bounds)
        if(selectedPhoto==null){
            val skyTint=when {
                draft==null -> tone
                selectedPalette>=0 -> Color.HSVToColor(floatArrayOf(selectedPalette*18f,.8f,.85f))
                else -> if(prefs.getInt("palette",-1)<0) tone else 0xff914748.toInt()
            }
            paint(skyTint)
            val tintColor=if(resolvedScene==0 || selectedPalette>=0 || prefs.getBoolean("album",false))skyTint else skyTint and 0x55ffffff
            val middleAlpha=(Color.alpha(tintColor)*.62f).toInt()
            val middle=(tintColor and 0x00ffffff) or (middleAlpha shl 24)
            p.shader=LinearGradient(0f,0f,0f,270f,intArrayOf(tintColor,middle,0),floatArrayOf(0f,.62f,1f),Shader.TileMode.CLAMP)
            drawRect(bounds,p)
        }
        box(0f,0f,680f,535f,0x27000000,0f)
        val time=Date()
        val temp=if(fresh)prefs.getString("temp","") else if(prefs.getString("city","").isNullOrEmpty())"Set weather" else "Offline"
        txt(date.format(time)+"    |    "+temp,340f,49f,25f,white,true,640f)
        val carTop=514f-298f*proportions
        val clockY=237f+(if(selectedPhoto==null)(carTop-216f)*.86f else 0f) +
            (draft?.clockY ?: prefs.getInt("clockY",prefs.getInt("height",0)*22))
        fun clock(){
            val f=draft?.font ?: prefs.getInt("clockFont",-1)
            val selectedFinish=draft?.clockFinish ?: prefs.getInt("clockFinish",-1)
            val finish=if(selectedFinish>=0)selectedFinish else if(home.theme.name=="Flux Glass")1 else 0
            paint(if(finish==2) coral else white)
            p.typeface=home.clockFonts.get(if(f<0) home.theme.font else f)
            p.textAlign=Paint.Align.CENTER
            p.textSize=190f*(draft?.clockSize ?: prefs.getInt("clockSize",100))/100f
            val label=minute.format(time)
            if(p.measureText(label)>610f)p.textSize*=610f/p.measureText(label)
            p.setShadowLayer(7f,0f,2f,0x66000000)
            if(finish==1)p.shader=LinearGradient(0f,clockY-p.textSize*.75f,0f,clockY,
                intArrayOf(white,0xffe3ebff.toInt(),0xc4a8c0ec.toInt()),null,Shader.TileMode.CLAMP)
            save()
            scale(1f,proportions,340f,clockY)
            drawText(label,340f,clockY,p)
            restore()
        }
        val depth=draft?.depth ?: prefs.getBoolean("depth",true)
        if(depth)clock()
        if(selectedPhoto==null){
            val dest=RectF(38f,carTop,642f,514f)
            paint(0x90000000.toInt());drawOval(67f,453f,625f,507f,p)
            car?.let {paint(white);drawBitmap(it,null,dest,p)}
            if(prefs.getBoolean("lights",false)){
                save()
                translate(0f,carTop)
                scale(1f,proportions)
                translate(0f,-216f)
                for(x in listOf(440f,601f)){
                    paint(white)
                    p.shader=RadialGradient(x,353f,47f,intArrayOf(white,0xffffedbc.toInt(),0x66ffda88,0x00ffcf88),floatArrayOf(0f,.12f,.39f,1f),Shader.TileMode.CLAMP)
                    drawCircle(x,353f,47f,p)
                }
                restore()
            }
        }else if(depth)photoLayer(selectedFront)
        if(!depth)clock()
        restore()
    }
    private fun Canvas.transport(x:Float,y:Float,dir:Int){
        save();translate(x,y)
        if(dir==0){
            paint(white);drawCircle(0f,0f,42f,p)
            if(music.playing){
                box(-13f,-16f,9f,32f,dark,2f);box(4f,-16f,9f,32f,dark,2f)
                restore();return
            }
            translate(4f,0f);paint(dark)
        }else{
            scale(dir.toFloat(),1f);box(12f,-12f,4f,24f,white,1f);paint(white)
        }
        drawPath(Path().apply{moveTo(-12f,-15f);lineTo(11f,0f);lineTo(-12f,15f);close()},p)
        restore()
    }
    private fun elapsed(ms:Long) = "%d:%02d".format(ms/60000,ms/1000%60)
    private fun Canvas.player(){
        val m=music
        val theme=home.theme
        box(0f,0f,502f,400f,theme.panel,theme.radius)
        if(theme.name=="Flux Glass"){
            paint(white)
            p.shader=LinearGradient(0f,0f,502f,400f,0x40c7d8ff,0x00607fea,Shader.TileMode.CLAMP)
            drawRoundRect(0f,0f,502f,400f,theme.radius,theme.radius,p)
        }
        txt(if(m.title==null)"Bluetooth Audio" else "Now playing",30f,50f,25f,white,false,380f,true)
        visualizeMusic()
        if(m.artwork!=null) image(m.artwork,RectF(28f,79f,195f,246f),17f)
        else {
            image(sky,RectF(28f,79f,195f,246f),17f)
            box(28f,79f,167f,167f,0x444c1930,17f)
            txt("♫",111f,192f,87f,white,true)
        }
        txt(m.title?:"Bluetooth music",218f,145f,29f,white,false,266f,true)
        txt(m.artist?:m.source,218f,186f,21f,dim,false,265f)
        if(m.duration>0 && m.position>=0){
            box(30f,271f,442f,5f,0xff59525c.toInt())
            box(30f,271f,442f*m.position/m.duration,5f,coral)
            txt(elapsed(m.position),30f,300f,17f,dim)
            txt(elapsed(m.duration),443f,300f,17f,dim,true)
        } else box(30f,271f,442f,2f,0x33ffffff)
        transport(117f,341f,-1);transport(251f,341f,0);transport(385f,341f,1)
    }

    private fun Canvas.visualizeMusic() {
        val style=prefs.getInt("visualizer",0)
        val live=style in 1..2 && home.motion.hasSignal
        val pulse=style==3 && music.playing
        if(style==0 || (!live && !pulse)) {
            if (style in 1..2 && music.playing) txt("No audio signal",370f,232f,15f,dim)
            return
        }
        val bands=home.motion.bands
        val phase=android.os.SystemClock.uptimeMillis()/260.0
        if(style==2) {
            ribbon.rewind()
            for(i in bands.indices){
                val x=222f+i*17f
                val y=225f+(if(i%2==0)1 else -1)*bands[i]*26
                if(i==0)ribbon.moveTo(x,y) else ribbon.lineTo(x,y)
            }
            paint(coral);p.style=Paint.Style.STROKE;p.strokeWidth=3f;p.strokeJoin=Paint.Join.ROUND
            drawPath(ribbon,p)
        } else {
            for(i in bands.indices){
                val strength=if(pulse)(.34+.23*sin(phase+i*.65)).toFloat() else bands[i]
                val h=3f+strength*39f
                box(222f+i*16f,243f-h,8f,h,coral,3f)
            }
        }
    }
    private val icons=listOf("⚙","➤","♫","▣","★","◆","☰","✦")
    override fun onDraw(c:Canvas)=with(c){
        val pack = home.glassPack
        if (mode == 0 && pack != null && home.glassActive) {
            glass.draw(c,width,height,pack,home.glassStyle)
            return
        }
        drawColor(dark)
        save();scale(width/1200f,height/675f)
        when(mode){
            0->{
                val g=geometry
                val theme=home.theme
                save()
                clipRect(g.scene)
                translate(g.scene.left,g.scene.top)
                scale(g.scene.width()/680f,g.scene.height()/535f)
                scene(false, proportions = (g.scene.width()/680f)/(g.scene.height()/535f))
                restore()
                if (theme.layout==HomeLayout.RAIL) {
                    box(g.player.left,12f,g.player.width(),g.projection.top-24,theme.panel,theme.radius)
                }
                save()
                translate(g.player.left,g.player.top)
                scale(g.player.width()/502f,g.player.height()/400f)
                player()
                restore()
                box(g.projection.left,g.projection.top,g.projection.width(),g.projection.height(),theme.panel,theme.radius)
                box(g.palette.left,g.palette.top,g.palette.width(),g.palette.height(),theme.panel,theme.radius)
                txt("◇  "+home.label(5),g.projection.centerX(),g.projection.centerY()+9f,25f,white,true,g.projection.width()-12,true)
                val album=prefs.getBoolean("album",false)
                val fixed=prefs.getInt("palette",-1)>=0
                val badge=if(fixed)"Palette" else if(album)"♫  Album" else "Weather"
                txt(badge,g.palette.centerX(),g.palette.centerY()+9f,24f,if(album && !fixed)coral else white,true,g.palette.width()-12)
                for(i in 0..4){
                    val tile=g.dock[i]
                    if(theme.layout!=HomeLayout.SPLIT) {
                        box(tile.left,tile.top,tile.width(),tile.height(),theme.panel,theme.radius)
                    }
                    val x=tile.centerX()
                    val y=tile.centerY()-18f
                    if(i==4){
                        paint(white)
                        for(j in -1..1)for(k in -1..1)drawCircle(x+j*13,y+k*13,4.2f,p)
                    }else if(prefs.getInt("icon$i",i)==3){
                        box(x-24,y-16,48f,32f,white,6f);box(x-20,y-12,40f,24f,dark,3f)
                        box(x-15,y-6,15f,3f,white);box(x-15,y+2,15f,3f,white)
                        drawCircle(x+10,y,6f,p);p.strokeWidth=4f;drawLine(x-22,y-13,x+16,y-26,p)
                    }else txt(icons[prefs.getInt("icon$i",i).coerceIn(icons.indices)],x,y+16,48f,white,true)
                    txt(home.label(i),x,y+52,if(theme.layout==HomeLayout.RAIL)16f else 22f,white,true,tile.width()-12,true)
                }
            }
            1->{
                image(music.artwork?:sky,RectF(0f,0f,1200f,675f))
                drawColor(0xe4110e16.toInt())
                box(22f,20f,143f,57f,0xff28232d.toInt())
                txt("‹  Home",94f,57f,24f,white,true)
                txt("Music",600f,58f,31f,white,true,bold=true)
                box(951f,20f,224f,57f,0xff28232d.toInt())
                txt("Factory player",1063f,57f,24f,white,true)
                val bounds=RectF(60f,119f,500f,609f)
                val layered=prefs.getBoolean("depth",true)
                val art=music.artwork
                val builtin=art==null && photo==null
                if(layered && !builtin)txt(minute.format(Date()),280f,135f,105f,white,true)
                image(art?:photo?:sky,bounds,32f)
                if(builtin){
                    if(layered)txt(minute.format(Date()),280f,347f,117f,white,true)
                    image(car,RectF(60f,331f,500f,548f),15f)
                }
                if(!layered)txt(minute.format(Date()),280f,238f,105f,white,true)
                save();translate(539f,119f);scale(1.22f,1.22f);player();restore()
            }
            else->{
                scene(true);txt("‹   Home",20f,49f,22f)
                txt(seconds.format(Date()),1122f,178f,48f)
            }
        }
        restore()
    }
    private val touch=GestureDetector(home,object:GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e:MotionEvent)=true
        override fun onLongPress(e:MotionEvent){
            if(mode!=0)return
            if (home.glassActive) {
                home.editGlass()
                return
            }
            val x=e.x*1200/width;val y=e.y*675/height
            val slot=geometry.dock.indexOfFirst { it.contains(x,y) }
            if(slot in 0..3){
                home.menu("Edit shortcut",listOf("Choose app","Change white icon")){ action->
                    if(action==0)home.pick(slot) else home.menu("Choose icon",icons){ n->
                        prefs.edit().putInt("icon$slot",n).apply()
                        invalidate()
                    }
                }
            }else if(geometry.scene.contains(x,y)) home.wallpaper() else home.settings()
        }
        override fun onSingleTapUp(e:MotionEvent):Boolean {
            val x=e.x*1200/width;val y=e.y*675/height
            if (mode == 0 && home.glassActive) {
                glass.tap(x,y,home.glassStyle)
                return true
            }
            val g=geometry
            val slot=g.dock.indexOfFirst { it.contains(x,y) }
            when {
                mode==2->page(0)
                mode==1 && y<100 && x>820->home.launch(6)
                mode==1 && x<170 && y<100->page(0)
                mode==1 && x>=539 && y>=119 && y<607->playerTap((x-539)/1.22f,(y-119)/1.22f)
                mode==1->Unit
                slot>=0->home.launch(slot)
                g.scene.contains(x,y)->{
                    val sceneY=(y-g.scene.top)*535f/g.scene.height()
                    when {
                        sceneY<75 -> home.city()
                        sceneY<222 -> page(2)
                        photo==null -> home.toggle("lights")
                        else -> home.wallpaper()
                    }
                }
                g.player.contains(x,y)->playerTap((x-g.player.left)*502f/g.player.width(),(y-g.player.top)*400f/g.player.height())
                g.projection.contains(x,y)->home.launch(5)
                g.palette.contains(x,y)->{
                    prefs.edit().putInt("palette",-1).apply()
                    home.toggle("album")
                    if(prefs.getBoolean("album",false) && music.albumTone==null) home.toast("Waiting for artwork • using local sky")
                }
            }
            return true
        }
    })
    private fun playerTap(x:Float,y:Float){
        when{
            y>=300 -> music.press(if(x<184)-1 else if(x>318)1 else 0)
            x<206 && mode==0 -> page(1)
            music.title==null -> home.musicSettings()
            else->page(1)
        }
    }
    override fun onTouchEvent(event:MotionEvent)=touch.onTouchEvent(event)
}
