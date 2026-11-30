package it.mesa.fieldassistant;
import android.accounts.Account;
import android.app.*;
import android.content.*;
import com.google.android.gms.auth.api.identity.*;
import com.google.android.gms.common.api.Scope;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

final class DriveSync {
    static final int REQUEST=106;
    private static final String API="https://www.googleapis.com/drive/v3/files",UPLOAD="https://www.googleapis.com/upload/drive/v3/files";
    private static final String SCOPE="https://www.googleapis.com/auth/drive.file",FOLDER="MESA Field Assistant";
    private final MainActivity a;
    private final Store store;
    private boolean restore=false;
    DriveSync(MainActivity a,Store s,android.os.Bundle b){this.a=a;store=s;if(b!=null)restore=b.getBoolean("driveRestore");}
    void saveState(android.os.Bundle b){b.putBoolean("driveRestore",restore);}
    void start(boolean restore,String email){
        this.restore=restore;
        try{
            AuthorizationRequest.Builder builder=AuthorizationRequest.builder().setRequestedScopes(Collections.singletonList(new Scope(SCOPE)));
            if(email!=null&&!email.isEmpty())builder.setAccount(new Account(email,"com.google"));
            Identity.getAuthorizationClient(a).authorize(builder.build()).addOnSuccessListener(a,r->{try{if(r.hasResolution()){a.startIntentSenderForResult(r.getPendingIntent().getIntentSender(),REQUEST,null,0,0,0);}else authorized(r);}catch(Exception e){a.cameraError(e);}}).addOnFailureListener(a,a::cameraError);
        }catch(Exception e){a.cameraError(e);}
    }
    void result(int result,Intent data){if(result!=Activity.RESULT_OK)return;try{authorized(Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(data));}catch(Exception e){a.cameraError(e);}}
    private void authorized(AuthorizationResult r){
        String token=r.getAccessToken();if(token==null||token.isEmpty()){a.cameraError(new IOException("Autorizzazione Drive non disponibile"));return;}
        boolean pull=restore;
        a.driveWork(pull?"Ripristino da Drive…":"Sincronizzazione Drive…",()->{if(pull)download(token);else upload(token);});
    }
    private static HttpURLConnection connection(String url,String method,String token)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setRequestMethod(method);c.setConnectTimeout(20000);c.setReadTimeout(60000);c.setRequestProperty("Authorization","Bearer "+token);return c;
    }
    private static String encode(String v)throws Exception{return URLEncoder.encode(v,"UTF-8");}
    private static String response(HttpURLConnection c)throws IOException{
        int code=c.getResponseCode();if(code<200||code>=300){c.disconnect();throw new IOException("Drive HTTP "+code+" — verifica account, API e connessione");}
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){copy(in,out,4L*1024*1024);return out.toString("UTF-8");}finally{c.disconnect();}
    }
    private static void copy(InputStream in,OutputStream out,long max)throws IOException{byte[] b=new byte[32768];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max)throw new IOException("File oltre il limite consentito");out.write(b,0,n);}}
    private static JSONArray list(String token,String q,String order)throws Exception{
        HttpURLConnection c=connection(API+"?q="+encode(q)+"&fields="+encode("files(id,name,modifiedTime),nextPageToken")+"&pageSize=100"+(order.isEmpty()?"":"&orderBy="+encode(order)),"GET",token);
        JSONObject result=new JSONObject(response(c));return result.getJSONArray("files");
    }
    private static String folder(String token,boolean create)throws Exception{
        JSONArray a=list(token,"trashed = false and mimeType = 'application/vnd.google-apps.folder' and name = '"+FOLDER+"' and 'root' in parents","createdTime");
        if(a.length()>0)return a.getJSONObject(0).getString("id");if(!create)throw new IOException("Nessuna cartella MESA Field Assistant trovata");
        HttpURLConnection c=connection(API+"?fields=id","POST",token);c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
        try(OutputStream out=c.getOutputStream()){out.write(Store.obj("name",FOLDER,"mimeType","application/vnd.google-apps.folder").toString().getBytes(StandardCharsets.UTF_8));}
        return new JSONObject(response(c)).getString("id");
    }
    private void upload(String token)throws Exception{
        String id=folder(token,true);File temp=File.createTempFile("mesa-drive-",".zip",a.getCacheDir());
        try{
            store.exportZip(new FileOutputStream(temp));
            String name="MESA-"+new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss",Locale.US).format(new Date())+"-"+UUID.randomUUID().toString().substring(0,8)+".zip";
            String boundary="mesa_"+UUID.randomUUID();
            byte[] start=("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+Store.obj("name",name,"mimeType","application/zip","parents",new JSONArray().put(id))+"\r\n--"+boundary+"\r\nContent-Type: application/zip\r\n\r\n").getBytes(StandardCharsets.UTF_8);
            byte[] end=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
            HttpURLConnection c=connection(UPLOAD+"?uploadType=multipart&fields=id,name","POST",token);c.setDoOutput(true);c.setRequestProperty("Content-Type","multipart/related; boundary="+boundary);c.setFixedLengthStreamingMode(start.length+temp.length()+end.length);
            try(OutputStream out=c.getOutputStream();InputStream in=new FileInputStream(temp)){out.write(start);copy(in,out,110L*1024*1024);out.write(end);}
            response(c);a.getPreferences(0).edit().putString("driveLast",new SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.ITALY).format(new Date())).apply();
        }finally{temp.delete();}
    }
    private void download(String token)throws Exception{
        String id=folder(token,false);JSONArray a=list(token,"trashed = false and '"+id+"' in parents and mimeType = 'application/zip' and name contains 'MESA-'","createdTime desc");
        if(a.length()==0)throw new IOException("Nessun backup MESA disponibile");
        HttpURLConnection c=connection(API+"/"+encode(a.getJSONObject(0).getString("id"))+"?alt=media","GET",token);try{int code=c.getResponseCode();if(code!=200)throw new IOException("Download Drive HTTP "+code);try(InputStream in=c.getInputStream()){store.restore(in);}}finally{c.disconnect();}
    }
}
