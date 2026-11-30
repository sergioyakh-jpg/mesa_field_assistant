package it.mesa.fieldassistant
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
class FusionSplash(c:Context,private val dark:Boolean,private val accent:Int):View(c){
    private val p=Paint(3);private val start=SystemClock.uptimeMillis()
    override fun onDraw(c:Canvas){val w=width.toFloat();val h=height.toFloat();if(w<=0||h<=0)return;val x=w/2;val y=h*.44f;val t=((SystemClock.uptimeMillis()-start)/1400f).coerceIn(0f,1f)
        c.drawColor(if(dark)0xff081321.toInt() else 0xfff5f8fc.toInt());val gap=w*.13f*(1-(t/.65f).coerceAtMost(1f));val span=w*.43f;val step=w*.016f
        val cable=FiberRules.Cable("N",12,1,12)
        for(i in 0..11){val yy=y+(i-5.5f)*step;p.color=0xff879aad.toInt();p.strokeWidth=w*.009f+2;c.drawLine(x-span,yy,x-gap,yy,p);c.drawLine(x+gap,yy,x+span,yy,p);p.color=FiberRules.at(cable,i+1).color;p.strokeWidth=w*.009f;c.drawLine(x-span,yy,x-gap,yy,p);c.drawLine(x+gap,yy,x+span,yy,p)}
        p.color=0xff242e3a.toInt();c.drawRoundRect(-10f,y-step*7,x-span+w*.09f,y+step*7,12f,12f,p);c.drawRoundRect(x+span-w*.09f,y-step*7,w+10,y+step*7,12f,12f,p)
        val glow=(1-kotlin.math.abs(t-.69f)/.22f).coerceAtLeast(0f);if(glow>0){p.shader=RadialGradient(x,y,w*.2f,intArrayOf((220*glow).toInt() shl 24 or 0xffffff,0x0038baff),null,Shader.TileMode.CLAMP);c.drawCircle(x,y,w*.2f,p);p.shader=null}
        p.textAlign=Paint.Align.CENTER;p.typeface=Typeface.DEFAULT_BOLD;p.color=if(dark)Color.WHITE else 0xff17334c.toInt();p.textSize=w*.115f;c.drawText("MESA",x,h*.68f,p);p.typeface=Typeface.DEFAULT;p.textSize=w*.062f;c.drawText("Field Assistant",x,h*.73f,p);p.textSize=w*.036f;c.drawText("Fiber Splicing & Field Tools",x,h*.78f,p);p.color=accent;c.drawRoundRect(x-w*.12f,h*.83f,x-w*.12f+w*.24f*t,h*.835f,4f,4f,p);if(t<1)postInvalidateOnAnimation()
    }
}
