package it.mesa.fieldassistant;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class FusionSplash extends View {
    private final Paint p=new Paint(3);private final long start=SystemClock.uptimeMillis();private final boolean dark;private final int accent;
    FusionSplash(Context c,boolean dark,int accent){super(c);this.dark=dark;this.accent=accent;setContentDescription("MESA Field Assistant — animazione giunzione fibra");}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),x=w/2,y=h*.44f;float t=Math.min(1,(SystemClock.uptimeMillis()-start)/1400f);
        c.drawColor(dark?0xff081321:0xfff5f8fc);float gap=w*.13f*(1-Math.min(1,t/.65f));float span=w*.43f;
        p.setShader(new RadialGradient(x,y,w*.43f,new int[]{dark?0xff1a4160:0xffd2ecff,dark?0xff081321:0xfff5f8fc},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,w*.43f,p);p.setShader(null);
        int[] colors={0xffe53935,0xff29954b,0xfff4d03f,0xff795039,0xff2264d8,0xff9149ca,0xff171717,0xffee92b7,0xfff28c28,0xff28c6ca,0xffffffff,0xff92969c};
        float step=w*.016f,thick=Math.max(2,w*.009f);p.setStrokeCap(Paint.Cap.ROUND);
        for(int i=0;i<12;i++){float yy=y+(i-5.5f)*step;p.setColor(dark?0xffb3c4d2:0xff728596);p.setStrokeWidth(thick+2);c.drawLine(x-span,yy,x-gap,yy,p);c.drawLine(x+gap,yy,x+span,yy,p);p.setColor(colors[i]);p.setStrokeWidth(thick);c.drawLine(x-span,yy,x-gap,yy,p);c.drawLine(x+gap,yy,x+span,yy,p);}
        p.setColor(0xff242e3a);c.drawRoundRect(-w*.1f,y-step*7,x-span+w*.09f,y+step*7,12,12,p);c.drawRoundRect(x+span-w*.09f,y-step*7,w*1.1f,y+step*7,12,12,p);
        float glow=Math.max(0,1-Math.abs(t-.69f)/.22f);if(glow>0){p.setShader(new RadialGradient(x,y,w*.2f,new int[]{((int)(220*glow)<<24)|0x00ffffff,((int)(90*glow)<<24)|0x0038baff,0x0038baff},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,w*.2f,p);p.setShader(null);}
        if(t>.72f){p.setColor(0x9951c6ff);p.setStrokeWidth(thick*2);float ray=x+(t-.72f)/.28f*w*.38f;c.drawLine(x,y,ray,y,p);}
        p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setColor(dark?0xfff1f7ff:0xff17334c);p.setTextSize(w*.115f);c.drawText("MESA",x,h*.68f,p);p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextSize(w*.062f);c.drawText("Field Assistant",x,h*.73f,p);p.setTextSize(w*.036f);p.setColor(dark?0xffa4bfd4:0xff526d82);c.drawText("Fiber Splicing & Field Tools",x,h*.78f,p);
        p.setColor(accent);c.drawRoundRect(x-w*.12f,h*.83f,x-w*.12f+w*.24f*t,h*.835f,4,4,p);if(t<1)postInvalidateOnAnimation();
    }
}
