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
    AlertDialog dialog;
    int mode=-1;
    String speed="—";
    long lastFix,attempt;
    final String[] names={"All apps","Settings","Car settings","Android settings","Android Auto","CarPlay",
        "Navigation","Bluetooth music","Music","Radio","ZLink 5","Equalizer"};
    final String[] search={"","","car settings|carsetting|car setting|vehicle settings|车载设置","",
        "android auto|zlink|tlink|carlink","carplay|zlink|tlink|carlink","google.android.apps.maps|maps|navigation|waze",
        "bt music|bluetooth music|btmusic|com.bt.bc03|bluetooth|蓝牙","youtube music|spotify|music|音乐",
        "radio|收音机","zlink|tlink|carlink","equalizer|dsp|sound effect|^eq$"};
    public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("one",0);
        root=new FrameLayout(this);
        setContentView(root);
        scene=new Scene(this);
        root.addView(scene);
        scene.setOnLongClickListener(v->{settings();return true;});
        root.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->{
            if(r-l!=or-ol || bt-t!=ob-ot) root.post(this::layout);
        });
    }
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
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
            if(SystemClock.elapsedRealtime()-lastFix>5000)speed="—";
            scene.update();
            weather();
            root.postDelayed(this,1000);
        }
    };
    protected void onResume(){
        super.onResume();
        layout();
        tick.run();
        gps();
    }
    protected void onPause(){
        root.removeCallbacks(tick);
        scene.stop();
        stopGps();
        super.onPause();
    }
    void stopGps(){
        try{getSystemService(LocationManager.class).removeUpdates(this);}catch(Exception ignored){}
        speed="—";
    }
    void gps(){
        if(!prefs.getBoolean("gps",false) || checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return;
        try{getSystemService(LocationManager.class).requestLocationUpdates("gps",1000,0,this);}
        catch(Exception ignored){}
    }
    public void onLocationChanged(Location l){
        lastFix=l.getElapsedRealtimeNanos()/1000000;
        speed=l.hasSpeed()?String.valueOf(Math.round(l.getSpeed()*3.6)):"—";
    }
    public void onStatusChanged(String p,int s,Bundle b){}
    public void onProviderEnabled(String p){}
    public void onProviderDisabled(String p){speed="—";}
    public void onRequestPermissionsResult(int id,String[] p,int[] grants){
        super.onRequestPermissionsResult(id,p,grants);
        boolean ok=checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        prefs.edit().putBoolean("gps",ok).apply();
        if(ok)gps();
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
        if(dialog!=null)dialog.dismiss();
        dialog=new AlertDialog.Builder(this).setTitle(title).setItems(choices,(d,i)->action.accept(i)).show();
    }
    void settings(){
        menu("BR-V   /   1.0",new String[]{"Lighting   ·   "+new String[]{"Automatic","Day","Night","VTEC"}[prefs.getInt("mode",-1)+1],
            "Edit shortcuts","Car settings","Android settings","GPS speed   ·   "+(prefs.getBoolean("gps",false)?"On":"Off"),
            "Mumbai   "+temperature()+"   ·   Open-Meteo"},i->{
            switch(i){
                case 0: menu("Lighting",new String[]{"Automatic   ·   06–18","Day","Night","VTEC"},j->{
                    prefs.edit().putInt("mode",j-1).apply();
                    root.removeCallbacks(tick);tick.run();
                });break;
                case 1:
                    String[] list=new String[13];
                    for(int j=0;j<12;j++)list[j]=(j<6?"Left   ":"Right   ")+((j%6)+1)+"    "+label(j);
                    list[12]="Restore defaults";
                    menu("Shortcuts",list,j->{
                        if(j<12)edit(j);
                        else{
                            SharedPreferences.Editor e=prefs.edit();
                            for(int k=0;k<12;k++)e.remove("slot"+k);
                            e.apply();layout();
                        }
                    });break;
                case 2: launch(prefs.getString("car","2"),-2);break;
                case 3: launch("3",3);break;
                case 4:
                    if(prefs.getBoolean("gps",false)){
                        prefs.edit().putBoolean("gps",false).apply();
                        stopGps();
                    }else requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},1);
                    break;
                case 5: menu("Mumbai weather",new String[]{"Open-Meteo.com   ·   CC BY 4.0","~ means cached or estimated","Offline default   ·   28°C"},j->{
                    if(j==0)try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://open-meteo.com/")));}catch(Exception ignored){}
                });
            }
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
        List<ResolveInfo> all=installed();
        all.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
        String[] labels=new String[all.size()];
        for(int i=0;i<labels.length;i++)labels[i]=all.get(i).loadLabel(getPackageManager()).toString();
        menu(assign<0?"All apps":"Assign shortcut",labels,i->{
            String s=component(all.get(i)).flattenToString();
            if(assign==-2) prefs.edit().putString("car",s).apply();
            else if(assign<0) launch(s,-1);
            else save(assign,s);
        });
    }
    void launch(String s,int index){
        try{
            ComponentName cn=ComponentName.unflattenFromString(s);
            if(cn==null){
                int n=Integer.parseInt(s);
                if(n==2 && index>=0 && prefs.contains("car")){launch(prefs.getString("car","2"),-2);return;}
                if(n==0){apps(-1);return;}
                if(n==1){settings();return;}
                if(n==3){startActivity(new Intent(Settings.ACTION_SETTINGS));return;}
                List<ResolveInfo> all=installed();
                outer:for(String term:search[n].split("[|]"))for(ResolveInfo a:all){
                    String title=a.loadLabel(getPackageManager()).toString().toLowerCase(Locale.ROOT);
                    String pkg=a.activityInfo.packageName;
                    if((n==8 || n==7) && pkg.equals("com.oraik.brv.bt"))continue;
                    if(n==8 && (title.contains("bluetooth")||title.contains("bt music")))continue;
                    if(term.equals("^eq$")?title.equals("eq"):title.contains(term)||pkg.contains(term)){
                        cn=component(a);break outer;
                    }
                }
                if(cn==null && n==11){startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS));return;}
                if(cn==null)throw new ActivityNotFoundException();
            }
            startActivity(Intent.makeMainActivity(cn));
        }catch(Exception e){
            Toast.makeText(this,"App unavailable. Choose an installed app.",Toast.LENGTH_SHORT).show();
            if(index!=-1)apps(s.equals("2")?-2:index);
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
