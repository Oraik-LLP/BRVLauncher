package com.oraik.brv;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;

final class PlaybackWave {
    private final Home home;
    private Visualizer capture;
    private byte[] samples;
    private long retryAt;
    private long lastSignal;
    private float envelope;
    private float peak=2;
    PlaybackWave(Home home){this.home=home;}
    boolean enabled(){
        return home.prefs.getBoolean("reactive",false) &&
                home.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    boolean hasSignal(){return lastSignal!=0 && SystemClock.uptimeMillis()-lastSignal<1800;}
    String status(){
        if(hasSignal())return "Live playback audio";
        if(enabled())return "Waiting for playback audio";
        return "Animated wave";
    }
    float level(){
        long now=SystemClock.uptimeMillis();
        if(capture==null){
            if(!enabled() || now<retryAt)return 0;
            retryAt=now+10000;
            try{
                capture=new Visualizer(0);
                int[] range=Visualizer.getCaptureSizeRange();
                int size=Math.max(range[0],Math.min(256,range[1]));
                if(capture.setCaptureSize(size)!=Visualizer.SUCCESS ||
                        capture.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED)!=Visualizer.SUCCESS ||
                        capture.setEnabled(true)!=Visualizer.SUCCESS){
                    release();
                    return 0;
                }
                samples=new byte[size];
            }catch(RuntimeException error){release();return 0;}
        }
        try{
            if(capture.getWaveForm(samples)==Visualizer.SUCCESS){
                int sum=0;
                for(byte sample:samples){
                    int value=(sample & 255)-128;
                    sum+=value*value;
                }
                float rms=(float)Math.sqrt((float)sum/samples.length);
                if(rms>.25f)lastSignal=now;
                peak=Math.max(2f,Math.max(rms,peak*.97f));
                float level=Math.min(1,rms/peak);
                envelope+=(level-envelope)*(level>envelope?.55f:.26f);
            }else release();
        }catch(RuntimeException error){release();}
        return envelope;
    }
    void release(){
        if(capture!=null){
            try{capture.release();}catch(RuntimeException ignored){}
            capture=null;
        }
        samples=null;
        lastSignal=0;
        envelope=0;
        peak=2;
    }
    void reset(){release();retryAt=0;}
}
