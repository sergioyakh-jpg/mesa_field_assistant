package it.mesa.fieldassistant;
import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Store {
    private static final long LIMIT=100L*1024*1024, SINGLE=25L*1024*1024;
    final File docs;
    private final AtomicFile state;
    JSONObject data;
    Store(Context context) throws Exception {
        docs=new File(context.getFilesDir(),"documents"); if(!docs.exists()&&!docs.mkdirs())throw new IOException("Archivio non disponibile");
        state=new AtomicFile(new File(context.getFilesDir(),"mesa.json"));
        try {data=new JSONObject(new String(state.readFully(),java.nio.charset.StandardCharsets.UTF_8)); validate(data);}
        catch(FileNotFoundException e){data=fresh();}
    }
    static JSONObject fresh() throws JSONException {
        return new JSONObject().put("schema",1).put("sessions",new JSONArray()).put("jobs",new JSONArray()).put("documents",new JSONArray());
    }
    static JSONObject obj(Object... kv) {
        JSONObject o=new JSONObject();try{for(int i=0;i<kv.length;i+=2)o.put((String)kv[i],kv[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}return o;
    }
    static void put(JSONObject o,String k,Object v){try{o.put(k,v);}catch(JSONException e){throw new IllegalArgumentException(e);}}
    static String id(){return UUID.randomUUID().toString();}
    static JSONArray array(JSONObject o,String k){JSONArray a=o.optJSONArray(k); if(a==null)throw new IllegalArgumentException("Archivio non valido: "+k);return a;}
    static JSONObject item(JSONArray a,int i){JSONObject o=a.optJSONObject(i);if(o==null)throw new IllegalArgumentException("Elemento non valido");return o;}
    static JSONObject find(JSONArray a,String id){for(int i=0;i<a.length();i++){JSONObject o=item(a,i);if(id.equals(o.optString("id")))return o;}return null;}
    static JSONObject cable(FiberRules.Cable c){return obj("name",c.name,"total",c.total,"tubes",c.tubes,"per",c.per);}
    static FiberRules.Cable readCable(JSONObject o){if(o==null)throw new IllegalArgumentException("Cavo non valido");return new FiberRules.Cable(o.optString("name"),o.optInt("total"),o.optInt("tubes"),o.optInt("per"));}
    void save() throws Exception {write(data);}
    private void write(JSONObject next) throws Exception {
        validate(next); FileOutputStream out=state.startWrite();
        try {out.write(next.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));state.finishWrite(out);}
        catch(Exception e){state.failWrite(out);throw e;}
    }
    static void validate(JSONObject root){
        if(root.optInt("schema")!=1)throw new IllegalArgumentException("Versione backup non supportata");
        JSONArray jobs=array(root,"jobs"),sessions=array(root,"sessions"),documents=array(root,"documents");
        Set<String> all=new HashSet<>();
        for(int i=0;i<jobs.length();i++){JSONObject j=item(jobs,i);checkId(j,all);}
        for(int i=0;i<sessions.length();i++){
            JSONObject s=item(sessions,i);checkId(s,all); FiberRules.Cable src=readCable(s.optJSONObject("source"));
            JSONArray targets=array(s,"targets"),pairs=array(s,"pairs");Set<String> names=new HashSet<>();
            for(int j=0;j<targets.length();j++){JSONObject t=item(targets,j);checkId(t,all);FiberRules.Cable c=readCable(t);if(!names.add(c.name.toLowerCase(Locale.ROOT))||c.name.equalsIgnoreCase(src.name))throw new IllegalArgumentException("Nome cavo duplicato");}
            Set<Integer> used=new HashSet<>();Set<String> out=new HashSet<>();
            for(int j=0;j<pairs.length();j++){
                JSONObject p=item(pairs,j);int a=p.optInt("a"),b=p.optInt("b");String target=p.optString("target");
                JSONObject t=find(targets,target);FiberRules.at(src,a);FiberRules.at(readCable(t),b);
                if(!used.add(a)||!out.add(target+":"+b))throw new IllegalArgumentException("Giunzione duplicata");
            }
        }
        for(int i=0;i<documents.length();i++){JSONObject d=item(documents,i);checkId(d,all);checkFile(d.optString("file"));}
    }
    private static void checkId(JSONObject o,Set<String> all){String id=o.optString("id");if(!id.matches("[0-9a-f-]{36}")||!all.add(id))throw new IllegalArgumentException("ID archivio non valido");}
    private static void checkFile(String f){if(!f.matches("[0-9a-f-]{36}"))throw new IllegalArgumentException("Nome documento non valido");}
    private static long copy(InputStream in,OutputStream out,long max) throws IOException {
        byte[] b=new byte[32768];long n=0;int k;while((k=in.read(b))!=-1){n+=k;if(n>max)throw new IOException("File oltre il limite consentito");out.write(b,0,k);}return n;
    }
    String addDocument(InputStream in) throws IOException {
        if(in==null)throw new IOException("Documento non accessibile");String file=id();File dest=new File(docs,file);
        try(InputStream src=in;OutputStream out=new FileOutputStream(dest)){copy(src,out,SINGLE);}catch(IOException e){dest.delete();throw e;}
        return file;
    }
    File file(JSONObject d){String f=d.optString("file");checkFile(f);return new File(docs,f);}
    static boolean includeInBackup(JSONObject d){return !d.optString("mime").startsWith("image/")||d.optBoolean("backup",false);}
    void exportZip(OutputStream target) throws Exception {
        if(target==null)throw new IOException("Destinazione non disponibile");
        try(ZipOutputStream zip=new ZipOutputStream(target)){
            JSONObject snapshot=new JSONObject(data.toString());JSONArray selected=new JSONArray(),all=array(snapshot,"documents");for(int i=0;i<all.length();i++){JSONObject d=item(all,i);if(includeInBackup(d))selected.put(d);}put(snapshot,"documents",selected);
            byte[] json=snapshot.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);long total=json.length;
            zip.putNextEntry(new ZipEntry("mesa.json"));zip.write(json);zip.closeEntry();
            JSONArray a=selected;
            for(int i=0;i<a.length();i++){JSONObject d=item(a,i);File f=file(d);if(!f.isFile())throw new IOException("Allegato mancante: "+d.optString("name"));
                total+=f.length();if(total>LIMIT)throw new IOException("Backup oltre 100 MB");
                zip.putNextEntry(new ZipEntry("documents/"+f.getName()));try(InputStream in=new FileInputStream(f)){copy(in,zip,SINGLE);}zip.closeEntry();}
        }
    }
    void restore(InputStream input) throws Exception {
        if(input==null)throw new IOException("Backup non accessibile");
        File temp=new File(docs.getParentFile(),"restore-"+id());if(!temp.mkdir())throw new IOException("Impossibile preparare ripristino");
        List<File> installed=new ArrayList<>();boolean success=false;
        try {
            JSONObject next=null;long total=0;Set<String> seen=new HashSet<>();
            try(ZipInputStream zip=new ZipInputStream(input)){ZipEntry e;while((e=zip.getNextEntry())!=null){
                String n=e.getName();if(!seen.add(n)||seen.size()>1000)throw new IOException("Archivio non valido");
                if(n.equals("mesa.json")){ByteArrayOutputStream b=new ByteArrayOutputStream();total+=copy(zip,b,Math.min(LIMIT-total,5L*1024*1024));next=new JSONObject(b.toString("UTF-8"));}
                else if(n.matches("documents/[0-9a-f-]{36}")){File f=new File(temp,n.substring(10));try(OutputStream out=new FileOutputStream(f)){total+=copy(zip,out,Math.min(SINGLE,LIMIT-total));}}
                else throw new IOException("Voce ZIP non ammessa");zip.closeEntry();
            }}
            if(next==null)throw new IOException("Dati backup mancanti");validate(next);
            JSONArray a=array(next,"documents");for(int i=0;i<a.length();i++){JSONObject d=item(a,i);File old=new File(temp,d.optString("file"));if(!old.isFile())throw new IOException("Allegato mancante");
                String newName=id();File dest=new File(docs,newName);if(!old.renameTo(dest))throw new IOException("Ripristino allegato fallito");installed.add(dest);put(d,"file",newName);}
            write(next);JSONObject previous=data;data=next;success=true;
            JSONArray oldDocs=array(previous,"documents");for(int i=0;i<oldDocs.length();i++)file(item(oldDocs,i)).delete();
        }finally{if(!success)for(File f:installed)f.delete();File[] fs=temp.listFiles();if(fs!=null)for(File f:fs)f.delete();temp.delete();}
    }
}
