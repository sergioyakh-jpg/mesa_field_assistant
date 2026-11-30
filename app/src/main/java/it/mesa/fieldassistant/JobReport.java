package it.mesa.fieldassistant;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class JobReport {
    private JobReport(){}
    static String date(){return new SimpleDateFormat("dd/MM/yyyy",Locale.ITALY).format(new Date());}
    static String notes(JSONObject job,JSONArray sessions){
        StringBuilder b=new StringBuilder(job.optString("name")).append(" – ").append(job.optString("city")).append(" | Riepilogo lavori al ").append(date()).append("\n");
        JSONArray a=job.optJSONArray("closures");int total=0,att=0,spill=0,done=0;
        if(a!=null)for(int i=0;i<a.length();i++){JSONObject x=Store.item(a,i);total+=x.optInt("joints");att+=x.optInt("attestations");spill+=x.optInt("spillages");if(x.optBoolean("done"))done++;}
        b.append("Elementi completati: ").append(done).append("/").append(a==null?0:a.length()).append(" | Giunzioni dichiarate: ").append(total).append(" | Attestazioni: ").append(att).append(" | Spillamenti: ").append(spill).append("\n");
        if(!job.optString("notes").isEmpty())b.append("Commessa / note: ").append(job.optString("notes")).append("\n");
        if(a!=null)for(int i=0;i<a.length();i++){
            JSONObject x=Store.item(a,i);b.append("\n").append(x.optString("type")).append(" ").append(x.optString("element")).append(" — ").append(x.optBoolean("done")?"COMPLETATO":x.optString("workStatus","Da completare").toUpperCase(Locale.ITALY)).append("\n");
            append(b,"Ramo / quartine",x.optString("branch"));append(b,"Posa / tipo",x.optString("installation"));append(b,"Cavi / attestazione",x.optString("cable"));
            b.append("Attestazioni: ").append(x.optInt("attestations")).append(" · Spillamenti: ").append(x.optInt("spillages")).append(" · Giunzioni: ").append(x.optInt("joints")).append("\n");
            append(b,"Lavorazione",x.optString("work"));append(b,"Impedimenti / da completare",x.optString("blocker"));
            for(int k=0;k<sessions.length();k++){JSONObject ss=Store.item(sessions,k);if(!job.optString("id").equals(ss.optString("job"))||x.optString("id").isEmpty()||!x.optString("id").equals(ss.optString("element")))continue;JSONArray pairs=Store.array(ss,"pairs"),targets=Store.array(ss,"targets");int executed=0;for(int z=0;z<pairs.length();z++)if(Store.item(pairs,z).optBoolean("done"))executed++;b.append("Sessione ").append(ss.optString("title")).append(": ").append(executed).append("/").append(pairs.length()).append(" eseguite (dettaglio separato, non sommato)\n");JSONObject source=ss.optJSONObject("source");if(source!=null)append(b,"IN",cable(source));for(int z=0;z<targets.length();z++)append(b,"OUT",cable(Store.item(targets,z)));}
        }
        b.append("\nDA COMPLETARE\n");boolean any=false;if(a!=null)for(int i=0;i<a.length();i++){JSONObject x=Store.item(a,i);if(!x.optBoolean("done")){any=true;b.append("• ").append(x.optString("type")).append(" ").append(x.optString("element")).append(" — ").append(x.optString("blocker").isEmpty()?x.optString("workStatus","Da completare"):x.optString("blocker")).append("\n");}}if(!any)b.append("Nessuna lavorazione aperta registrata.\n");
        return b.toString();
    }
    private static String cable(JSONObject c){return c.optString("name")+" · "+c.optInt("total")+" FO"+(c.optString("quartine").isEmpty()?"":" · "+c.optString("quartine"))+(c.optString("endpoint").isEmpty()?"":" · "+c.optString("endpoint"));}
    private static void append(StringBuilder b,String key,String value){if(!value.trim().isEmpty())b.append(key).append(": ").append(value).append("\n");}
    static File pdf(File dir,String title,String content)throws IOException{
        if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cartella report non disponibile");
        File out=new File(dir,"MESA-report-"+System.currentTimeMillis()+".pdf");
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(11);p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        List<String> lines=new ArrayList<>();for(String raw:content.split("\\r?\\n",-1)){String line=raw;if(line.isEmpty()){lines.add("");continue;}while(!line.isEmpty()){int n=p.breakText(line,true,507,null);if(n<1)n=1;if(n<line.length()){int space=line.lastIndexOf(' ',n-1);if(space>0)n=space;}lines.add(line.substring(0,n).trim());line=line.substring(n).trim();}}
        final int per=43,total=Math.max(1,(lines.size()+per-1)/per);PdfDocument doc=new PdfDocument();
        try{for(int i=0;i<total;i++){PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,i+1).create());Canvas c=page.getCanvas();
            Paint head=new Paint(Paint.ANTI_ALIAS_FLAG);head.setColor(0xff183c53);c.drawRect(0,0,595,92,head);head.setColor(Color.WHITE);head.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));head.setTextSize(22);c.drawText("MESA FIELD ASSISTANT",44,42,head);head.setTextSize(12);int n=head.breakText(title,true,507,null);c.drawText(title.substring(0,n),44,66,head);
            p.setColor(0xff233746);float y=122;for(int j=i*per;j<Math.min(lines.size(),(i+1)*per);j++){c.drawText(lines.get(j),44,y,p);y+=15.5f;}
            head.setColor(0xff657783);head.setTextSize(10);c.drawText("Rapporto tecnico · "+date(),44,812,head);c.drawText((i+1)+" / "+total,510,812,head);doc.finishPage(page);}
            try(FileOutputStream stream=new FileOutputStream(out)){doc.writeTo(stream);}
        }catch(Exception e){out.delete();throw new IOException("Generazione PDF non riuscita",e);}finally{doc.close();}return out;
    }
}
