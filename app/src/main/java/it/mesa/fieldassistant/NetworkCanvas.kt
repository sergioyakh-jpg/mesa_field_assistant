package it.mesa.fieldassistant
import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.view.*
import org.json.JSONObject
import java.io.File
import kotlin.math.*
class NetworkCanvas(context:Context,private var job:JSONObject,private var dark:Boolean,private val onSelect:(String,String)->Unit,private val onMove:(String,Float,Float)->Unit):View(context){
    private val p=Paint(3);private var zoom=1f;private var panX=0f;private var panY=0f
    private var lastX=0f;private var lastY=0f;private var startX=0f;private var startY=0f;private var dragX=0f;private var dragY=0f;private var dragging="";private var moved=false;private var scaling=false
    private var selected="";private var edgeSelected=""
    private val scale=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScaleBegin(d:ScaleGestureDetector):Boolean{scaling=true;dragging="";return true}
        override fun onScale(d:ScaleGestureDetector):Boolean{val old=zoom;zoom=(zoom*d.scaleFactor).coerceIn(.15f,3f);panX=d.focusX-(d.focusX-panX)*zoom/old;panY=d.focusY-(d.focusY-panY)*zoom/old;invalidate();return true}
    })
    fun update(j:JSONObject,d:Boolean,node:String,edge:String){job=j;dark=d;selected=node;edgeSelected=edge;invalidate()}
    private fun nodes()=job.optJSONArray("closures")?.items().orEmpty()
    private fun edges()=job.optJSONArray("edges")?.items().orEmpty()
    private fun rect(n:JSONObject,i:Int):RectF{val x=if(n.optString("id")==dragging&&moved)dragX else n.optDouble("diagramX",20.0+(i%3)*160).toFloat();val y=if(n.optString("id")==dragging&&moved)dragY else n.optDouble("diagramY",20.0+(i/3)*110).toFloat();return RectF(x,y,x+140,y+64)}
    private fun rect(id:String):RectF?{val list=nodes();val i=list.indexOfFirst{it.optString("id")==id};return if(i<0)null else rect(list[i],i)}
    private fun bounds():RectF=RectF(0f,0f,320f,220f).apply{nodes().forEachIndexed{i,n->union(rect(n,i))};inset(-18f,-18f)}
    fun fit(){val b=bounds();if(width<=0||height<=0)return;zoom=min(width/b.width(),height/b.height()).coerceIn(.1f,2f);panX=(width-b.width()*zoom)/2-b.left*zoom;panY=(height-b.height()*zoom)/2-b.top*zoom;invalidate()}
    fun zoomBy(f:Float){val old=zoom;zoom=(zoom*f).coerceIn(.15f,3f);panX=width/2f-(width/2f-panX)*zoom/old;panY=height/2f-(height/2f-panY)*zoom/old;invalidate()}
    fun focus(id:String){val r=rect(id)?:return;panX=width/2f-r.centerX()*zoom;panY=height/2f-r.centerY()*zoom;invalidate()}
    override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){if(ow==0)fit()}
    override fun onDraw(c:Canvas){c.drawColor(if(dark)0xff111e2c.toInt() else 0xffedf3f7.toInt());p.color=if(dark)0xff243749.toInt() else 0xffd5e0e7.toInt();p.strokeWidth=1f;val step=max(16f,24*zoom);var x=panX%step;while(x<width){c.drawLine(x,0f,x,height.toFloat(),p);x+=step};var y=panY%step;while(y<height){c.drawLine(0f,y,width.toFloat(),y,p);y+=step};c.save();c.translate(panX,panY);c.scale(zoom,zoom);drawNetwork(c,true);c.restore()}
    private fun color(n:JSONObject)=when{n.optBoolean("done")->0xff16835f.toInt();n.optString("workStatus").contains("KO")||n.optString("workStatus").contains("cavo")->0xffba4848.toInt();n.optString("workStatus")=="In corso"->0xffc08724.toInt();else->0xff247ca5.toInt()}
    private fun segments(a:RectF,b:RectF):FloatArray{val x=a.centerX();val y=a.centerY();val tx=b.centerX();val ty=b.centerY();return floatArrayOf(x,y,x,(y+ty)/2,tx,(y+ty)/2,tx,ty)}
    private fun drawNetwork(c:Canvas,interactive:Boolean){
        edges().forEach{e->val a=rect(e.optString("from"));val b=rect(e.optString("to"));if(a!=null&&b!=null){val s=segments(a,b);p.color=when{interactive&&edgeSelected==e.optString("id")->0xff65c9f8.toInt();e.optString("status")=="Attestato"->0xff16835f.toInt();e.optString("status").contains("KO")->0xffba4848.toInt();else->0xff7896aa.toInt()};p.strokeWidth=if(interactive&&edgeSelected==e.optString("id"))4f else 2f
            p.style=Paint.Style.STROKE;val path=Path();path.moveTo(s[0],s[1]);for(i in 2..6 step 2)path.lineTo(s[i],s[i+1]);c.drawPath(path,p);p.style=Paint.Style.FILL
            val label=e.optString("name")+" · "+e.optInt("fo")+" FO"+if(e.optString("length").isBlank())"" else " · "+e.optString("length")+" m";p.textSize=11f;val lx=(s[0]+s[6])/2;val ly=s[3]-4;val w=p.measureText(label);p.color=if(interactive&&dark)0xff223449.toInt() else 0xfff8fbfd.toInt();c.drawRoundRect(lx-w/2-3,ly-11,lx+w/2+3,ly+3,3f,3f,p);p.color=if(interactive&&dark)Color.WHITE else 0xff183043.toInt();c.drawText(label,lx-w/2,ly,p)}}
        nodes().forEachIndexed{i,n->val r=rect(n,i);val clr=color(n);p.color=if(interactive&&dark)0xff223449.toInt() else Color.WHITE;c.drawRoundRect(r,8f,8f,p);p.style=Paint.Style.STROKE;p.color=if(interactive&&selected==n.optString("id"))0xff65c9f8.toInt() else 0xff9aafbe.toInt();p.strokeWidth=if(interactive&&selected==n.optString("id"))3f else 1f;c.drawRoundRect(r,8f,8f,p);p.style=Paint.Style.FILL;p.color=clr;c.drawRoundRect(r.left+4,r.top+5,r.left+9,r.bottom-5,2f,2f,p);p.textSize=11f;short(c,n.optString("type"),r.left+15,r.top+17);p.textSize=14f;p.typeface=Typeface.DEFAULT_BOLD;p.color=if(interactive&&dark)Color.WHITE else 0xff183043.toInt();short(c,n.optString("element"),r.left+15,r.top+36);p.typeface=Typeface.DEFAULT;p.textSize=10f;p.color=if(interactive&&dark)0xffa5b9c9.toInt() else 0xff617584.toInt();short(c,n.optString("installation").ifBlank{n.optString("branch")},r.left+15,r.top+51)}
    }
    private fun short(c:Canvas,s:String,x:Float,y:Float){c.drawText(s.take(p.breakText(s,true,120f,null)),x,y,p)}
    private fun hitNode(x:Float,y:Float)=nodes().withIndex().toList().asReversed().firstOrNull{rect(it.value,it.index).contains(x,y)}?.value?.optString("id").orEmpty()
    private fun dist(x:Float,y:Float,ax:Float,ay:Float,bx:Float,by:Float):Float{val dx=bx-ax;val dy=by-ay;val t=((x-ax)*dx+(y-ay)*dy)/max(.0001f,dx*dx+dy*dy);return hypot(x-ax-t.coerceIn(0f,1f)*dx,y-ay-t.coerceIn(0f,1f)*dy)}
    private fun hitEdge(x:Float,y:Float):String{var best="";var d=16/zoom;edges().forEach{e->val a=rect(e.optString("from"));val b=rect(e.optString("to"));if(a!=null&&b!=null){val s=segments(a,b);val n=(0..4 step 2).minOf{dist(x,y,s[it],s[it+1],s[it+2],s[it+3])};if(n<d){best=e.optString("id");d=n}}};return best}
    override fun onTouchEvent(e:MotionEvent):Boolean{parent.requestDisallowInterceptTouchEvent(true);scale.onTouchEvent(e);val x=e.x;val y=e.y;val wx=(x-panX)/zoom;val wy=(y-panY)/zoom
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{scaling=false;moved=false;lastX=x;lastY=y;startX=x;startY=y;dragging=hitNode(wx,wy);rect(dragging)?.let{dragX=it.left;dragY=it.top};return true}
            MotionEvent.ACTION_MOVE->{if(!scaling&&e.pointerCount==1){if(hypot(x-startX,y-startY)>5)moved=true;if(moved){if(dragging.isNotEmpty()){dragX+=(x-lastX)/zoom;dragY+=(y-lastY)/zoom}else{panX+=x-lastX;panY+=y-lastY};invalidate()};lastX=x;lastY=y};return true}
            MotionEvent.ACTION_UP->{val id=dragging;dragging="";if(!scaling){if(moved&&id.isNotEmpty())onMove(id,dragX,dragY)else if(!moved){val n=hitNode(wx,wy);onSelect(n,if(n.isEmpty())hitEdge(wx,wy) else "");performClick()}};parent.requestDisallowInterceptTouchEvent(false);invalidate();return true}
            MotionEvent.ACTION_CANCEL->{dragging="";parent.requestDisallowInterceptTouchEvent(false);invalidate();return true}
        };return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    fun pdf():File{val dir=File(context.cacheDir,"reports").apply{mkdirs()};val f=File(dir,"Sinottico-"+Store.id()+".pdf");val doc=PdfDocument();try{val pg=doc.startPage(PdfDocument.PageInfo.Builder(842,595,1).create());val c=pg.canvas;val head=Paint(3).apply{color=0xff183043.toInt();textSize=18f};c.drawText("MESA · "+job.optString("name"),24f,30f,head);val b=bounds();val s=min(794f/b.width(),530f/b.height());c.save();c.clipRect(24f,44f,818f,574f);c.translate(24-b.left*s,44-b.top*s);c.scale(s,s);drawNetwork(c,false);c.restore();doc.finishPage(pg);f.outputStream().use{doc.writeTo(it)}}finally{doc.close()};return f}
}
