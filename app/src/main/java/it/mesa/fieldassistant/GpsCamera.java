package it.mesa.fieldassistant;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.location.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class GpsCamera {
    private final MainActivity a;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LocationManager manager;
    private LocationListener listener;
    private AlertDialog waiting;
    private Runnable timeout;
    private String job="",element="",label="",file="",date="";
    private Location best;
    private boolean locating=false;
    GpsCamera(MainActivity a,Bundle state){
        this.a=a;
        if(state!=null){job=state.getString("gpsJob","");element=state.getString("gpsElement","");label=state.getString("gpsLabel","");file=state.getString("gpsFile","");date=state.getString("gpsDate","");}
    }
    void saveState(Bundle b){b.putString("gpsJob",job);b.putString("gpsElement",element);b.putString("gpsLabel",label);b.putString("gpsFile",file);b.putString("gpsDate",date);}
    private File dir(){return new File(a.getCacheDir(),"camera");}
    private File raw(){return new File(dir(),file);}
    private boolean allowed(){return a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    void start(String j,String e,String title){
        if(locating)return;
        job=j;element=e;label=title;date="";
        if(!allowed())a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},105);else launch();
    }
    void permissionResult(){launch();}
    private void launch(){
        try{
            if(!dir().exists()&&!dir().mkdirs())throw new IOException("Cartella foto non disponibile");
            file=UUID.randomUUID()+".jpg";File f=raw();if(!f.createNewFile())throw new IOException("File foto non disponibile");
            Uri u=FileProvider.getUriForFile(a,a.getPackageName()+".files",f);
            Intent intent=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,u).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("Foto MESA",u));a.startActivityForResult(intent,104);
        }catch(Exception e){cleanupRaw();a.cameraError(e);}
    }
    void result(int result){
        if(result!=Activity.RESULT_OK){cleanupRaw();return;}
        if(!raw().isFile()||raw().length()==0){cleanupRaw();a.cameraError(new IOException("La fotocamera non ha restituito un'immagine"));return;}
        date=new SimpleDateFormat("dd/MM/yyyy HH:mm:ss",Locale.ITALY).format(new Date());
        if(!allowed()){offerNoFix();return;}locate();
    }
    private void locate(){
        manager=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);if(manager==null){offerNoFix();return;}
        best=null;locating=true;
        listener=new LocationListener(){
            @Override public void onLocationChanged(Location l){if(!locating||!fresh(l))return;if(best==null||l.getAccuracy()<best.getAccuracy())best=new Location(l);if(l.getAccuracy()<=25f)finishFix();}
            @Override public void onStatusChanged(String p,int s,Bundle b){}
            @Override public void onProviderEnabled(String p){}
            @Override public void onProviderDisabled(String p){}
        };
        boolean active=false;
        for(String p:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
            try{if(manager.isProviderEnabled(p)){manager.requestLocationUpdates(p,1000L,0f,listener,Looper.getMainLooper());active=true;}}catch(Exception ignored){}
        }
        if(!active){stop();offerNoFix();return;}
        waiting=new AlertDialog.Builder(a).setTitle("Posizione GPS").setMessage("Ricerca della posizione dopo lo scatto. La precisione verrà indicata sulla foto.").setNegativeButton("Salva senza GPS",(d,w)->{stop();save(null);}).setNeutralButton("Annulla foto",(d,w)->{stop();cleanupRaw();}).setCancelable(false).create();waiting.show();
        timeout=()->{if(locating)finishFix();};handler.postDelayed(timeout,20000L);
    }
    private boolean fresh(Location l){if(l==null||!l.hasAccuracy())return false;long age=SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos();return age>=0&&age<=15_000_000_000L;}
    private void finishFix(){Location found=best;stop();if(found==null||!fresh(found)){offerNoFix();return;}if(found.getAccuracy()>25f){new AlertDialog.Builder(a).setTitle("Precisione GPS limitata").setMessage(String.format(Locale.ITALY,"Precisione stimata ±%.0f m. Salvare questa posizione?",found.getAccuracy())).setPositiveButton("Usa posizione",(d,w)->save(found)).setNegativeButton("Senza GPS",(d,w)->save(null)).setNeutralButton("Annulla foto",(d,w)->cleanupRaw()).setCancelable(false).show();}else save(found);}
    private void offerNoFix(){new AlertDialog.Builder(a).setTitle("GPS non disponibile").setMessage("Salvare la foto senza coordinate?").setPositiveButton("Salva",(d,w)->save(null)).setNegativeButton("Annulla foto",(d,w)->cleanupRaw()).setCancelable(false).show();}
    private void stop(){locating=false;if(timeout!=null)handler.removeCallbacks(timeout);timeout=null;if(manager!=null&&listener!=null)try{manager.removeUpdates(listener);}catch(Exception ignored){}listener=null;if(waiting!=null){waiting.dismiss();waiting=null;}}
    void close(){stop();}
    private void cleanupRaw(){if(file.matches("[0-9a-f-]{36}\\.jpg"))raw().delete();file="";}
    private void save(Location fix){
        final File input=raw();final String j=job,e=element,title=label,captured=date;
        final File output=new File(dir(),UUID.randomUUID()+"-stamp.jpg");
        ProgressDialog progress=new ProgressDialog(a);progress.setMessage("Preparazione foto…");progress.setCancelable(false);progress.show();
        new Thread(()->{
            Exception failure=null;try{stamp(input,output,title,captured,fix);}catch(Exception ex){failure=ex;}
            final Exception problem=failure;
            a.runOnUiThread(()->{if(a.isDestroyed()){output.delete();return;}progress.dismiss();if(problem!=null){output.delete();a.cameraError(problem);return;}cleanupRaw();a.cameraSave(output,j,e,title,captured,fix);});
        }).start();
    }
    private static void stamp(File input,File out,String label,String date,Location fix)throws IOException{
        BitmapFactory.Options info=new BitmapFactory.Options();info.inJustDecodeBounds=true;BitmapFactory.decodeFile(input.getAbsolutePath(),info);
        if(info.outWidth<=0||info.outHeight<=0)throw new IOException("Immagine non valida");
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;while(Math.max(info.outWidth,info.outHeight)/opts.inSampleSize>2560)opts.inSampleSize*=2;
        Bitmap raw=BitmapFactory.decodeFile(input.getAbsolutePath(),opts);if(raw==null)throw new IOException("Immagine non leggibile");
        Bitmap rotated=raw,canvasImage=null;
        try{
            int orientation=new ExifInterface(input.getAbsolutePath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);
            Matrix m=new Matrix();switch(orientation){case 2:m.setScale(-1,1);break;case 3:m.setRotate(180);break;case 4:m.setScale(1,-1);break;case 5:m.setRotate(90);m.postScale(-1,1);break;case 6:m.setRotate(90);break;case 7:m.setRotate(-90);m.postScale(-1,1);break;case 8:m.setRotate(-90);break;}
            if(!m.isIdentity())rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,true);
            int w=rotated.getWidth(),h=rotated.getHeight();float font=Math.max(12f,w/43f),pad=font*.7f;int bar=(int)(font*5.2f+pad*2);
            canvasImage=Bitmap.createBitmap(w,h+bar,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(canvasImage);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            c.drawColor(0xff172c38);c.drawBitmap(rotated,0,0,null);p.setColor(0xff6ed3f0);c.drawRect(0,h,w,h+font*.18f,p);
            p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(font);p.setColor(Color.WHITE);
            float y=h+pad+font;c.drawText("MESA FIELD ASSISTANT",pad,y,p);y+=font*1.16f;
            String title=label.replaceAll("[\\r\\n]+"," ");int cut=p.breakText(title,true,w-2*pad,null);c.drawText(cut<title.length()?title.substring(0,Math.max(0,cut-2))+"…":title,pad,y,p);y+=font*1.16f;
            p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextSize(font*.86f);c.drawText("Foto: "+date,pad,y,p);y+=font*1.12f;
            c.drawText(fix==null?"GPS non disponibile":String.format(Locale.US,"GPS %.6f, %.6f  ±%.0f m",fix.getLatitude(),fix.getLongitude(),fix.getAccuracy()),pad,y,p);y+=font*1.1f;
            if(fix!=null)c.drawText("Posizione rilevata dopo lo scatto · "+new SimpleDateFormat("HH:mm:ss",Locale.ITALY).format(new Date(fix.getTime())),pad,y,p);
            try(FileOutputStream stream=new FileOutputStream(out)){if(!canvasImage.compress(Bitmap.CompressFormat.JPEG,90,stream))throw new IOException("Salvataggio JPEG fallito");}
        }finally{if(canvasImage!=null)canvasImage.recycle();if(rotated!=raw)rotated.recycle();raw.recycle();}
    }
}
