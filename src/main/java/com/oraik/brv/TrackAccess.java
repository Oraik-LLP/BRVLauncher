package com.oraik.brv;

import android.content.*;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.Build;
import android.service.notification.NotificationListenerService;

public final class TrackAccess extends NotificationListenerService {
    static final class NowPlaying extends BroadcastReceiver {
        private final Home home;
        private static final String ID3="com.bt.ACTION_AVRCP_MUSIC_ID3";
        private static final String PAUSE="com.bt.ACTION_BT_MUSIC_PAUSE";
        private String bluetooth="";
        private boolean registered;
        NowPlaying(Home home){this.home=home;}

        void start(){
            IntentFilter filter=new IntentFilter(ID3);
            filter.addAction(PAUSE);
            if(Build.VERSION.SDK_INT>=33)home.registerReceiver(this,filter,Context.RECEIVER_EXPORTED);
            // Android 9–12 receive external factory events through the legacy overload.
            else registerLegacy(filter);
            registered=true;
        }
        @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
        private void registerLegacy(IntentFilter filter){
            home.registerReceiver(this,filter);
        }
        void stop(){
            if(registered)home.unregisterReceiver(this);
            registered=false;
            bluetooth="";
        }
        public void onReceive(Context context,Intent intent){
            if(PAUSE.equals(intent.getAction()))bluetooth="";
            else if(ID3.equals(intent.getAction())){
                bluetooth=label(intent.getStringExtra("extra_avrcp_id3_title"),
                        intent.getStringExtra("extra_avrcp_id3_artist"));
            }
        }
        private String label(CharSequence title,CharSequence artist){
            if(title==null || title.length()==0)return "";
            String value=title+(artist==null || artist.length()==0?"":"   ·   "+artist);
            return value.substring(0,Math.min(value.length(),200)).replace('\n',' ');
        }
        String current(boolean active){
            if(!active){bluetooth="";return "";}
            try{
                MediaSessionManager manager=home.getSystemService(MediaSessionManager.class);
                ComponentName listener=new ComponentName(home,TrackAccess.class);
                for(MediaController player:manager.getActiveSessions(listener)){
                    PlaybackState state=player.getPlaybackState();
                    if(state==null || state.getState()!=PlaybackState.STATE_PLAYING)continue;
                    MediaMetadata data=player.getMetadata();
                    if(data==null)continue;
                    MediaDescription info=data.getDescription();
                    String track=label(info.getTitle(),info.getSubtitle());
                    if(!track.isEmpty())return track;
                }
            }catch(RuntimeException unavailable){ /* Use factory ID3 when media access is off. */ }
            return bluetooth.isEmpty()?"Music playing":bluetooth;
        }
    }
}
