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
    var photo:Bitmap?=null
    var front:Bitmap?=null
    private val p=TextPaint(3)
    private val prefs=home.prefs
    private val music get()=home.music
    private var mode=0
    private val white=Color.WHITE
    private val dim=0xffc2bec8.toInt()
    private val coral=0xffff8583.toInt()
    private val dark=0xff17161c.toInt()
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
            if(mode==2 || music.playing)invalidate()
            postDelayed(this,1000-now%1000)
        }
    }
    fun start(){removeCallbacks(tick);post(tick)}
    fun stop(){removeCallbacks(tick);animation?.end()}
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
            prefs.getBoolean("album",false)->music.tint?:weather
            fixed>=0->Color.HSVToColor(floatArrayOf(fixed*18f,.8f,.85f))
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
        alpha=.72f
        animate().alpha(1f).setDuration(160).start()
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
    private fun Canvas.scene(full:Boolean){
        save()
        if(full)scale(1200f/680,675f/535)
        val bounds=RectF(0f,0f,680f,535f)
        image(photo?:sky,bounds)
        if(photo==null){
            paint(tone)
            p.shader=LinearGradient(0f,0f,0f,270f,intArrayOf(tone,Color.argb(160,Color.red(tone),Color.green(tone),Color.blue(tone)),0),floatArrayOf(0f,.62f,1f),Shader.TileMode.CLAMP)
            drawRect(bounds,p)
        }
        box(0f,0f,680f,535f,0x27000000,0f)
        val time=Date()
        val temp=if(fresh)prefs.getString("temp","") else if(prefs.getString("city","").isNullOrEmpty())"Set weather" else "Offline"
        txt(date.format(time)+"    |    "+temp,340f,49f,25f,white,true,640f)
        val clockY=237f+prefs.getInt("height",0)*22
        fun clock(){
            paint(white);p.typeface=Typeface.DEFAULT_BOLD;p.textAlign=Paint.Align.CENTER
            p.textSize=190f;p.setShadowLayer(10f,0f,3f,0x55000000)
            drawText(minute.format(time),340f,clockY,p)
        }
        val depth=prefs.getBoolean("depth",true)
        if(depth)clock()
        if(photo==null){
            val dest=RectF(38f,216f,642f,514f)
            paint(0x90000000.toInt());drawOval(67f,453f,625f,507f,p)
            car?.let {paint(white);drawBitmap(it,null,dest,p)}
            if(prefs.getBoolean("lights",false)){
                for(x in listOf(440f,601f)){
                    paint(white)
                    p.shader=RadialGradient(x,353f,47f,intArrayOf(white,0xffffedbc.toInt(),0x66ffda88,0x00ffcf88),floatArrayOf(0f,.12f,.39f,1f),Shader.TileMode.CLAMP)
                    drawCircle(x,353f,47f,p)
                }
            }
        }else if(depth)image(front,bounds)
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
        val desc=m.info?.description
        box(0f,0f,502f,400f,0xff1d191f.toInt(),28f)
        txt(if(m.controller==null)"Bluetooth Audio" else "Now playing",30f,50f,25f,white,false,380f,true)
        for(i in 0..3){
            val h=if(m.playing)listOf(13f,25f,18f,10f)[i] else 6f
            box(436f+i*9,47f-h,5f,h,coral,3f)
        }
        if(m.cover!=null) image(m.cover,RectF(28f,79f,195f,246f),17f)
        else {
            image(sky,RectF(28f,79f,195f,246f),17f)
            box(28f,79f,167f,167f,0x444c1930,17f)
            txt("♫",111f,192f,87f,white,true)
        }
        txt(desc?.title?.toString()?:"Ready to play",218f,145f,29f,white,false,266f,true)
        txt(desc?.subtitle?.toString()?:if(!m.access)"Enable music access" else "Open factory player",218f,186f,21f,dim,false,265f)
        if(m.duration>0 && m.position>=0){
            box(30f,271f,442f,5f,0xff59525c.toInt())
            box(30f,271f,442f*m.position/m.duration,5f,coral)
            txt(elapsed(m.position),30f,300f,17f,dim)
            txt(elapsed(m.duration),443f,300f,17f,dim,true)
        } else box(30f,271f,442f,2f,0x33ffffff)
        transport(117f,341f,-1);transport(251f,341f,0);transport(385f,341f,1)
    }
    private val icons=listOf("⚙","➤","♫","▣","★","◆","☰","✦")
    override fun onDraw(c:Canvas)=with(c){
        drawColor(0xff101015.toInt())
        save();scale(width/1200f,height/675f)
        when(mode){
            0->{
                scene(false)
                save();translate(687f,12f);player();restore()
                box(687f,425f,266f,94f,0xff28272e.toInt())
                box(965f,425f,224f,94f,0xff28272e.toInt())
                txt("◇  "+home.label(5),820f,481f,29f,white,true,244f,true)
                val album=prefs.getBoolean("album",false)
                val badge=if(album)"♫  Album" else if(prefs.getInt("palette",-1)>=0)"Palette" else "☁  Weather"
                txt(badge,1077f,481f,25f,if(album)coral else white,true)
                box(0f,535f,1200f,1f,0x44ffffff)
                for(i in 0..4){
                    val x=120f+i*240
                    if(i==4){
                        paint(white)
                        for(j in -1..1)for(k in -1..1)drawCircle(x+j*16,585f+k*16,4.8f,p)
                    }else if(prefs.getInt("icon$i",i)==3){
                        box(x-24,570f,48f,32f,white,6f);box(x-20,574f,40f,24f,dark,3f)
                        box(x-15,580f,15f,3f,white);box(x-15,588f,15f,3f,white)
                        drawCircle(x+10,586f,6f,p);p.strokeWidth=4f;drawLine(x-22,573f,x+16,560f,p)
                    }else txt(icons[prefs.getInt("icon$i",i)],x,603f,54f,white,true)
                    txt(home.label(i),x,647f,23f,white,true,218f,true)
                }
            }
            1->{
                image(music.cover?:sky,RectF(0f,0f,1200f,675f))
                drawColor(0xc5110e16.toInt())
                txt("‹   Home",36f,56f,29f)
                txt("Factory player",915f,56f,26f)
                val bounds=RectF(76f,194f,476f,594f)
                val layered=prefs.getBoolean("depth",true)
                val art=music.cover
                val builtin=art==null && photo==null
                if(layered && !builtin)txt(minute.format(Date()),276f,207f,117f,white,true)
                image(art?:photo?:sky,bounds,32f)
                if(builtin){
                    if(layered)txt(minute.format(Date()),276f,332f,117f,white,true)
                    image(car,RectF(76f,317f,476f,515f),15f)
                }
                if(!layered)txt(minute.format(Date()),276f,171f,117f,white,true)
                save();translate(539f,131f);scale(1.22f,1.22f);player();restore()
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
            val x=e.x*1200/width;val y=e.y*675/height
            if(y>=535 && x<960){
                val slot=(x/240).toInt()
                home.menu("Edit shortcut",listOf("Choose app","Change white icon")){ action->
                    if(action==0)home.pick(slot) else home.menu("Choose icon",icons){ n->
                        prefs.edit().putInt("icon$slot",n).apply()
                        invalidate()
                    }
                }
            }else home.settings()
        }
        override fun onSingleTapUp(e:MotionEvent):Boolean {
            val x=e.x*1200/width;val y=e.y*675/height
            when {
                mode==2->page(0)
                mode==1 && y<100 && x>820->home.launch(6)
                mode==1 && (x<539 || y<100)->page(0)
                mode==1->playerTap((x-539)/1.22f,(y-131)/1.22f)
                y>=535->home.launch((x/240).toInt().coerceIn(0,4))
                x<680 && y<75->home.settings()
                x<680 && y<222->page(2)
                x<680 && photo==null->home.toggle("lights")
                x<680->home.settings()
                y<420->playerTap(x-687,y-12)
                x<960->home.launch(5)
                else->{
                    prefs.edit().putInt("palette",-1).apply()
                    home.toggle("album")
                    if(prefs.getBoolean("album",false) && music.tint==null) home.toast("Waiting for artwork • using local sky")
                }
            }
            return true
        }
    })
    private fun playerTap(x:Float,y:Float){
        when{
            y>=300 -> music.press(if(x<184)-1 else if(x>318)1 else 0)
            x<206 && mode==0 -> page(1)
            !music.access->home.open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            music.controller==null -> home.launch(6)
            else->page(1)
        }
    }
    override fun onTouchEvent(event:MotionEvent)=touch.onTouchEvent(event)
}
