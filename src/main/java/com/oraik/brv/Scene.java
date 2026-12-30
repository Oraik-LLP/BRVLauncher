package com.oraik.brv;
import android.graphics.*;
import android.media.AudioManager;
import android.view.View;
import android.os.SystemClock;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

class Scene extends View {
    final Home home;
    final Paint p=new Paint(3), photo=new Paint(3);
    final Matrix matrix=new Matrix();
    Bitmap image;
    boolean playing;
    final AudioManager audio;
    final Typeface light=Typeface.create("sans-serif-light",Typeface.NORMAL);
    final SimpleDateFormat clock=new SimpleDateFormat("HH:mm",Locale.US);
    final SimpleDateFormat date=new SimpleDateFormat("EEE, d MMM",Locale.US);
    String time="",day="";
    Scene(Home h){super(h);home=h;audio=h.getSystemService(AudioManager.class);}
    void load(){
        int mode=home.mode;
        new Thread(()->{
            try(InputStream in=home.getAssets().open(new String[]{"day.jpg","night.jpg","sport.jpg"}[mode])){
                BitmapFactory.Options opt=new BitmapFactory.Options();
                opt.inSampleSize=2;
                Bitmap b=BitmapFactory.decodeStream(in,null,opt);
                post(()->{
                    if(mode!=home.mode || b==null || home.isDestroyed())return;
                    image=Bitmap.createBitmap(b,b.getWidth()/10,0,b.getWidth()*8/10,b.getHeight());
                    photo.setShader(new BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP));
                    invalidate();
                });
            }catch(IOException ignored){}
        }).start();
    }
    void update(){
        Date now=new Date();
        clock.setTimeZone(TimeZone.getDefault());date.setTimeZone(TimeZone.getDefault());
        time=clock.format(now);day=date.format(now);
        try{playing=audio.isMusicActive();}catch(Exception ignored){playing=false;}
        invalidate();
    }
    void stop(){playing=false;}
    LinearGradient fade;
    protected void onSizeChanged(int w,int h,int ow,int oh){
        fade=new LinearGradient(0,h*.65f,0,h*.94f,0,0xff000000,Shader.TileMode.CLAMP);
    }
    protected void onDraw(Canvas c){
        float w=getWidth(),h=getHeight();
        int m=home.mode,ink=m==0?0xff141518:0xfff6f8fa;
        c.drawColor(m==0?0xffeeeeee:0xff030303);
        if(image!=null){
            float scale=Math.min(.65f*h/image.getHeight(),.54f*w/image.getWidth());
            matrix.setScale(scale,scale);
            matrix.postTranslate((w-image.getWidth()*scale)/2,.063f*h);
            photo.getShader().setLocalMatrix(matrix);
            c.drawRect(0,0,w,h,photo);
        }
        if(m!=0){
            p.setAlpha(255);p.setShader(fade);
            c.drawRect(0,h*.65f,w,h,p);
            p.setShader(null);
        }
        if(playing){
            double t=SystemClock.uptimeMillis()*.002;
            p.setColor(m==2?0xfffa2935:m==1?0xff7dc9ff:0xff456480);
            for(int j=0;j<31;j++){
                double a=Math.sin(j*.17+t)+.5*Math.cos(j*.38-t*1.8);
                int n=(int)((4+Math.abs(a)*6)*Math.sin(j*.105));
                for(int k=-n;k<=n;k++){
                    p.setAlpha(Math.max(0,180-12*Math.abs(k)));
                    float x=w*(.262f+j*.0042f),y=h*(.415f+k*.009f);
                    c.drawCircle(x,y,h*.0029f,p); c.drawCircle(w-x,y,h*.0029f,p);
                }
            }
            postInvalidateDelayed(65);
        }
        p.setColor(ink);p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(light);p.setTextSize(Math.min(w*.066f,h*.119f));
        c.drawText(time,w*.5f,h*.867f,p);
        p.setTypeface(Typeface.DEFAULT);p.setTextSize(h*.04f);
        c.drawText(day,w*.5f,h*.95f,p);
        p.setTextSize(h*.042f);
        p.setTextSize(Math.min(w*.033f,h*.054f));
        c.drawText(home.speed,w*.335f,h*.835f,p);
        p.setTextSize(h*.031f);
        c.drawText("km/h",w*.335f,h*.885f,p);
        p.setTextSize(Math.min(w*.023f,h*.042f));
        c.drawText(home.temperature(),w*.665f,h*.845f,p);
        p.setColor(m==2?0xffed3440:ink);p.setAlpha(150);
        p.setStrokeWidth(h*.002f);
        for(float f=.393f;f<.7f;f+=.214f)c.drawLine(w*f,h*.787f,w*f,h*.857f,p);
    }
}
