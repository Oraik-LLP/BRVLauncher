package com.oraik.brv;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.provider.Settings;
import android.location.*;
import java.util.*;
import java.io.*;
import java.net.*;
import org.json.JSONObject;

public class Home extends Activity implements LocationListener {
    SharedPreferences prefs;
    FrameLayout root;
    Scene scene;
    final TrackAccess.NowPlaying tracks=new TrackAccess.NowPlaying(this);
    Dialog dialog;
    Panels panels;
    boolean pendingIntro;
    private final BroadcastReceiver powerEvents=new BroadcastReceiver(){
        public void onReceive(Context context,Intent intent){
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()))pendingIntro=true;
        }
    };
    protected void onDestroy(){
        unregisterReceiver(powerEvents);
        super.onDestroy();
    }
    int mode=-1;
    String speed="—";
    long lastFix,attempt;
    String gpsStatus="GPS off";
    private Location anchor;
    private boolean listening;
    final String[] names={"All apps","Settings","Car settings","Android settings","Android Auto","CarPlay",
        "Navigation","Bluetooth music","Music","Radio","ZLink 5","Equalizer"};
    final String[] search={"","","car settings|carsetting|car setting|vehicle settings|车载设置","",
        "android auto|zlink|tlink|carlink","carplay|zlink|tlink|carlink","google.android.apps.maps|maps|navigation|waze",
        "bt music|bluetooth music|btmusic|com.bt.bc03|bluetooth|蓝牙","youtube music|spotify|music|音乐",
        "radio|收音机","zlink|tlink|carlink","equalizer|dsp|sound effect|^eq$"};
    public void onCreate(Bundle b){
        super.onCreate(b);
        registerReceiver(powerEvents,new IntentFilter(Intent.ACTION_SCREEN_OFF));
        prefs=getSharedPreferences("one",0);
        root=new FrameLayout(this);
        setContentView(root);
        scene=new Scene(this);
        root.addView(scene);
        panels=new Panels(this);
        scene.setOnLongClickListener(v->{settings();return true;});
        root.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->{
            if(r-l!=or-ol || bt-t!=ob-ot) root.post(this::layout);
        });
    }
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus && pendingIntro && scene.image!=null){
            pendingIntro=false;
            scene.lightUp();
        }
        if(focus)getWindow().getDecorView().setSystemUiVisibility(5894);
    }
    protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(dialog!=null)dialog.dismiss();
    }
    final Runnable tick=new Runnable(){
        public void run(){
            int h=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            int next=prefs.getInt("mode",-1);
            if(next<0)next=h>=6 && h<18?0:1;
            if(mode!=next){mode=next;scene.load();layout();}
            if(listening && lastFix>0 && SystemClock.elapsedRealtime()-lastFix>8000){
                resetSpeed("Waiting for GPS");
            }
            scene.update();
            weather();
            root.postDelayed(this,1000);
        }
    };
    protected void onResume(){
        super.onResume();
        tracks.start();
        layout();
        tick.run();
        gps();
        root.post(() -> {
            if(!isFinishing() && !isDestroyed() && !prefs.getBoolean("setupSeen",false) &&
                    (dialog==null || !dialog.isShowing())) panels.setup(true);
        });
    }
    protected void onPause(){
        root.removeCallbacks(tick);
        scene.stop();
        tracks.stop();
        stopGps();
        super.onPause();
    }
    private void resetSpeed(String status){
        gpsStatus=status;
        speed="—";
        lastFix=0;
        anchor=null;
        scene.invalidate();
    }
    private boolean preciseLocation(){
        return checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    void stopGps(){
        if(listening){
            try{getSystemService(LocationManager.class).removeUpdates(this);}
            catch(RuntimeException ignored){}
        }
        listening=false;
        resetSpeed("GPS off");
    }
    void gps(){
        if(!prefs.getBoolean("gps",false)){resetSpeed("GPS off");return;}
        if(!preciseLocation()){resetSpeed("Allow GPS");return;}
        if(listening)return;
        LocationManager manager=getSystemService(LocationManager.class);
        try{
            if(manager==null || !manager.getAllProviders().contains(LocationManager.GPS_PROVIDER)){
                resetSpeed("No GPS provider");
                return;
            }
            boolean enabled=manager.isProviderEnabled(LocationManager.GPS_PROVIDER);
            resetSpeed(enabled?"Waiting for GPS":"Location off");
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,0,this);
            listening=true;
        }catch(SecurityException denied){resetSpeed("Allow GPS");}
        catch(RuntimeException error){resetSpeed("GPS unavailable");}
    }
    public void onLocationChanged(Location fix){
        if(!listening)return;
        long now=SystemClock.elapsedRealtime();
        long timestamp=fix.getElapsedRealtimeNanos()/1000000;
        if(timestamp<=0)timestamp=now;
        if(now-timestamp>8000 || timestamp<lastFix)return;
        lastFix=timestamp;
        if(fix.hasSpeed() && Float.isFinite(fix.getSpeed()) && fix.getSpeed()>=0){
            speed=String.valueOf(Math.round(fix.getSpeed()*3.6));
            gpsStatus="GPS · "+speed+" km/h";
            anchor=fix;
        }else if(!fix.hasAccuracy() || fix.getAccuracy()>25){
            resetSpeed("Weak GPS");
        }else{
            // Some receivers only send positions. Estimate over a short window to filter jitter.
            float seconds=anchor==null?0:(fix.getElapsedRealtimeNanos()-anchor.getElapsedRealtimeNanos())/1e9f;
            if(anchor==null || seconds<=0 || seconds>12 || !anchor.hasAccuracy() || anchor.getAccuracy()>25){
                speed="—";
                gpsStatus="Sampling GPS";
                anchor=fix;
            }else if(seconds>=3){
                float metres=anchor.distanceTo(fix);
                float noise=Math.max(3,Math.max(anchor.getAccuracy(),fix.getAccuracy()));
                long kmh=metres<=noise?0:Math.round(3.6*metres/seconds);
                speed=kmh<=250?"~"+kmh:"—";
                gpsStatus=kmh<=250?"Estimated · "+kmh+" km/h":"Weak GPS";
                anchor=fix;
            }
        }
        scene.invalidate();
    }
    public void onStatusChanged(String p,int s,Bundle b){}
    public void onProviderEnabled(String p){resetSpeed("Waiting for GPS");}
    public void onProviderDisabled(String p){resetSpeed("Location off");}
    public void onRequestPermissionsResult(int id,String[] p,int[] grants){
        super.onRequestPermissionsResult(id,p,grants);
        if(id==2){scene.resetCapture();settings();return;}
        if(id==1){
            prefs.edit().putBoolean("gps",true).apply();
            if(hasWindowFocus())gps();
            if(!preciseLocation())Toast.makeText(this,"Precise location is needed for GPS speed",Toast.LENGTH_LONG).show();
        }
    }
    void weather(){
        long now=System.currentTimeMillis();
        if(now-attempt<900000 || now-prefs.getLong("stamp",0)<3600000)return;
        attempt=now;
        new Thread(()->{
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL("https://api.open-meteo.com/v1/forecast?latitude=19.076&longitude=72.878&current=temperature_2m").openConnection();
                c.setConnectTimeout(4000);c.setReadTimeout(4000);
                try(BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream()))){
                    StringBuilder data=new StringBuilder();
                    String line;
                    while((line=in.readLine())!=null && data.length()<16384)data.append(line);
                    double temp=new JSONObject(data.toString()).getJSONObject("current").getDouble("temperature_2m");
                    if(temp>=-10 && temp<=60)prefs.edit().putLong("stamp",now).putInt("temp",(int)Math.round(temp)).apply();
                }
            }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        }).start();
    }
    String temperature(){
        long age=System.currentTimeMillis()-prefs.getLong("stamp",0);
        return age>=0 && age<86400000?(age>=3600000?"~":"")+prefs.getInt("temp",28)+"°C":"~28°C";
    }
    void menu(String title,String[] choices,java.util.function.IntConsumer action){
        panels.choices(title,choices,action);
    }
    void settings(){panels.settings();}
    void lighting(){
        menu("Lighting",new String[]{"Automatic · Day 06–18, night 18–06","Day","Night","VTEC · manual"},choice->{
            prefs.edit().putInt("mode",choice-1).apply();
            root.removeCallbacks(tick);
            tick.run();
            settings();
        });
    }
    void shortcutSettings(){
        String[] list=new String[13];
        for(int i=0;i<12;i++)list[i]=(i<6?"Left ":"Right ")+((i%6)+1)+"    "+label(i);
        list[12]="Restore defaults";
        menu("Shortcuts",list,index->{
            if(index<12){edit(index);return;}
            SharedPreferences.Editor reset=prefs.edit();
            for(int i=0;i<12;i++)reset.remove("slot"+i);
            reset.apply();
            layout();
            settings();
        });
    }
    void toggleGps(){
        boolean enabled=prefs.getBoolean("gps",false);
        menu("Speed   ·   "+gpsStatus,new String[]{
                enabled?"Restart GPS":"Enable GPS speed","Android location settings",
                "Location permission","Turn off speed"},choice->{
            if(choice==1){launchSystem(Settings.ACTION_LOCATION_SOURCE_SETTINGS);return;}
            if(choice==2){
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:"+getPackageName())));
                return;
            }
            stopGps();
            prefs.edit().putBoolean("gps",choice==0).apply();
            if(choice==3)return;
            if(preciseLocation())gps();
            else requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION},1);
        });
    }
    void waveSettings(){
        menu("Sound-reactive wave",new String[]{
            "Use playback audio when available","Use animated wave",
            "Playback capture needs Android audio permission"
        },choice->{
            if(choice==2){settings();return;}
            prefs.edit().putBoolean("reactive",choice==0).apply();
            scene.resetCapture();
            if(choice==0 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},2);
            else settings();
        });
    }
    void defaultHome(){
        if(Build.VERSION.SDK_INT>=29){
            android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);
            if(roles!=null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)
                    && !roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)){
                try{
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME),5);
                    return;
                }catch(ActivityNotFoundException|SecurityException ignored){}
            }
        }
        launchSystem(Settings.ACTION_HOME_SETTINGS);
    }
    void launchSystem(String action){
        try{startActivity(new Intent(action));}
        catch(ActivityNotFoundException error){Toast.makeText(this,"Settings unavailable",Toast.LENGTH_SHORT).show();}
    }
    void weatherDetails(){
        menu("Mumbai weather",new String[]{"Open-Meteo.com · CC BY 4.0",
                "~ means cached or estimated","Offline default · 28°C"},choice->{
            if(choice==0)try{startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://open-meteo.com/")));}catch(ActivityNotFoundException ignored){}
        });
    }
    String slot(int i){return prefs.getString("slot"+i,""+i);}
    String label(int i){
        String s=slot(i);
        if(s.isEmpty())return "Hidden";
        ComponentName cn=ComponentName.unflattenFromString(s);
        if(cn==null)return names[Integer.parseInt(s)];
        try{return getPackageManager().getActivityInfo(cn,0).loadLabel(getPackageManager()).toString();}
        catch(Exception e){return "Choose app";}
    }
    void save(int i,String s){prefs.edit().putString("slot"+i,s).apply();layout();}
    void edit(int i){
        menu(label(i),new String[]{"Choose installed app","Choose dashboard icon","Hide shortcut"},j->{
            if(j==0)apps(i);
            if(j==1)menu("Dashboard actions",names,k->save(i,""+k));
            if(j==2)save(i,"");
        });
    }
    ComponentName component(ResolveInfo info){
        return new ComponentName(info.activityInfo.packageName,info.activityInfo.name);
    }
    List<ResolveInfo> installed(){
        List<ResolveInfo> all=new ArrayList<>(getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        all.removeIf(a->a.activityInfo.packageName.equals(getPackageName()));
        return all;
    }
    void apps(int assign){
        panels.apps(assign<0?"All apps":"Assign shortcut",info->{
            String value=component(info).flattenToString();
            if(assign<0)launch(value,-1);
            else save(assign,value);
        },null);
    }
    void configureStock(int id,boolean first){
        if(first && dialog!=null)dialog.setOnDismissListener(null);
        panels.apps("Choose "+names[id],info->{
            prefs.edit().putString("stock"+id,component(info).flattenToString()).apply();
            panels.setup(first);
        },()->panels.setup(first));
    }
    boolean canLaunch(ComponentName target){
        if(target==null)return false;
        try{
            ActivityInfo info=getPackageManager().getActivityInfo(target,0);
            return info.enabled && info.exported;
        }catch(PackageManager.NameNotFoundException ignored){return false;}
    }
    boolean stockAction(int id){
        return id==2 || id==6 || id==7 || id==8 || id==9 || id==10;
    }
    ComponentName stockTarget(int id){
        String value=prefs.getString("stock"+id,id==2?prefs.getString("car",""):"");
        ComponentName saved=ComponentName.unflattenFromString(value);
        if(canLaunch(saved))return saved;
        if(id==4 || id==5){
            ComponentName zlink=ComponentName.unflattenFromString(prefs.getString("stock10",""));
            if(canLaunch(zlink))return zlink;
        }
        List<ResolveInfo> all=installed();
        // K2501 factory labels take priority over partial matches such as BR-V BT Music.
        String exact=switch(id){
            case 2 -> "CarSetting";
            case 7 -> "BT Music";
            case 8 -> "Music";
            case 9 -> "Radio";
            case 11 -> "EQ";
            default -> "";
        };
        for(ResolveInfo app:all){
            String pkg=app.activityInfo.packageName;
            if(id==10 && pkg.equals("com.zjinnova.zlink"))return component(app);
            if(id==6 && pkg.equals("com.google.android.apps.maps"))return component(app);
            if(!exact.isEmpty() && !pkg.equals("com.oraik.brv.bt") &&
                    exact.equalsIgnoreCase(app.loadLabel(getPackageManager()).toString().trim()))
                return component(app);
        }
        for(String term:search[id].split("[|]"))for(ResolveInfo app:all){
            String title=app.loadLabel(getPackageManager()).toString().toLowerCase(Locale.ROOT);
            String pkg=app.activityInfo.packageName;
            if((id==7 || id==8) && pkg.equals("com.oraik.brv.bt"))continue;
            if(id==8 && (title.contains("bluetooth")||title.contains("bt music")))continue;
            if(term.equals("^eq$")?title.equals("eq"):title.contains(term)||pkg.contains(term))
                return component(app);
        }
        return null;
    }
    String stockLabel(int id){
        ComponentName target=stockTarget(id);
        if(target==null)return "Choose an app";
        try{return getPackageManager().getActivityInfo(target,0).loadLabel(getPackageManager()).toString();}
        catch(PackageManager.NameNotFoundException ignored){return "Choose an app";}
    }
    void launch(String value,int index){
        int action=-1;
        try{
            ComponentName target=ComponentName.unflattenFromString(value);
            if(target==null){
                action=Integer.parseInt(value);
                if(action==0){apps(-1);return;}
                if(action==1){settings();return;}
                if(action==3){launchSystem(Settings.ACTION_SETTINGS);return;}
                target=stockTarget(action);
                if(target==null && action==11){launchSystem(Settings.ACTION_SOUND_SETTINGS);return;}
                if(target==null)throw new ActivityNotFoundException();
            }
            Intent open=Intent.makeMainActivity(target);
            if(target.getPackageName().equals("com.oraik.brv.bt"))open.putExtra("dashboardMode",mode);
            startActivity(open);
        }catch(ActivityNotFoundException|SecurityException error){
            Toast.makeText(this,"App unavailable. Choose an installed app.",Toast.LENGTH_SHORT).show();
            if(stockAction(action))configureStock(action,false);
            else if(index>=0)apps(index);
        }
    }
    void layout(){
        int w=root.getWidth(),h=root.getHeight();
        if(w==0||h==0)return;
        root.removeViews(1,root.getChildCount()-1);
        for(int side=0;side<2;side++){
            ArrayList<Integer> active=new ArrayList<>();
            for(int i=side*6;i<side*6+6;i++)if(!slot(i).isEmpty())active.add(i);
            for(int j=0;j<active.size();j++){
                int i=active.get(j);
                float f=active.size()==1?.5f:(float)j/(active.size()-1);
                float x=.076f+.115f*(j%2)+.041f*f;
                float y=.16f+.68f*f;
                int size=(int)Math.min(w*.117,h*.218);
                View icon=new Shortcut(this,slot(i),side==1);
                icon.setContentDescription(label(i));
                icon.setOnClickListener(v->launch(slot(i),i));
                icon.setOnLongClickListener(v->{edit(i);return true;});
                FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(size,size);
                lp.leftMargin=Math.round((side==0?x:1-x)*w)-size/2;
                lp.topMargin=Math.round(y*h)-size/2;
                root.addView(icon,lp);
            }
        }
    }
}
