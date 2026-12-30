package com.oraik.brv;

import android.app.*;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

final class Panels {
    private int ink(){return home.mode==0?0xff161d25:0xfff4f6f8;}
    private int secondary(){return home.mode==0?0xff465565:0xffb1bfca;}
    private int rim(){return home.mode==0?0xffa4afbc:0xff47515b;}
    private final Home home;
    private LinearLayout body;
    private Dialog current;
    Panels(Home home){this.home=home;}
    private int dp(float value){return Math.round(value*home.getResources().getDisplayMetrics().density);}
    private int accent(){return home.mode==2?0xffff7379:home.mode==0?0xff2b526e:0xffa6d5ff;}
    private GradientDrawable finish(boolean panel){
        int[] stops;
        if(home.mode==0)stops=panel?new int[]{0xfff8fafc,0xffdae1e7}:new int[]{0xfff9fbfc,0xffd5dde5};
        else stops=panel?new int[]{0xff252a31,0xff0b0e12}:new int[]{0xff323941,0xff191e25};
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,stops);
        surface.setCornerRadius(dp(panel?16:8));
        surface.setStroke(dp(1),rim());
        return surface;
    }
    private View glyph(int icon){
        Shortcut view=new Shortcut(home,Integer.toString(icon),false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
    private TextView text(CharSequence value,int size,int color){
        TextView view=new TextView(home);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private void bold(TextView view){view.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));}
    private void clickable(View view,Runnable action){
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55a6d5ff),finish(false),null));
        view.setFocusable(true);
        view.setOnClickListener(v->action.run());
    }
    void open(String title,String caption,Runnable back){open(title,caption,back,0);}
    void open(String title,String caption,Runnable back,int preferredHeight){
        if(home.dialog!=null)home.dialog.dismiss();
        current=new Dialog(home);
        home.dialog=current;
        body=new LinearLayout(home);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18),dp(12),dp(18),dp(14));
        body.setBackground(finish(true));
        LinearLayout header=new LinearLayout(home);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading=text(title,25,ink());
        bold(heading);
        header.addView(heading,new LinearLayout.LayoutParams(0,dp(48),1));
        TextView close=text(back==null?"×":"‹",26,ink());
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(back==null?"Close":"Back");
        if(back!=null)current.setOnCancelListener(d->home.root.post(back));
        clickable(close,()->{current.dismiss();if(back!=null)back.run();});
        header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(44)));
        body.addView(header);
        View rule=new View(home);
        rule.setBackgroundColor(accent());
        LinearLayout.LayoutParams separator=new LinearLayout.LayoutParams(-1,dp(1));
        separator.bottomMargin=dp(8);
        body.addView(rule,separator);
        if(caption!=null){
            TextView note=text(caption,14,secondary());
            note.setPadding(0,0,0,dp(10));
            body.addView(note);
        }
        current.setContentView(body);
        Window window=current.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setDimAmount(.55f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        current.show();
        int width=home.root.getWidth(), height=home.root.getHeight();
        int maxHeight=Math.round(height*.91f);
        window.setLayout(Math.min(dp(850),Math.round(width*.91f)),
                preferredHeight==0?maxHeight:Math.min(dp(preferredHeight),maxHeight));
        body.setFocusableInTouchMode(true);
        body.requestFocus();
    }
    private LinearLayout scroll(){
        ScrollView scroll=new ScrollView(home);
        scroll.setFillViewport(false);
        LinearLayout items=new LinearLayout(home);
        items.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(items);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        return items;
    }
    private View tile(int icon,String title,String detail,Runnable action){
        LinearLayout tile=new LinearLayout(home);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(14),dp(7),dp(14),dp(7));
        TextView heading=text(title,16,ink());
        heading.setMaxLines(1);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        bold(heading);
        tile.addView(heading);
        TextView description=text(detail,13,secondary());
        description.setMaxLines(2);
        description.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(description);
        LinearLayout card=new LinearLayout(home);
        card.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams iconSize=new LinearLayout.LayoutParams(dp(48),dp(48));
        iconSize.leftMargin=dp(7);
        card.addView(glyph(icon),iconSize);
        card.addView(tile,new LinearLayout.LayoutParams(0,-1,1));
        clickable(card,action);
        return card;
    }
    private void pair(LinearLayout parent, View first, View second){
        LinearLayout line=new LinearLayout(home);
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-1,-2);
        gap.topMargin=dp(8);
        parent.addView(line,gap);
        line.addView(first,new LinearLayout.LayoutParams(0,dp(65),1));
        if(second!=null){
            LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(65),1);
            right.leftMargin=dp(8);
            line.addView(second,right);
        }
    }
    private void footer(String label,Runnable action){
        TextView button=text(label,16,accent());
        button.setGravity(Gravity.CENTER);
        bold(button);
        clickable(button,action);
        LinearLayout.LayoutParams space=new LinearLayout.LayoutParams(-1,dp(46));
        space.topMargin=dp(9);
        body.addView(button,space);
    }
    void settings(){
        open("Launcher settings","BR-V Home 1.0  ·  Beta 0.9.2",null,507);
        LinearLayout items=scroll();
        String[] lighting={"Automatic","Day","Night","VTEC"};
        pair(items,tile(3,"Lighting",lighting[home.prefs.getInt("mode",-1)+1],home::lighting),
                tile(11,"Sound-reactive wave",home.scene.waveStatus(),home::waveSettings));
        pair(items,tile(0,"Edit shortcuts","Reassign, hide or restore shortcuts",home::shortcutSettings),
                tile(2,"Head unit apps","Radio, Bluetooth, navigation and more",()->setup(false)));
        pair(items,tile(1,"Android settings","Open system settings",()->home.launch("3",3)),
                tile(6,"GPS speed",home.gpsStatus,home::toggleGps));
        pair(items,tile(12,"Mumbai weather",home.temperature()+"  ·  Open-Meteo",home::weatherDetails),
                tile(13,"Default home app","Choose which launcher opens with Home",home::defaultHome));
        pair(items,tile(12,"Startup lights","Preview the BR-V headlights",()->{
            current.dismiss();
            home.scene.lightUp();
        }),tile(8,"Track titles","Allow Android media access",
                ()->home.launchSystem(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
    }
    void setup(boolean first){
        open(first?"Set up your BR-V":"Head unit apps",
                "Choose the installed apps your head unit already uses.",first?null:home::settings,first?414:352);
        LinearLayout items=scroll();
        pair(items,stockTile(9,first),stockTile(7,first));
        pair(items,stockTile(10,first),stockTile(6,first));
        pair(items,stockTile(2,first),stockTile(8,first));
        if(first)footer("Continue to home",()->home.dialog.dismiss());
        if(first)current.setOnDismissListener(d->home.prefs.edit().putBoolean("setupSeen",true).apply());
    }
    private View stockTile(int id,boolean first){
        return tile(id,home.names[id],home.stockLabel(id),()->home.configureStock(id,first));
    }
    void choices(String title,String[] choices,java.util.function.IntConsumer action){
        open(title,null,null,94+choices.length*56);
        LinearLayout items=scroll();
        for(int i=0;i<choices.length;i++){
            int index=i;
            TextView row=text(choices[i],16,ink());
            row.setPadding(dp(14),0,dp(14),0);
            clickable(row,()->{current.dismiss();action.accept(index);});
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(49));
            size.topMargin=dp(7);
            items.addView(row,size);
        }
    }
    void apps(String title,Consumer<ResolveInfo> choose,Runnable back){
        open(title,null,back);
        EditText query=new EditText(home);
        query.setTextSize(16);
        query.setTextColor(ink());
        query.setHintTextColor(secondary());
        query.setHint("Search installed apps");
        query.setSingleLine(true);
        query.setImeOptions(EditorInfo.IME_ACTION_DONE);
        query.setPadding(dp(15),0,dp(15),0);
        query.setBackground(finish(false));
        body.addView(query,new LinearLayout.LayoutParams(-1,dp(47)));
        GridView grid=new GridView(home);
        grid.setNumColumns(home.root.getWidth()>=dp(620)?3:2);
        grid.setVerticalSpacing(dp(7));
        grid.setHorizontalSpacing(dp(7));
        grid.setPadding(0,dp(9),0,dp(4));
        grid.setClipToPadding(false);
        body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        TextView empty=text("No matching apps",15,secondary());
        empty.setGravity(Gravity.CENTER);
        body.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        grid.setEmptyView(empty);
        AppAdapter adapter=new AppAdapter();
        grid.setAdapter(adapter);
        empty.setText("Loading apps…");
        Dialog owner=current;
        new Thread(()->{
            List<ResolveInfo> apps=home.installed();
            Map<ResolveInfo,String> labels=new HashMap<>();
            for(ResolveInfo app:apps){
                labels.put(app,app.loadLabel(home.getPackageManager()).toString());
            }
            apps.sort(Comparator.comparing(labels::get,String.CASE_INSENSITIVE_ORDER));
            home.runOnUiThread(()->{
                if(!owner.isShowing() || home.isDestroyed())return;
                adapter.source=apps;
                adapter.labels=labels;
                empty.setText("No matching apps");
                adapter.filter(query.getText().toString());
            });
        },"BRV-apps").start();
        grid.setOnItemClickListener((a,v,i,id)->{
            current.dismiss();
            choose.accept(adapter.getItem(i));
        });
        query.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){adapter.filter(s.toString());}
            public void afterTextChanged(Editable s){}
        });
    }
    private final class AppAdapter extends BaseAdapter {
        private List<ResolveInfo> source=Collections.emptyList();
        private Map<ResolveInfo,String> labels=Collections.emptyMap();
        private final List<ResolveInfo> matches=new ArrayList<>();

        void filter(String value){
            String needle=value.trim().toLowerCase(Locale.ROOT);
            matches.clear();
            for(ResolveInfo app:source){
                if(labels.get(app).toLowerCase(Locale.ROOT).contains(needle))
                    matches.add(app);
            }
            notifyDataSetChanged();
        }
        public int getCount(){return matches.size();}
        public ResolveInfo getItem(int position){return matches.get(position);}
        public long getItemId(int position){return position;}
        public View getView(int position,View recycled,ViewGroup parent){
            LinearLayout row;
            if(recycled==null){
                row=new LinearLayout(home);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10),0,dp(8),0);
                row.setBackground(finish(false));
                row.setLayoutParams(new AbsListView.LayoutParams(-1,dp(53)));
                ImageView icon=new ImageView(home);
                icon.setPadding(dp(4),dp(4),dp(4),dp(4));
                icon.setBackground(finish(false));
                ColorMatrix silver=new ColorMatrix();
                silver.setSaturation(0);
                icon.setColorFilter(new ColorMatrixColorFilter(silver));
                row.addView(icon,new LinearLayout.LayoutParams(dp(33),dp(33)));
                TextView name=text("",15,ink());
                name.setMaxLines(1);
                name.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams spacing=new LinearLayout.LayoutParams(0,-1,1);
                spacing.leftMargin=dp(9);
                row.addView(name,spacing);
            }else row=(LinearLayout)recycled;
            ResolveInfo app=getItem(position);
            ((ImageView)row.getChildAt(0)).setImageDrawable(app.loadIcon(home.getPackageManager()));
            ((TextView)row.getChildAt(1)).setText(labels.get(app));
            return row;
        }
    }
}
