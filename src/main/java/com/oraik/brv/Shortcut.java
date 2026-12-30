package com.oraik.brv;
import android.content.ComponentName;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

class Shortcut extends View {
    final Home home;
    final boolean right;
    final Path tri=new Path();
    int type;
    Drawable app;
    final Paint p=new Paint(3);
    Shortcut(Home h,String s,boolean r){
        super(h);home=h;right=r;
        ComponentName name=ComponentName.unflattenFromString(s);
        if(name==null)type=Integer.parseInt(s);
        else try{
            app=h.getPackageManager().getActivityIcon(name).mutate();
            ColorMatrix gray=new ColorMatrix();
            gray.setSaturation(0);
            app.setColorFilter(new ColorMatrixColorFilter(gray));
        }
        catch(Exception ignored){type=0;}
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }
    void lines(Canvas c,float... xy){
        for(int j=2;j<xy.length;j+=2)c.drawLine(xy[j-2],xy[j-1],xy[j],xy[j+1],p);
    }
    void gear(Canvas c){
        c.drawCircle(0,0,10,p);
        c.drawCircle(0,0,4,p);
        for(int i=0;i<8;i++){c.drawLine(0,-10,0,-13,p);c.rotate(45);}
    }
    protected void onDraw(Canvas c){
        float z=getWidth()/100f;
        c.scale(z,z);c.translate(50,46);
        int fg=home.mode==0?0xff151719:0xfffafafa;
        p.setStyle(Paint.Style.STROKE);
        p.setColor(home.mode==2?0xffff2535:fg);
        p.setStrokeWidth(1.5f);
        c.save();
        if(right)c.scale(-1,1);
        lines(c,-36,25,24,25,38,-8);
        c.restore();
        if(isPressed())c.scale(.88f,.88f);
        if(app!=null){app.setBounds(-16,-16,16,16);app.draw(c);return;}
        p.setColor(fg);p.setStrokeWidth(2.4f);
        switch(type){
            case 0:
                p.setStyle(Paint.Style.FILL);
                for(int x=-10;x<=10;x+=10)for(int y=-10;y<=10;y+=10)c.drawCircle(x,y,2.8f,p);
                break;
            case 1: gear(c);break;
            case 2:
                lines(c,-15,9,-15,-2,-10,-11,6,-11,11,-3,-15,-3);
                lines(c,-15,7,-4,7);lines(c,-11,1,-8,1);
                c.translate(8,5);c.scale(.64f,.64f);gear(c);break;
            case 3:case 11:
                if(type==11)c.rotate(90);
                for(int y=-10;y<=10;y+=10){
                    float x=y==0?6:-5;
                    lines(c,-14,y,x-3,y);lines(c,x+3,y,14,y);c.drawCircle(x,y,3,p);
                }break;
            case 4: lines(c,-14,11,0,-13,14,11,0,1,-14,11);lines(c,-6,12,0,7,6,12);break;
            case 5: c.drawRoundRect(-15,-11,15,11,5,5,p);p.setStyle(Paint.Style.FILL);
                tri.reset();tri.moveTo(-4,-6);tri.lineTo(6,0);tri.lineTo(-4,6);tri.close();c.drawPath(tri,p);break;
            case 6: lines(c,-14,-3,14,-14,3,14,-1,2,-14,-3);break;
            case 7: lines(c,-10,-9,9,7,0,15,0,-15,9,-7,-10,9);break;
            case 8:lines(c,-6,8,-6,-8,12,-13,12,4);p.setStyle(Paint.Style.FILL);
                c.drawOval(-15,5,-5,13,p);c.drawOval(3,1,13,9,p);break;
            case 9:c.drawRoundRect(-14,-8,14,12,3,3,p);lines(c,-13,-8,8,-15);
                c.drawCircle(5,2,5,p);lines(c,-10,0,-5,0);lines(c,-10,5,-5,5);break;
            case 12:
                c.drawCircle(0,0,6,p);
                for(int i=0;i<8;i++){c.drawLine(0,-10,0,-14,p);c.rotate(45);}
                break;
            case 13:
                lines(c,-14,-1,0,-13,14,-1);
                lines(c,-10,-4,-10,12,-3,12,-3,4,3,4,3,12,10,12,10,-4);
                break;
            case 10:lines(c,11,-7,11,-12,-16,-12,-16,7,1,7);lines(c,-10,12,0,12);
                c.drawRoundRect(5,-4,16,14,2,2,p);break;
        }
    }
}
