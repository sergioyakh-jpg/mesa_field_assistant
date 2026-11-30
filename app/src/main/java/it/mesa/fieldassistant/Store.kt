package it.mesa.fieldassistant
import android.content.Context
import android.util.AtomicFile
import org.json.*
import java.io.*
import java.util.UUID
import java.util.Locale
import java.util.zip.*
class Store(context:Context) {
    @JvmField val docs=File(context.filesDir,"documents").apply{if(!exists()&&!mkdirs())throw IOException("Archivio non disponibile")}
    private val state=AtomicFile(File(context.filesDir,"mesa.json"))
    @JvmField var data:JSONObject=try{JSONObject(state.readFully().toString(Charsets.UTF_8)).also{validate(it)}}catch(e:FileNotFoundException){fresh()}
    @Synchronized @Throws(Exception::class) fun save(){write(data)}
    private fun write(next:JSONObject){validate(next);val out=state.startWrite();try{out.write(next.toString().toByteArray(Charsets.UTF_8));state.finishWrite(out)}catch(e:Exception){state.failWrite(out);throw e}}
    @Throws(IOException::class) fun addDocument(input:InputStream?):String {requireNotNull(input){"Documento non accessibile"};val name=id();val dest=File(docs,name);try{input.use{src->dest.outputStream().use{out->copy(src,out,SINGLE)}}}catch(e:Exception){dest.delete();throw e};return name}
    fun file(d:JSONObject):File {val f=d.optString("file");checkFile(f);return File(docs,f)}
    @Synchronized @Throws(Exception::class) fun exportZip(target:OutputStream?){requireNotNull(target){"Destinazione non disponibile"};ZipOutputStream(target).use{zip->
        val snapshot=JSONObject(data.toString());val selected=JSONArray();array(snapshot,"documents").items().filter{includeInBackup(it)}.forEach{selected.put(it)};snapshot.put("documents",selected)
        val bytes=snapshot.toString().toByteArray(Charsets.UTF_8);require(bytes.size<=5*1024*1024){"Dati oltre 5 MB"};var total=bytes.size.toLong();zip.putNextEntry(ZipEntry("mesa.json"));zip.write(bytes);zip.closeEntry()
        selected.items().forEach{d->val f=file(d);if(!f.isFile)throw IOException("Allegato mancante: "+d.optString("name"));total+=f.length();require(total<=LIMIT){"Backup oltre 100 MB"};zip.putNextEntry(ZipEntry("documents/"+f.name));f.inputStream().use{copy(it,zip,SINGLE)};zip.closeEntry()}
    }}
    @Synchronized @Throws(Exception::class) fun restore(input:InputStream?){requireNotNull(input){"Backup non accessibile"};val temp=File(docs.parentFile,"restore-"+id());if(!temp.mkdir())throw IOException("Impossibile preparare ripristino")
        val installed=mutableListOf<File>();var success=false
        try{var next:JSONObject?=null;var total=0L;val seen=mutableSetOf<String>()
            ZipInputStream(input).use{zip->while(true){val e=zip.nextEntry?:break;val n=e.name;require(seen.add(n)&&seen.size<=1000){"Archivio non valido"}
                when{n=="mesa.json"->{val b=ByteArrayOutputStream();total+=copy(zip,b,minOf(LIMIT-total,5L*1024*1024));next=JSONObject(b.toString("UTF-8"))}
                    n.matches(Regex("documents/[0-9a-f-]{36}"))->{File(temp,n.substring(10)).outputStream().use{total+=copy(zip,it,minOf(SINGLE,LIMIT-total))}}
                    else->throw IOException("Voce ZIP non ammessa")};zip.closeEntry()}}
            val root=requireNotNull(next){"Dati backup mancanti"};validate(root)
            array(root,"documents").items().forEach{d->val old=File(temp,d.optString("file"));require(old.isFile){"Allegato mancante"};val name=id();val dest=File(docs,name);if(!old.renameTo(dest))throw IOException("Ripristino allegato fallito");installed.add(dest);d.put("file",name)}
            write(root);val previous=data;data=root;success=true;array(previous,"documents").items().forEach{file(it).delete()}
        }finally{if(!success)installed.forEach{it.delete()};temp.deleteRecursively()}
    }
    companion object {
        private const val LIMIT=100L*1024*1024;private const val SINGLE=25L*1024*1024
        @JvmStatic fun fresh()=obj("schema",1,"sessions",JSONArray(),"jobs",JSONArray(),"documents",JSONArray())
        @JvmStatic fun obj(vararg kv:Any?):JSONObject=JSONObject().apply{require(kv.size%2==0);for(i in kv.indices step 2)put(kv[i] as String,kv[i+1])}
        @JvmStatic fun put(o:JSONObject,k:String,v:Any?){o.put(k,v)}
        @JvmStatic fun id()=UUID.randomUUID().toString()
        @JvmStatic fun array(o:JSONObject,k:String):JSONArray=requireNotNull(o.optJSONArray(k)){"Archivio non valido: $k"}
        @JvmStatic fun item(a:JSONArray,i:Int):JSONObject=requireNotNull(a.optJSONObject(i)){"Elemento non valido"}
        @JvmStatic fun find(a:JSONArray,id:String):JSONObject?=a.items().firstOrNull{it.optString("id")==id}
        @JvmStatic fun cable(c:FiberRules.Cable)=obj("name",c.name,"total",c.total,"tubes",c.tubes,"per",c.per)
        @JvmStatic fun readCable(o:JSONObject?):FiberRules.Cable {requireNotNull(o){"Cavo non valido"};return FiberRules.Cable(o.optString("name"),o.optInt("total"),o.optInt("tubes"),o.optInt("per"))}
        @JvmStatic fun validate(root:JSONObject){
            require(root.optInt("schema")==1){"Versione backup non supportata"}
            val all=mutableSetOf<String>();array(root,"jobs").items().forEach{checkId(it,all)}
            array(root,"sessions").items().forEach{s->checkId(s,all);val src=readCable(s.optJSONObject("source"));val targets=array(s,"targets");val names=mutableSetOf(src.name.lowercase(Locale.ROOT));targets.items().forEach{t->checkId(t,all);require(names.add(readCable(t).name.lowercase(Locale.ROOT))){"Nome cavo duplicato"}}
                val used=mutableSetOf<Int>();val out=mutableSetOf<String>();array(s,"pairs").items().forEach{p->val a=p.optInt("a");val b=p.optInt("b");val target=p.optString("target");FiberRules.at(src,a);FiberRules.at(readCable(find(targets,target)),b);require(used.add(a)&&out.add("$target:$b")){"Giunzione duplicata"}}}
            array(root,"documents").items().forEach{checkId(it,all);checkFile(it.optString("file"))}
        }
        private fun checkId(o:JSONObject,all:MutableSet<String>){val id=o.optString("id");require(id.matches(Regex("[0-9a-f-]{36}"))&&all.add(id)){"ID archivio non valido"}}
        private fun checkFile(f:String){require(f.matches(Regex("[0-9a-f-]{36}"))){"Nome documento non valido"}}
        private fun copy(input:InputStream,out:OutputStream,max:Long):Long{val b=ByteArray(32768);var n=0L;while(true){val k=input.read(b);if(k==-1)break;n+=k;if(n>max)throw IOException("File oltre il limite consentito");out.write(b,0,k)};return n}
        @JvmStatic fun includeInBackup(d:JSONObject)=!d.optString("mime").startsWith("image/")||d.optBoolean("backup",false)
    }
}
fun JSONArray.items():List<JSONObject> =(0 until length()).map{Store.item(this,it)}
fun JSONObject.arr(key:String):JSONArray=optJSONArray(key)?:JSONArray().also{put(key,it)}
