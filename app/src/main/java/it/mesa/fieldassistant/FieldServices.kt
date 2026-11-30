package it.mesa.fieldassistant
import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.location.Location
import android.media.ExifInterface
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
object FieldServices {
    fun date()=SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.ITALY).format(Date())
    fun report(job:JSONObject,sessions:List<JSONObject>):String=buildString{
        val elements=job.optJSONArray("closures")?.items().orEmpty()
        appendLine(job.optString("name")+" — "+job.optString("city")+" | "+date())
        appendLine("Elementi completati: ${elements.count{it.optBoolean("done")}}/${elements.size} · Giunzioni dichiarate: ${elements.sumOf{it.optInt("joints")}} · Attestazioni: ${elements.sumOf{it.optInt("attestations")}} · Spillamenti: ${elements.sumOf{it.optInt("spillages")}}")
        appendLine(job.optString("notes"))
        elements.forEach{x->appendLine();appendLine(x.optString("type")+" "+x.optString("element")+" — "+if(x.optBoolean("done"))"COMPLETATO" else x.optString("workStatus","Da completare"))
            for((k,label) in listOf("branch" to "Ramo/quartine","installation" to "Posa / tipo","cable" to "Cavi","work" to "Lavorazione","blocker" to "Impedimenti"))if(x.optString(k).isNotBlank())appendLine("$label: ${x.optString(k)}")
            appendLine("Attestazioni: ${x.optInt("attestations")} · Spillamenti: ${x.optInt("spillages")} · Giunzioni: ${x.optInt("joints")}")
            sessions.filter{it.optString("job")==job.optString("id")&&it.optString("element")==x.optString("id")}.forEach{s->val pairs=s.arr("pairs").items();appendLine("Sessione ${s.optString("title")}: ${pairs.count{it.optBoolean("done")}}/${pairs.size} (non sommata al dichiarato)");(listOf(s.getJSONObject("source"))+s.arr("targets").items()).forEach{c->appendLine("${c.optString("direction")} ${c.optString("name")} · ${c.optInt("total")} FO · ${c.optString("quartine")} · ${c.optString("endpoint")}")}}
        }
        appendLine();appendLine("DA COMPLETARE");elements.filterNot{it.optBoolean("done")}.forEach{appendLine("• ${it.optString("type")} ${it.optString("element")} — ${it.optString("blocker",it.optString("workStatus"))}")}
    }
    fun pdf(context:Context,title:String,content:String):File{
        val dir=File(context.cacheDir,"reports").apply{mkdirs()};val f=File(dir,"MESA-"+UUID.randomUUID()+".pdf")
        val p=Paint(3).apply{textSize=11f;typeface=Typeface.DEFAULT;color=0xff203444.toInt()}
        val lines=mutableListOf<String>();content.lines().forEach{raw->var line=raw;if(line.isEmpty())lines.add("");while(line.isNotEmpty()){var n=p.breakText(line,true,507f,null).coerceAtLeast(1);if(n<line.length){val space=line.lastIndexOf(' ',n-1);if(space>0)n=space};lines.add(line.take(n));line=line.drop(n).trimStart()}}
        val pages=lines.chunked(43).ifEmpty{listOf(emptyList())};val doc=PdfDocument()
        try{pages.forEachIndexed{i,rows->val pg=doc.startPage(PdfDocument.PageInfo.Builder(595,842,i+1).create());val c=pg.canvas;val head=Paint(3).apply{color=0xff183c53.toInt()};c.drawRect(0f,0f,595f,92f,head);head.color=Color.WHITE;head.textSize=22f;head.typeface=Typeface.DEFAULT_BOLD;c.drawText("MESA FIELD ASSISTANT",44f,42f,head);head.textSize=12f;c.drawText(title.take(head.breakText(title,true,507f,null)),44f,66f,head);rows.forEachIndexed{k,line->c.drawText(line,44f,122f+k*15.5f,p)};c.drawText("${i+1} / ${pages.size}",510f,812f,p);doc.finishPage(pg)};f.outputStream().use{doc.writeTo(it)}}finally{doc.close()};return f
    }
    fun stamp(input:File,output:File,label:String,captured:String,fix:Location?){
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(input.path,opts);require(opts.outWidth>0&&opts.outHeight>0){"Immagine non valida"};var sample=1;while(maxOf(opts.outWidth,opts.outHeight)/sample>2560)sample*=2
        val raw=requireNotNull(BitmapFactory.decodeFile(input.path,BitmapFactory.Options().apply{inSampleSize=sample}))
        val m=Matrix();when(ExifInterface(input.path).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)){2->m.setScale(-1f,1f);3->m.setRotate(180f);4->m.setScale(1f,-1f);5->{m.setRotate(90f);m.postScale(-1f,1f)};6->m.setRotate(90f);7->{m.setRotate(-90f);m.postScale(-1f,1f)};8->m.setRotate(-90f)}
        val rotated=if(m.isIdentity)raw else Bitmap.createBitmap(raw,0,0,raw.width,raw.height,m,true)
        val w=rotated.width;val h=rotated.height;val font=maxOf(12f,w/43f);val bitmap=Bitmap.createBitmap(w,h+(font*6).toInt(),Bitmap.Config.ARGB_8888)
        try{val c=Canvas(bitmap);c.drawColor(0xff172c38.toInt());c.drawBitmap(rotated,0f,0f,null);val p=Paint(3).apply{color=Color.WHITE;textSize=font;typeface=Typeface.DEFAULT_BOLD};var y=h+font*1.1f
            for(line in listOf("MESA FIELD ASSISTANT",label,"Foto: $captured",if(fix==null)"GPS non disponibile" else String.format(Locale.US,"GPS %.6f, %.6f ±%.0f m",fix.latitude,fix.longitude,fix.accuracy),if(fix==null)"" else "Posizione rilevata dopo lo scatto")){c.drawText(line.take(p.breakText(line,true,w-font,null)),font*.5f,y,p);y+=font*1.1f;p.typeface=Typeface.DEFAULT;p.textSize=font*.84f}
            output.outputStream().use{require(bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)){"JPEG non salvata"}}
        }finally{bitmap.recycle();if(rotated!==raw)rotated.recycle();raw.recycle()}
    }
}
class DriveArchive(private val context:Context,private val store:Store){
    private val api="https://www.googleapis.com/drive/v3/files"
    private fun encode(s:String)=URLEncoder.encode(s,"UTF-8")
    private fun conn(url:String,method:String,token:String)=(URL(url).openConnection() as HttpURLConnection).apply{requestMethod=method;connectTimeout=20000;readTimeout=60000;setRequestProperty("Authorization","Bearer $token")}
    private fun response(c:HttpURLConnection):JSONObject{try{require(c.responseCode in 200..299){"Drive HTTP ${c.responseCode}"};return JSONObject(c.inputStream.bufferedReader().use{it.readText()})}finally{c.disconnect()}}
    private fun list(token:String,q:String,order:String)=response(conn("$api?q=${encode(q)}&fields=${encode("files(id,name),nextPageToken")}&pageSize=100&orderBy=${encode(order)}","GET",token)).getJSONArray("files").items()
    private fun folder(token:String,create:Boolean):String{val found=list(token,"trashed = false and mimeType = 'application/vnd.google-apps.folder' and name = 'MESA Field Assistant' and 'root' in parents","createdTime");if(found.isNotEmpty())return found.first().getString("id");require(create){"Cartella Drive MESA non trovata"};val c=conn("$api?fields=id","POST",token).apply{doOutput=true;setRequestProperty("Content-Type","application/json")};c.outputStream.use{it.write(Store.obj("name","MESA Field Assistant","mimeType","application/vnd.google-apps.folder").toString().toByteArray())};return response(c).getString("id")}
    fun upload(token:String){val folder=folder(token,true);val temp=File.createTempFile("mesa-drive-",".zip",context.cacheDir);try{store.exportZip(temp.outputStream());val boundary="mesa_"+Store.id();val metadata=Store.obj("name","MESA-"+SimpleDateFormat("yyyy-MM-dd_HH-mm-ss",Locale.US).format(Date())+"-"+Store.id().take(8)+".zip","mimeType","application/zip","parents",org.json.JSONArray().put(folder))
        val start=("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+metadata+"\r\n--"+boundary+"\r\nContent-Type: application/zip\r\n\r\n").toByteArray();val end=("\r\n--"+boundary+"--\r\n").toByteArray()
        val c=conn("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id","POST",token).apply{doOutput=true;setRequestProperty("Content-Type","multipart/related; boundary=$boundary");setFixedLengthStreamingMode(start.size+temp.length()+end.size)}
        c.outputStream.use{out->out.write(start);temp.inputStream().use{it.copyTo(out)};out.write(end)};response(c)
    }finally{temp.delete()}}
    fun restore(token:String){val id=folder(token,false);val files=list(token,"trashed = false and '$id' in parents and mimeType = 'application/zip' and name contains 'MESA-'","createdTime desc");require(files.isNotEmpty()){"Nessun backup Drive"};val c=conn("$api/${encode(files.first().getString("id"))}?alt=media","GET",token);try{require(c.responseCode==200){"Drive HTTP ${c.responseCode}"};store.restore(c.inputStream)}finally{c.disconnect()}}
}
