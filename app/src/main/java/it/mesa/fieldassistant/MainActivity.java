package it.mesa.fieldassistant;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import androidx.credentials.*;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.*;
import org.json.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private int BLUE=0xff237ea8, INK=0xffe6edf5, MUTED=0xff9caebf, BG=0xff0c1521, SURFACE=0xff172332, SOFT=0xff213449;
    private static final int WHITE=0xffffffff;
    private boolean dark=true,starting=false;
    private boolean googleConnected=false;
    private static final int PICK_DOC=101, EXPORT=102, RESTORE=103;
    private Store store;
    private FrameLayout root,drawer;
    private LinearLayout body;
    private ScrollView mainScroll;
    private int pairPage=0;
    private static final int PAGE_SIZE=24;
    private String page="Home", selectedSession="", selectedJob="", docJob="";
    private String profile="";
    private GpsCamera gpsCamera;
    private DriveSync driveSync;
    private String docKind="Documento";
    private static final int GPS_PHOTO=104, GPS_PERMISSION=105;
    private boolean busy=false;

    @Override public void onCreate(Bundle b){
        dark=getSharedPreferences("MainActivity",MODE_PRIVATE).getBoolean("dark",true);setTheme(dark?R.style.AppThemeDark:R.style.AppTheme);super.onCreate(b);loadPalette();
        try {
            store=new Store(this);
            gpsCamera=new GpsCamera(this,b);driveSync=new DriveSync(this,store,b);
            profile=getSharedPreferences("MainActivity",MODE_PRIVATE).getString("profile","");googleConnected=getSharedPreferences("MainActivity",MODE_PRIVATE).getBoolean("googleConnected",false)&&!profile.isEmpty();
            if(b!=null){page=b.getString("page","Home");selectedSession=b.getString("session","");selectedJob=b.getString("job","");docJob=b.getString("docJob","");selectedElement=b.getString("element","");docElement=b.getString("docElement","");docKind=b.getString("docKind","Documento");}
            if(b==null&&getIntent().hasExtra("mesaPage")){page=getIntent().getStringExtra("mesaPage");render();if(getIntent().getBooleanExtra("mesaOnboard",false)&&!googleConnected&&!getSharedPreferences("MainActivity",MODE_PRIVATE).getBoolean("onboardingSeen",false))onboarding();}else if(b==null){starting=true;setContentView(new FusionSplash(this,dark,BLUE));new Handler(Looper.getMainLooper()).postDelayed(()->{if(isFinishing()||isDestroyed())return;starting=false;render();if(!googleConnected&&!getSharedPreferences("MainActivity",MODE_PRIVATE).getBoolean("onboardingSeen",false))onboarding();},1550);}else render();
        }catch(Exception e){new AlertDialog.Builder(this).setTitle("Archivio non leggibile").setMessage("I dati non sono stati sovrascritti. "+message(e)).setPositiveButton("Chiudi",(d,w)->finish()).setCancelable(false).show();}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("page",page);b.putString("session",selectedSession);b.putString("job",selectedJob);b.putString("docJob",docJob);b.putString("element",selectedElement);b.putString("docElement",docElement);b.putString("docKind",docKind);if(gpsCamera!=null)gpsCamera.saveState(b);if(driveSync!=null)driveSync.saveState(b);}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private void pad(View v,int p){v.setPadding(dp(p),dp(p),dp(p),dp(p));}
    private void add(LinearLayout parent,View v){parent.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void gap(LinearLayout parent,int n){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(n)));}
    private void label(LinearLayout p,String s){add(p,text(s,13,MUTED,false));gap(p,4);}
    private void heading(LinearLayout p,String s){gap(p,12);add(p,text(s,19,INK,true));gap(p,8);}
    private void note(LinearLayout p,String s){TextView t=text(s,14,MUTED,false);t.setLineSpacing(dp(2),1);add(p,t);gap(p,8);}
    private LinearLayout card(LinearLayout parent){LinearLayout c=vertical();c.setBackground(bg(SURFACE,16));pad(c,16);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(10);parent.addView(c,p);return c;}
    private TextView action(LinearLayout p,String s,boolean primary,Runnable run){TextView v=text(s,15,primary?WHITE:INK,true);v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight(dp(48));v.setPadding(dp(13),dp(8),dp(13),dp(8));v.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(primary?0x33ffffff:0x22237ea8),bg(primary?BLUE:SOFT,12),null));v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->{if(!busy)run.run();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(5);lp.bottomMargin=dp(4);p.addView(v,lp);return v;}
    private EditText field(LinearLayout p,String hint,String value,boolean numeric){
        label(p,hint);EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(16);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setHint(hint);e.setText(value);
        e.setInputType(numeric?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);add(p,e);gap(p,6);return e;
    }
    private Spinner spinner(LinearLayout p,String title,List<String> values){label(p,title);Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setMinimumHeight(dp(48));add(p,s);gap(p,7);return s;}
    private String str(EditText e){return e.getText().toString().trim();}
    private int num(EditText e){try{return Integer.parseInt(str(e));}catch(Exception x){throw new IllegalArgumentException("Inserisci un numero valido in "+e.getHint());}}
    private String required(EditText e){String s=str(e);if(s.isEmpty())throw new IllegalArgumentException(e.getHint()+" obbligatorio");return s;}
    private String message(Throwable e){return e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
    private void error(Throwable e){new AlertDialog.Builder(this).setTitle("Controlla i dati").setMessage(message(e)).setPositiveButton("OK",null).show();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private JSONArray sessions(){return Store.array(store.data,"sessions");}
    private JSONArray jobs(){return Store.array(store.data,"jobs");}
    private JSONArray documents(){return Store.array(store.data,"documents");}
    private JSONObject session(){return Store.find(sessions(),selectedSession);}
    private JSONObject job(){return Store.find(jobs(),selectedJob);}
    private String jobName(String id){JSONObject j=Store.find(jobs(),id);return j==null?"Senza cantiere":j.optString("name");}
    private void mutate(Runnable change){
        String previous=store.data.toString();
        try {change.run();store.save();}
        catch(Exception e){try{store.data=new JSONObject(previous);}catch(JSONException ignored){}throw new IllegalArgumentException(message(e),e);}
    }
    private void apply(Runnable change){try{int y=mainScroll==null?0:mainScroll.getScrollY();mutate(change);render();mainScroll.post(()->mainScroll.scrollTo(0,y));}catch(Exception e){error(e);}}
    private void go(String dest){page=dest;render();}
    private void openSession(String id){selectedSession=id;pairPage=0;go("Sessione");}
    private void openJob(String id){selectedJob=id;go("Cantiere");}
    private void render(){
        if(store==null)return;
        drawer=null;root=new FrameLayout(this);root.setBackgroundColor(BG);
        LinearLayout shell=vertical();root.addView(shell,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        LinearLayout bar=horizontal();bar.setBackgroundColor(BLUE);bar.setMinimumHeight(dp(57));
        TextView menu=text("☰",26,WHITE,true);menu.setGravity(Gravity.CENTER);menu.setContentDescription("Apri menu");bar.addView(menu,new LinearLayout.LayoutParams(dp(54),dp(57)));menu.setOnClickListener(v->toggleDrawer());
        TextView name=text(page.equals("Home")?"MESA Field Assistant":page,19,WHITE,true);bar.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView offline=text("●",14,0xffcbf0d7,false);offline.setContentDescription("Archivio locale");pad(offline,14);bar.addView(offline);add(shell,bar);
        ScrollView scroll=new ScrollView(this);mainScroll=scroll;scroll.setFillViewport(true);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body=vertical();pad(body,12);scroll.addView(body);
        switch(page){
            case "Colorazioni": colors();break;
            case "Sessioni": sessionList();break;
            case "Sessione": if(session()==null)sessionList();else sessionDetail(session());break;
            case "Cantieri": jobList();break;
            case "Cantiere": if(job()==null)jobList();else jobDetail(job());break;
            case "Elemento": elementPage();break;
            case "Editor sinottico": if(job()!=null)editorPage(job());else jobList();break;
            case "Mappatura": if(job()!=null)mapPage(job());else jobList();break;
            case "Sinottici": diagrams();break;
            case "GPS Map Camera": cameraPage();break;
            case "Backup e account": backup();break;
            case "Aspetto": appearance();break;
            default: home();
        }
    }
    private void toggleDrawer(){
        if(drawer!=null){root.removeView(drawer);drawer=null;return;}
        drawer=new FrameLayout(this);drawer.setBackgroundColor(0x66000000);drawer.setOnClickListener(v->toggleDrawer());root.addView(drawer,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);FrameLayout.LayoutParams l=new FrameLayout.LayoutParams(Math.min(dp(304),getResources().getDisplayMetrics().widthPixels-dp(50)),-1,Gravity.START);drawer.addView(scroll,l);
        LinearLayout panel=vertical();panel.setBackgroundColor(SURFACE);panel.setClickable(true);scroll.addView(panel);LinearLayout banner=vertical();banner.setBackgroundColor(BLUE);pad(banner,22);add(banner,text("MESA",30,WHITE,true));add(banner,text("Field Assistant",18,WHITE,false));gap(banner,10);add(banner,text(profile.isEmpty()?"Modalità locale":profile,14,WHITE,false));add(panel,banner);
        String[] pages={"Home","Colorazioni","Sessioni","Cantieri","Sinottici","GPS Map Camera","Backup e account","Aspetto"};
        String[] icons={"⌂","◉","⇄","▤","⌘","◎","☁","◐"};
        for(int i=0;i<pages.length;i++){final String dest=pages[i];TextView item=text(icons[i]+"     "+dest,17,INK,false);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(20),0,dp(16),0);item.setMinHeight(dp(54));if(dest.equals(page))item.setBackgroundColor(SOFT);add(panel,item);item.setOnClickListener(v->go(dest));}
        gap(panel,16);TextView version=text("Versione 0.4.0 · archivio offline",12,MUTED,false);pad(version,20);add(panel,version);
    }
    @Override public void onBackPressed(){if(busy||starting)return;if(drawer!=null){toggleDrawer();return;}if(page.equals("Sessione"))go("Sessioni");else if(page.equals("Elemento")||page.equals("Editor sinottico")||page.equals("Mappatura"))go("Cantiere");else if(page.equals("Cantiere"))go("Cantieri");else if(getIntent().hasExtra("mesaPage"))finish();else if(!page.equals("Home"))go("Home");else super.onBackPressed();}
    private void home(){
        LinearLayout c=card(body);add(c,text("Assistente di campo",24,INK,true));gap(c,5);note(c,"FiberCop · Giunzioni, cantieri e sinottici. Dati sul dispositivo.");
        action(c,"+  Nuova sessione di giunzione",true,()->newSession(""));action(c,"Consulta colorazioni",false,()->go("Colorazioni"));
        LinearLayout stats=card(body);int pairs=0,done=0;for(int i=0;i<sessions().length();i++){JSONArray a=Store.array(Store.item(sessions(),i),"pairs");pairs+=a.length();for(int j=0;j<a.length();j++)if(Store.item(a,j).optBoolean("done"))done++;}
        add(stats,text(sessions().length()+" sessioni   ·   "+jobs().length()+" cantieri",19,INK,true));note(stats,done+" / "+pairs+" giunzioni eseguite");
        action(stats,"Apri sessioni",false,()->go("Sessioni"));action(stats,"Gestisci cantieri",false,()->go("Cantieri"));
        LinearLayout links=card(body);action(links,"Sinottici e documenti",false,()->go("Sinottici"));action(links,"GPS Map Camera",false,()->go("GPS Map Camera"));action(links,"Backup e account",false,()->go("Backup e account"));
    }
    private void colors(){
        LinearLayout c=card(body);add(c,text("FiberCop",22,INK,true));note(c,FiberRules.PROFILE+"\nVerificare il cavo reale: la variante Marostica non è confermata.");
        Spinner size=spinner(c,"Fibre per tubetto",Arrays.asList("12","24","36"));LinearLayout sample=vertical();add(c,sample);
        Runnable update=()->{sample.removeAllViews();int per=Integer.parseInt(size.getSelectedItem().toString());FiberRules.Cable a=new FiberRules.Cable("T1",per,1,per);for(int i=1;i<=per;i++)fiberRow(sample,FiberRules.at(a,i),false);};
        size.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){update.run();}public void onNothingSelected(AdapterView<?> p){}});update.run();
        LinearLayout calc=card(body);add(calc,text("Calcolo numero / tubetto",19,INK,true));CableForm form=new CableForm(calc,"Cavo",96);EditText n=field(calc,"Numero fibra","1",true),t=field(calc,"Tubetto","1",true),p=field(calc,"Posizione nel tubetto","1",true);
        LinearLayout output=vertical();action(calc,"Calcola da numero fibra",true,()->{try{FiberRules.Fiber f=FiberRules.at(form.read(),num(n));t.setText(""+f.tube);p.setText(""+f.position);output.removeAllViews();fiberRow(output,f,true);}catch(Exception e){error(e);}});
        action(calc,"Calcola da tubetto e posizione",false,()->{try{FiberRules.Cable a=form.read();int x=FiberRules.number(a,num(t),num(p));n.setText(""+x);output.removeAllViews();fiberRow(output,FiberRules.at(a,x),true);}catch(Exception e){error(e);}});add(calc,output);
    }
    private void fiberRow(LinearLayout parent,FiberRules.Fiber f,boolean full){LinearLayout row=horizontal();row.setMinimumHeight(dp(34));Swatch sw=new Swatch(f);row.addView(sw,new LinearLayout.LayoutParams(dp(64),dp(23)));TextView t=text(full?f.description():String.format(Locale.ITALY,"%02d  ·  %s",f.position,f.name),14,INK,false);t.setPadding(dp(10),dp(4),0,dp(4));row.addView(t,new LinearLayout.LayoutParams(0,-2,1));add(parent,row);}
    private final class Swatch extends View{
        final FiberRules.Fiber f;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Swatch(FiberRules.Fiber f){super(MainActivity.this);this.f=f;setContentDescription(f.name);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float left=dp(2),right=getWidth()-dp(2),top=dp(5),bottom=getHeight()-dp(5);RectF r=new RectF(left,top,right,bottom);
            p.setStyle(Paint.Style.FILL);p.setColor(f.color);c.drawRoundRect(r,dp(5),dp(5),p);p.setColor(0x66ffffff);c.drawRoundRect(new RectF(left+dp(3),top+dp(2),right-dp(3),top+dp(3.5f)),dp(1),dp(1),p);
            if(f.transparent){p.setColor(0xffd0dbe0);for(float x=left+dp(5);x<right-dp(4);x+=dp(8))c.drawRect(x,top,x+dp(3),bottom,p);}
            p.setColor(0xff101010);for(int j=1;j<=3&&f.marks>0;j++){float x=left+(right-left)*j/4f;c.drawRect(x,top,x+dp(2),bottom,p);if(f.marks==2)c.drawRect(x+dp(4),top,x+dp(6),bottom,p);}
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.6f));p.setColor(f.color==0xff171717?0xffaebdcc:f.color==0xffffffff?0xff7c8fa3:dark?0xff8a9cac:0xff718393);c.drawRoundRect(r,dp(5),dp(5),p);p.setStyle(Paint.Style.FILL);}
    }
    private class CableForm{
        final EditText name,total,tubes,quartine,endpoint;final Spinner per;
        CableForm(LinearLayout p,String n,int fo){
            name=field(p,"Identificativo cavo",n,false);total=field(p,"Fibre totali",String.valueOf(fo),true);
            int def=FiberRules.defaultPer(fo);tubes=field(p,"Numero tubetti",String.valueOf(fo/def),true);per=spinner(p,"Fibre per tubetto",Arrays.asList("12","24","36"));per.setSelection(def==24?1:0);
            quartine=field(p,"Quartine / denominazione (es. Q43:46)","",false);endpoint=field(p,"Elemento collegato / giunto","",false);
            action(p,"Ricalcola numero tubetti",false,()->{try{int x=num(total),cap=Integer.parseInt(per.getSelectedItem().toString());if(x<=0||x%cap!=0)throw new IllegalArgumentException("Totale non divisibile per capienza");tubes.setText(""+x/cap);}catch(Exception e){error(e);}});
        }
        FiberRules.Cable read(){return new FiberRules.Cable(required(name),num(total),num(tubes),Integer.parseInt(per.getSelectedItem().toString()));}
        JSONObject record(String direction){JSONObject o=Store.cable(read());Store.put(o,"direction",direction);Store.put(o,"quartine",str(quartine));Store.put(o,"endpoint",str(endpoint));return o;}
    }
    private LinearLayout form(){LinearLayout p=vertical();pad(p,16);return p;}
    private void dialog(String title,LinearLayout content,String positive,Runnable submit){
        ScrollView sc=new ScrollView(this);sc.addView(content);AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setView(sc).setNegativeButton("Annulla",null).setPositiveButton(positive,null).create();d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{try{submit.run();d.dismiss();render();}catch(Exception e){error(e);}}));d.show();
    }
    private void confirm(String title,String message,Runnable run){new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Annulla",null).setPositiveButton("Conferma",(d,w)->run.run()).show();}
    private class JobPicker{
        final Spinner spinner;final List<String> ids=new ArrayList<>();
        JobPicker(LinearLayout p,String selected){List<String> names=new ArrayList<>();ids.add("");names.add("Senza cantiere");int position=0;for(int i=0;i<jobs().length();i++){JSONObject j=Store.item(jobs(),i);String id=j.optString("id");ids.add(id);names.add(j.optString("name")+" · "+j.optString("city"));if(id.equals(selected))position=ids.size()-1;}spinner=MainActivity.this.spinner(p,"Cantiere",names);spinner.setSelection(position);}
        String value(){return ids.get(spinner.getSelectedItemPosition());}
    }
    private void sessionList(){
        action(body,"+ Nuova sessione",true,()->newSession(""));
        if(sessions().length()==0)note(body,"Nessuna sessione. Inizia inserendo il cavo di alimentazione.");
        for(int i=sessions().length()-1;i>=0;i--){JSONObject s=Store.item(sessions(),i);String id=s.optString("id");LinearLayout c=card(body);add(c,text(s.optString("title"),19,INK,true));FiberRules.Cable a=Store.readCable(s.optJSONObject("source"));note(c,a.name+" · "+a.total+" FO · "+jobName(s.optString("job"))+"\n"+Store.array(s,"pairs").length()+" giunzioni");action(c,"Apri sessione",false,()->openSession(id));}
    }
    private void newSession(String job){newSession(job,"","");}
    private void newSession(String job,String elementId,String elementLabel){
        LinearLayout p=form();EditText name=field(p,"Nome sessione / elemento",elementLabel,false);JobPicker jobs=new JobPicker(p,job);heading(p,"Cavo IN · alimentazione");CableForm cable=new CableForm(p,"N-",96);note(p,"Profilo FiberCop CREATION. Verifica fisicamente i colori del cavo.");
        dialog("Nuova sessione",p,"Crea",()->{FiberRules.Cable a=cable.read();if(a.name.equalsIgnoreCase("N-"))throw new IllegalArgumentException("Completa il nome N- del cavo");String id=Store.id();
            JSONObject s=Store.obj("id",id,"title",required(name),"job",jobs.value(),"profile",FiberRules.PROFILE,"element",jobs.value().equals(job)?elementId:"","source",cable.record("IN"),"targets",new JSONArray(),"pairs",new JSONArray());
            mutate(()->sessions().put(s));selectedSession=id;pairPage=0;page="Sessione";});
    }
    private void addTarget(JSONObject s){
        LinearLayout p=form();CableForm form=new CableForm(p,"",24);
        heading(p,"Prima associazione (facoltativa)");
        EditText src=field(p,"FO iniziale alimentazione","1",true),dst=field(p,"FO iniziale destinazione","1",true),qty=field(p,"Quantità giunzioni (0 = solo cavo)","0",true);
        dialog("Aggiungi cavo di uscita",p,"Aggiungi",()->{FiberRules.Cable a=form.read();JSONObject o=form.record("OUT");String id=Store.id();Store.put(o,"id",id);
            int n=num(qty);if(n<0)throw new IllegalArgumentException("Quantità non valida");
            List<FiberRules.Pair> plan=n==0?Collections.emptyList():pairRange(s,o,num(src),num(dst),n);
            mutate(()->{Store.array(s,"targets").put(o);for(FiberRules.Pair x:plan)Store.array(s,"pairs").put(Store.obj("a",x.source,"b",x.target,"target",id,"done",false));});});
    }
    private void addPairs(JSONObject s,JSONObject selected){
        JSONArray targets=Store.array(s,"targets");if(targets.length()==0){addTarget(s);return;}LinearLayout p=form();FiberRules.Cable src=Store.readCable(s.optJSONObject("source"));
        note(p,"Alimentazione: "+src.name+" · "+src.total+" FO");List<String> options=new ArrayList<>();int select=0;for(int i=0;i<targets.length();i++){JSONObject t=Store.item(targets,i);FiberRules.Cable c=Store.readCable(t);options.add(c.name+" · "+c.total+" FO");if(t==selected)select=i;}
        Spinner target=spinner(p,"Cavo da giuntare",options);target.setSelection(select);
        EditText a=field(p,"FO iniziale alimentazione","1",true),b=field(p,"FO iniziale destinazione","1",true),count=field(p,"Quantità giunzioni consecutive","1",true);
        LinearLayout preview=vertical();action(p,"Anteprima",false,()->{try{JSONObject t=Store.item(targets,target.getSelectedItemPosition());List<FiberRules.Pair> r=pairRange(s,t,num(a),num(b),num(count));preview.removeAllViews();note(preview,r.size()+" giunzioni valide. Prima e ultima:");FiberRules.Pair first=r.get(0),last=r.get(r.size()-1);fiberRow(preview,FiberRules.at(src,first.source),true);fiberRow(preview,FiberRules.at(Store.readCable(t),first.target),true);if(r.size()>1){fiberRow(preview,FiberRules.at(src,last.source),true);fiberRow(preview,FiberRules.at(Store.readCable(t),last.target),true);}}catch(Exception e){preview.removeAllViews();error(e);}});add(p,preview);
        dialog("Associa fibre",p,"Salva",()->{JSONObject t=Store.item(targets,target.getSelectedItemPosition());String id=t.optString("id");List<FiberRules.Pair> r=pairRange(s,t,num(a),num(b),num(count));mutate(()->{for(FiberRules.Pair x:r)Store.array(s,"pairs").put(Store.obj("a",x.source,"b",x.target,"target",id,"done",false));});});
    }
    private List<FiberRules.Pair> pairRange(JSONObject s,JSONObject t,int a,int b,int count){
        Set<Integer> used=new HashSet<>(),out=new HashSet<>();JSONArray pairs=Store.array(s,"pairs");for(int i=0;i<pairs.length();i++){JSONObject x=Store.item(pairs,i);used.add(x.optInt("a"));if(t.optString("id").equals(x.optString("target")))out.add(x.optInt("b"));}
        return FiberRules.range(Store.readCable(s.optJSONObject("source")),Store.readCable(t),a,b,count,used,out);
    }
    private void sessionDetail(JSONObject s){
        FiberRules.Cable src=Store.readCable(s.optJSONObject("source"));JSONArray targets=Store.array(s,"targets"),pairs=Store.array(s,"pairs");int done=0;
        for(int i=0;i<pairs.length();i++)if(Store.item(pairs,i).optBoolean("done"))done++;
        LinearLayout c=card(body);add(c,text(s.optString("title"),23,INK,true));note(c,jobName(s.optString("job"))+" · "+s.optString("profile"));add(c,text("IN · "+src.name+" · "+src.total+" FO",20,BLUE,true));note(c,cableLabel(s.optJSONObject("source")));action(c,"Modifica dati cavo IN",false,()->editCableLabels(s.optJSONObject("source")));if(!s.optString("element").isEmpty())note(c,"Elemento: "+elementName(s.optString("job"),s.optString("element")));action(c,"Collega a elemento di rete",false,()->linkSession(s));note(c,src.tubes+" tubetti × "+src.per+" fibre · "+(src.total-pairs.length())+" FO libere nella sessione");add(c,text(done+" / "+pairs.length()+" eseguite",18,INK,true));ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(Math.max(1,pairs.length()));progress.setProgress(done);add(c,progress);
        action(c,"+ Cavo OUT da giuntare",true,()->addTarget(s));action(c,"+ Associa fibre",false,()->addPairs(s,null));action(c,"Esporta riepilogo testuale",false,()->shareReport(s));action(c,"← Tutte le sessioni",false,()->go("Sessioni"));
        heading(body,"Cavi di uscita · "+targets.length());
        for(int i=0;i<targets.length();i++){JSONObject t=Store.item(targets,i);FiberRules.Cable out=Store.readCable(t);LinearLayout tc=card(body);add(tc,text("OUT · "+out.name+" · "+out.total+" FO",18,INK,true));note(tc,cableLabel(t));action(tc,"Modifica dati cavo OUT",false,()->editCableLabels(t));int n=0;for(int j=0;j<pairs.length();j++)if(t.optString("id").equals(Store.item(pairs,j).optString("target")))n++;note(tc,out.tubes+" × "+out.per+" · "+n+" giunzioni");action(tc,"+ Giunzioni su questo cavo",false,()->addPairs(s,t));if(n==0){final int ix=i;action(tc,"Rimuovi cavo",false,()->confirm("Rimuovi cavo?",out.name,()->apply(()->targets.remove(ix))));}}
        heading(body,"Giunzioni · "+pairs.length());note(body,"Cartelle ARLO: ordine di inserimento, massimo 8 posizioni. Verifica l'assegnazione fisica. Rimuovere una riga cambia l'ordine successivo.");
        pairPage=Math.min(pairPage,Math.max(0,(pairs.length()-1)/PAGE_SIZE));int first=pairPage*PAGE_SIZE,last=Math.min(pairs.length(),first+PAGE_SIZE);
        if(pairs.length()>PAGE_SIZE){note(body,"Mostra "+(first+1)+"–"+last+" di "+pairs.length());if(pairPage>0)action(body,"← Giunzioni precedenti",false,()->{pairPage--;render();});}
        for(int i=first;i<last;i++){
            final int ix=i;JSONObject x=Store.item(pairs,i);JSONObject t=Store.find(targets,x.optString("target"));FiberRules.Cable out=Store.readCable(t);LinearLayout row=card(body);add(row,text("#"+(i+1)+"  "+src.name+" → "+out.name,15,INK,true));fiberRow(row,FiberRules.at(src,x.optInt("a")),true);fiberRow(row,FiberRules.at(out,x.optInt("b")),true);note(row,FiberRules.tray(i+1));
            CheckBox check=new CheckBox(this);check.setText("Giunzione eseguita");check.setChecked(x.optBoolean("done"));add(row,check);check.setOnCheckedChangeListener((v,checked)->apply(()->Store.put(x,"done",checked)));
            action(row,"Rimuovi giunzione",false,()->confirm("Rimuovi giunzione?", "La posizione delle righe successive verrà ricalcolata.",()->apply(()->pairs.remove(ix))));
        }
        if(last<pairs.length())action(body,"Altre giunzioni →",false,()->{pairPage++;render();});
        action(body,"Elimina sessione",false,()->confirm("Elimina sessione?",s.optString("title")+" — tutte le giunzioni saranno rimosse.",()->{apply(()->{for(int i=0;i<sessions().length();i++)if(Store.item(sessions(),i).optString("id").equals(s.optString("id"))){sessions().remove(i);break;}});go("Sessioni");}));
    }
    private void shareReport(JSONObject s){
        FiberRules.Cable src=Store.readCable(s.optJSONObject("source"));StringBuilder b=new StringBuilder("MESA Field Assistant\n").append(s.optString("title")).append("\n").append(jobName(s.optString("job"))).append("\nAlimentazione: ").append(src.name).append(" / ").append(src.total).append(" FO · ").append(cableLabel(s.optJSONObject("source"))).append("\n");
        JSONArray a=Store.array(s,"pairs"),targets=Store.array(s,"targets");
        for(int i=0;i<a.length();i++){JSONObject x=Store.item(a,i);FiberRules.Cable t=Store.readCable(Store.find(targets,x.optString("target")));b.append(i+1).append(". ").append(FiberRules.at(src,x.optInt("a")).description()).append(" → ").append(t.name).append(" ").append(cableLabel(Store.find(targets,x.optString("target")))).append(" ").append(FiberRules.at(t,x.optInt("b")).description()).append(" | ").append(x.optBoolean("done")?"Eseguita":"Prevista").append("\n");}
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,b.toString());startActivity(Intent.createChooser(send,"Condividi riepilogo"));
    }
    private void jobList(){
        action(body,"+ Nuovo cantiere",true,this::newJob);if(jobs().length()==0)note(body,"Crea un cantiere per raccogliere sessioni, chiusure e documenti.");
        for(int i=jobs().length()-1;i>=0;i--){JSONObject j=Store.item(jobs(),i);LinearLayout c=card(body);add(c,text(j.optString("name"),20,INK,true));note(c,j.optString("city")+" · "+j.optString("status","Aperto"));action(c,"Apri cantiere",false,()->openJob(j.optString("id")));}
    }
    private void newJob(){
        LinearLayout p=form();EditText title=field(p,"Nome / codice cantiere","",false),city=field(p,"Comune","",false),notes=field(p,"Note / commessa","",false);
        dialog("Nuovo cantiere",p,"Crea",()->{String id=Store.id();JSONObject j=Store.obj("id",id,"name",required(title),"city",required(city),"notes",str(notes),"status","Aperto","closures",new JSONArray());mutate(()->jobs().put(j));selectedJob=id;page="Cantiere";});
    }
    private void jobDetail(JSONObject j){
        LinearLayout c=card(body);add(c,text(j.optString("name"),23,INK,true));note(c,j.optString("city")+" · "+j.optString("status","Aperto")+"\n"+j.optString("notes"));
        action(c,"+ Sessione di giunzione",true,()->newSession(j.optString("id")));action(c,"+ Elemento di rete / lavorazione",false,()->newClosure(j));action(c,"Editor sinottico virtuale",true,()->openEditor(j));action(c,"Note tecniche · PDF · email",true,()->jobReport(j));action(c,"Mappatura del cantiere",false,()->jobMap(j));action(c,"+ Sinottico",false,()->pickDoc(j.optString("id"),"","Sinottico"));action(c,"+ Mappatura / planimetria",false,()->pickDoc(j.optString("id"),"","Mappatura"));action(c,"+ File / allegato",false,()->pickDoc(j.optString("id"),"","Documento"));action(c,j.optString("status").equals("Chiuso")?"Riapri cantiere":"Chiudi cantiere",false,()->confirm("Cambia stato cantiere?","Le registrazioni restano archiviate.",()->apply(()->Store.put(j,"status",j.optString("status").equals("Chiuso")?"Aperto":"Chiuso"))));
        heading(body,"Sessioni collegate");for(int i=0;i<sessions().length();i++){JSONObject s=Store.item(sessions(),i);if(j.optString("id").equals(s.optString("job"))){LinearLayout x=card(body);action(x,s.optString("title")+" · "+Store.array(s,"pairs").length()+" FO",false,()->openSession(s.optString("id")));}}
        heading(body,"Lavorazioni / chiusure");JSONArray a=j.optJSONArray("closures");if(a!=null)for(int i=0;i<a.length();i++){JSONObject x=Store.item(a,i);final int index=i;LinearLayout r=card(body);add(r,text(x.optString("type")+" · "+x.optString("element"),18,INK,true));action(r,"Apri scheda elemento",true,()->openElement(j,x));action(r,"Modifica dati e avanzamento",false,()->editClosure(j,x));note(r,x.optString("cable")+" · "+x.optInt("joints")+" giunzioni\n"+x.optString("work")+"\n"+x.optString("date"));CheckBox done=new CheckBox(this);done.setText("Chiusura completata");done.setChecked(x.optBoolean("done"));add(r,done);done.setOnCheckedChangeListener((v,b)->apply(()->Store.put(x,"done",b)));action(r,"Rimuovi registrazione",false,()->confirm("Rimuovere lavorazione?",x.optString("element"),()->{if(elementInUse(j,x)){error(new IllegalArgumentException("Elemento collegato a foto o sessioni: rimuovi prima i collegamenti."));return;}apply(()->a.remove(index));}));}
        heading(body,"Documenti");docList(j.optString("id"));
    }
    private void newClosure(JSONObject j){editClosure(j,null);}
    private void oldClosure(JSONObject j){
        LinearLayout p=form();Spinner type=spinner(p,"Tipo elemento",Arrays.asList("ROE","PTE","Giunto di linea","Muffola","ARLO","PFS","PTA","Armadio","Pozzetto","POP","Altro"));
        EditText element=field(p,"Codice elemento / indirizzo","",false),cable=field(p,"Cavo / attestazione / spillamento","",false),count=field(p,"Numero giunzioni","0",true),work=field(p,"Lavorazione e note","",false);
        dialog("Nuovo elemento / lavorazione",p,"Salva",()->{int n=num(count);if(n<0||n>10000)throw new IllegalArgumentException("Quantità non valida");JSONObject x=Store.obj("id",Store.id(),"type",type.getSelectedItem().toString(),"element",required(element),"cable",str(cable),"joints",n,"work",str(work),"date",new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.ITALY).format(new Date()),"done",false);mutate(()->{JSONArray a=j.optJSONArray("closures");if(a==null){a=new JSONArray();Store.put(j,"closures",a);}a.put(x);});});
    }
    private void diagrams(){
        heading(body,"Editor sinottici per cantiere");for(int i=0;i<jobs().length();i++){JSONObject j=Store.item(jobs(),i);action(body,"Apri editor · "+j.optString("name"),false,()->openEditor(j));}
        action(body,"+ Importa PDF o immagine",true,()->pickDoc(""));heading(body,"Sinottici virtuali");note(body,"Schema a stella generato dalle giunzioni. Non sostituisce una planimetria di rete.");
        for(int i=0;i<sessions().length();i++){JSONObject s=Store.item(sessions(),i);LinearLayout c=card(body);add(c,text(s.optString("title"),19,INK,true));FiberRules.Cable a=Store.readCable(s.optJSONObject("source"));TextView source=text("IN · "+a.name+" · "+a.total+" FO",17,WHITE,true);pad(source,12);source.setGravity(Gravity.CENTER);source.setBackground(bg(BLUE,8));add(c,source);note(c,cableLabel(s.optJSONObject("source")));JSONArray targets=Store.array(s,"targets"),pairs=Store.array(s,"pairs");
            for(int j=0;j<targets.length();j++){JSONObject t=Store.item(targets,j);FiberRules.Cable target=Store.readCable(t);int n=0,done=0;for(int k=0;k<pairs.length();k++){JSONObject x=Store.item(pairs,k);if(t.optString("id").equals(x.optString("target"))){n++;if(x.optBoolean("done"))done++;}}
                TextView branch=text("│\n├── OUT · "+target.name+" · "+target.total+" FO\n     "+cableLabel(t)+"\n     "+done+"/"+n+" giunzioni",15,INK,false);pad(branch,8);add(c,branch);}
            action(c,"Apri dettaglio fibre",false,()->openSession(s.optString("id")));
        }
        heading(body,"Documenti importati");docList(null);
    }
    private void docList(String filter){for(int i=0;i<documents().length();i++){JSONObject d=Store.item(documents(),i);if(filter!=null&&!filter.equals(d.optString("job")))continue;LinearLayout r=card(body);add(r,text(d.optString("name"),17,INK,true));note(r,d.optString("kind",d.optBoolean("gpsPhoto")?"Foto GPS":"Documento")+" · "+jobName(d.optString("job"))+(d.optString("element").isEmpty()?"":" · "+elementName(d.optString("job"),d.optString("element"))));backupToggle(r,d);if(d.optBoolean("gpsPhoto")){note(r,gpsDetails(d));if(d.has("lat"))action(r,"Apri posizione su mappa",false,()->map(d));}action(r,"Apri documento",false,()->openDoc(d));final int idx=i;action(r,"Elimina allegato",false,()->confirm("Eliminare allegato?",d.optString("name"),()->{try{File f=store.file(d);mutate(()->documents().remove(idx));f.delete();render();}catch(Exception e){error(e);}}));}}
    private void pickDoc(String job){pickDoc(job,"");}
    private void pickDoc(String job,String element){pickDoc(job,element,"Documento");}
    private void pickDoc(String job,String element,String kind){docJob=job;docElement=element;docKind=kind;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK_DOC);}
    private void openDoc(JSONObject d){try{File f=store.file(d);if(!f.isFile())throw new IOException("Documento mancante");Uri uri=FileProvider.getUriForFile(this,getPackageName()+".files",f);Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,d.optString("mime","application/pdf")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Apri sinottico"));}catch(Exception e){error(e);}}
    private String displayName(Uri u){try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "Documento";}
    private void backup(){
        LinearLayout c=card(body);add(c,text("Account Google",21,INK,true));note(c,profile.isEmpty()?"Modalità locale · nessun account collegato":profile+" · profilo locale");
        action(c,"Accedi con Google",true,this::googleSignIn);if(!profile.isEmpty())action(c,"Rimuovi profilo locale",false,()->{profile="";googleConnected=false;getSharedPreferences("MainActivity",MODE_PRIVATE).edit().remove("profile").remove("googleConnected").apply();render();});
        note(c,"Serve il client OAuth del progetto. Il profilo non costituisce un'autenticazione server e non separa gli archivi locali.");
        LinearLayout b=card(body);add(b,text("Backup e ripristino",21,INK,true));note(b,"ZIP con cantieri, sinottici e allegati autorizzati. Le foto escluse restano solo sul dispositivo. Archivio non cifrato.");
        action(b,"Sincronizza cartella Google Drive",true,()->cloud(false));note(b,"Ultima sincronizzazione: "+getSharedPreferences("MainActivity",MODE_PRIVATE).getString("driveLast","mai"));action(b,"Ripristina ultimo backup Drive",false,()->confirm("Sostituire archivio locale?","Le foto escluse dal backup non saranno ripristinate. Esporta prima una copia locale.",()->cloud(true)));action(b,"Esporta backup ZIP",false,()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"MESA-backup-"+new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ITALY).format(new Date())+".zip");startActivityForResult(i,EXPORT);});
        action(b,"Ripristina da backup",false,()->confirm("Sostituire archivio locale?","Il ripristino sostituirà tutte le sessioni, i cantieri e gli allegati attuali. Esporta prima una copia.",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE),RESTORE)));
    }
    private void googleSignIn(){
        String client=getString(R.string.google_client_id).trim();if(client.isEmpty()){error(new IllegalArgumentException("Configura MESA_GOOGLE_CLIENT_ID e SHA-1 in Google Cloud; istruzioni nel README."));return;}
        try{
            GetSignInWithGoogleOption option=new GetSignInWithGoogleOption.Builder(client).build();
            GetCredentialRequest req=new GetCredentialRequest.Builder().addCredentialOption(option).build();
            CredentialManager.create(this).getCredentialAsync(this,req,new CancellationSignal(),this::runOnUiThread,new CredentialManagerCallback<GetCredentialResponse,GetCredentialException>(){
                @Override public void onResult(GetCredentialResponse result){try{Credential credential=result.getCredential();if(!(credential instanceof CustomCredential)||!GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType()))throw new IllegalArgumentException("Credenziale Google non riconosciuta");
                    GoogleIdTokenCredential google=GoogleIdTokenCredential.createFrom(credential.getData());profile=google.getId();googleConnected=true;getSharedPreferences("MainActivity",MODE_PRIVATE).edit().putString("profile",profile).putBoolean("googleConnected",true).putBoolean("onboardingSeen",true).apply();render();}catch(Exception e){error(e);}}
                @Override public void onError(GetCredentialException e){error(e);}
            });
        }catch(Exception e){error(e);}
    }
    interface IO {void run() throws Exception;}
    void driveWork(String title,IO work){io(title,work);}
    private void io(String title,IO work){if(busy)return;busy=true;ProgressDialog d=new ProgressDialog(this);d.setMessage(title);d.setCancelable(false);d.show();
        new Thread(()->{Exception problem=null;try{work.run();}catch(Exception e){problem=e;}final Exception error=problem;runOnUiThread(()->{busy=false;if(isFinishing()||isDestroyed())return;d.dismiss();render();if(error!=null)error(error);else toast("Operazione completata");});}).start();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request==DriveSync.REQUEST){driveSync.result(result,data);return;}if(request==GPS_PHOTO){if(gpsCamera!=null)gpsCamera.result(result);return;}if(result!=RESULT_OK||data==null||data.getData()==null||store==null)return;Uri uri=data.getData();
        if(request==EXPORT){io("Esportazione backup…",()->store.exportZip(getContentResolver().openOutputStream(uri)));return;}
        if(request==RESTORE){io("Ripristino backup…",()->store.restore(getContentResolver().openInputStream(uri)));return;}
        if(request==PICK_DOC){String mime=getContentResolver().getType(uri);if(mime==null)mime="application/octet-stream";final String mt=mime,name=displayName(uri),job=docJob,element=docElement,kind=docKind;
            if(mt.startsWith("image/"))askBackup(include->importDocument(uri,mt,name,job,element,kind,include));else importDocument(uri,mt,name,job,element,kind,true);}

    }

    private void editCableLabels(JSONObject o){LinearLayout p=form();EditText name=field(p,"Identificativo cavo",o.optString("name"),false),q=field(p,"Quartine / denominazione",o.optString("quartine"),false),e=field(p,"Elemento collegato / giunto",o.optString("endpoint"),false);dialog("Modifica dati cavo",p,"Salva",()->{String n=required(name);mutate(()->{Store.put(o,"name",n);Store.put(o,"quartine",str(q));Store.put(o,"endpoint",str(e));});});}
    private String cableLabel(JSONObject o){if(o==null)return "";String q=o.optString("quartine"),e=o.optString("endpoint");return (q.isEmpty()?"":"Quartine: "+q)+(e.isEmpty()?"":(q.isEmpty()?"":" · ")+"Elemento: "+e);}
    private JSONObject element(String jobId,String elementId){
        JSONObject j=Store.find(jobs(),jobId);if(j==null||elementId.isEmpty())return null;JSONArray a=j.optJSONArray("closures");return a==null?null:Store.find(a,elementId);
    }
    private String elementName(String j,String id){JSONObject x=element(j,id);return x==null?"Elemento non disponibile":x.optString("type")+" "+x.optString("element");}
    private String ensureElement(JSONObject x){String id=x.optString("id");if(id.isEmpty()){id=Store.id();final String key=id;mutate(()->Store.put(x,"id",key));}return id;}
    private boolean elementInUse(JSONObject j,JSONObject x){String id=x.optString("id");JSONArray edges=j.optJSONArray("edges");if(edges!=null&&!id.isEmpty())for(int k=0;k<edges.length();k++){JSONObject e=Store.item(edges,k);if(id.equals(e.optString("from"))||id.equals(e.optString("to")))return true;}if(id.isEmpty())return false;for(JSONArray a:new JSONArray[]{sessions(),documents()})for(int i=0;i<a.length();i++){JSONObject v=Store.item(a,i);if(id.equals(v.optString("element"))&&j.optString("id").equals(v.optString("job")))return true;}return false;}
    private void openElement(JSONObject j,JSONObject x){try{String id=ensureElement(x);selectedJob=j.optString("id");selectedElement=id;go("Elemento");}catch(Exception e){error(e);}}
    private String selectedElement="",docElement="";
    private void elementPage(){
        JSONObject j=job(),x=element(selectedJob,selectedElement);if(j==null||x==null){note(body,"Elemento non disponibile");action(body,"Cantieri",false,()->go("Cantieri"));return;}
        LinearLayout c=card(body);add(c,text(elementName(selectedJob,selectedElement),23,INK,true));note(c,j.optString("name")+" · "+j.optString("city")+"\n"+x.optString("work"));
        action(c,"GPS Map Camera · scatta foto",true,()->gpsCamera.start(selectedJob,selectedElement,elementName(selectedJob,selectedElement)));
        action(c,"+ Importa foto o documento",false,()->pickDoc(selectedJob,selectedElement));
        action(c,"+ Sessione IN / OUT",false,()->newSession(selectedJob,selectedElement,elementName(selectedJob,selectedElement)));
        action(c,"← Cantiere",false,()->go("Cantiere"));
        heading(body,"Sessioni collegate");for(int i=0;i<sessions().length();i++){JSONObject v=Store.item(sessions(),i);if(selectedJob.equals(v.optString("job"))&&selectedElement.equals(v.optString("element")))action(body,v.optString("title")+" · "+Store.array(v,"pairs").length()+" giunzioni",false,()->openSession(v.optString("id")));}
        heading(body,"Foto e posizione");int n=0;for(int i=documents().length()-1;i>=0;i--){JSONObject d=Store.item(documents(),i);if(selectedJob.equals(d.optString("job"))&&selectedElement.equals(d.optString("element"))){if(d.optBoolean("gpsPhoto"))photoCard(d);else{LinearLayout imported=card(body);add(imported,text(d.optString("name"),17,INK,true));note(imported,"Allegato importato · nessuna posizione verificata");action(imported,"Apri allegato",false,()->openDoc(d));}n++;}}if(n==0)note(body,"Nessuna foto associata.");
    }
    private void linkSession(JSONObject s){
        LinearLayout p=form();List<String> labels=new ArrayList<>(),js=new ArrayList<>();List<JSONObject> elements=new ArrayList<>();
        labels.add("Nessun elemento");js.add(s.optString("job"));elements.add(null);
        for(int i=0;i<jobs().length();i++){JSONObject j=Store.item(jobs(),i);JSONArray a=j.optJSONArray("closures");if(a==null)continue;for(int k=0;k<a.length();k++){JSONObject x=Store.item(a,k);labels.add(j.optString("name")+" · "+x.optString("type")+" "+x.optString("element"));js.add(j.optString("id"));elements.add(x);}}
        Spinner pick=spinner(p,"Elemento di rete",labels);dialog("Collega sessione",p,"Collega",()->{int i=pick.getSelectedItemPosition();JSONObject x=elements.get(i);String id=x==null?"":ensureElement(x);mutate(()->{Store.put(s,"job",js.get(i));Store.put(s,"element",id);});});
    }
    private void cameraPage(){
        LinearLayout c=card(body);add(c,text("GPS Map Camera",22,INK,true));note(c,"Foto con coordinate, data, precisione e riferimento elemento. La posizione viene rilevata dopo lo scatto; puoi salvare senza GPS se non è disponibile.");
        action(c,"+ Scatta per elemento",true,this::choosePhotoElement);
        heading(body,"Foto geolocalizzate");int count=0;for(int i=documents().length()-1;i>=0;i--){JSONObject d=Store.item(documents(),i);if(d.optBoolean("gpsPhoto")){photoCard(d);count++;}}if(count==0)note(body,"Nessuna foto. Crea un elemento nel cantiere e scatta.");
    }
    private void choosePhotoElement(){
        List<String> names=new ArrayList<>(),ids=new ArrayList<>();List<JSONObject> els=new ArrayList<>();
        for(int i=0;i<jobs().length();i++){JSONObject j=Store.item(jobs(),i);JSONArray a=j.optJSONArray("closures");if(a==null)continue;for(int k=0;k<a.length();k++){JSONObject x=Store.item(a,k);names.add(j.optString("name")+" · "+x.optString("type")+" "+x.optString("element"));ids.add(j.optString("id"));els.add(x);}}
        if(names.isEmpty()){note(body,"Crea prima un elemento di rete in Cantieri.");action(body,"Apri cantieri",false,()->go("Cantieri"));return;}
        new AlertDialog.Builder(this).setTitle("Associa foto a elemento").setItems(names.toArray(new String[0]),(d,i)->{try{JSONObject x=els.get(i);String id=ensureElement(x);gpsCamera.start(ids.get(i),id,x.optString("type")+" "+x.optString("element"));}catch(Exception e){error(e);}}).setNegativeButton("Annulla",null).show();
    }
    private String gpsDetails(JSONObject d){return d.optString("capturedAt")+(d.has("lat")?String.format(Locale.US," · %.6f, %.6f · ±%.0f m",d.optDouble("lat"),d.optDouble("lon"),d.optDouble("accuracy")):" · GPS non disponibile");}
    private void map(JSONObject d){
        if(!d.has("lat")||!d.has("lon"))return;
        String pos=String.format(Locale.US,"%.6f,%.6f",d.optDouble("lat"),d.optDouble("lon"));
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("geo:"+pos+"?q="+Uri.encode(pos+" ("+elementName(d.optString("job"),d.optString("element"))+")"))));}
        catch(ActivityNotFoundException e){error(new IllegalArgumentException("Nessuna app mappe installata. Coordinate: "+pos));}
    }
    private void photoCard(JSONObject d){
        LinearLayout c=card(body);add(c,text(elementName(d.optString("job"),d.optString("element")),17,INK,true));note(c,gpsDetails(d));backupToggle(c,d);
        try{BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=8;Bitmap bitmap=BitmapFactory.decodeFile(store.file(d).getAbsolutePath(),opts);if(bitmap!=null){ImageView iv=new ImageView(this);iv.setImageBitmap(bitmap);iv.setAdjustViewBounds(true);iv.setMaxHeight(dp(200));iv.setScaleType(ImageView.ScaleType.FIT_CENTER);add(c,iv);}}catch(Exception ignored){}
        action(c,"Apri foto",false,()->openDoc(d));if(d.has("lat"))action(c,"Apri posizione su mappa",false,()->map(d));
        action(c,"Condividi foto",false,()->{try{Uri u=FileProvider.getUriForFile(this,getPackageName()+".files",store.file(d));Intent i=new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);i.setClipData(ClipData.newRawUri("Foto elemento",u));startActivity(Intent.createChooser(i,"Condividi foto"));}catch(Exception e){error(e);}});
    }
    void cameraError(Exception e){error(e);}
    void cameraSave(File stamped,String job,String element,String label,String date,android.location.Location fix){askBackup(include->saveCamera(stamped,job,element,label,date,fix,include));}
    private void saveCamera(File stamped,String job,String element,String label,String date,android.location.Location fix,boolean include){
        io("Salvataggio foto GPS…",()->{String file=store.addDocument(new FileInputStream(stamped));try{
            JSONObject d=Store.obj("id",Store.id(),"name",label+" · "+date,"mime","image/jpeg","file",file,"job",job,"element",element,"gpsPhoto",true,"capturedAt",date,"backup",include,"kind","Foto GPS");
            if(fix!=null){Store.put(d,"lat",fix.getLatitude());Store.put(d,"lon",fix.getLongitude());Store.put(d,"accuracy",(double)fix.getAccuracy());Store.put(d,"fixTime",fix.getTime());}
            mutate(()->documents().put(d));}catch(Exception e){new File(store.docs,file).delete();throw e;}finally{stamped.delete();}});
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==GPS_PERMISSION&&gpsCamera!=null)gpsCamera.permissionResult();}
    @Override protected void onDestroy(){if(gpsCamera!=null)gpsCamera.close();super.onDestroy();}


    interface Choice {void accept(boolean value);}
    private void askBackup(Choice choice){new AlertDialog.Builder(this).setTitle("Includere la foto nel backup?").setMessage("La foto sarà sempre salvata sul dispositivo. Scegli se includerla anche negli archivi e nella sincronizzazione Drive.").setPositiveButton("Includi",(d,w)->choice.accept(true)).setNegativeButton("Solo sul telefono",(d,w)->choice.accept(false)).setCancelable(false).show();}
    private void backupToggle(LinearLayout p,JSONObject d){if(!d.optString("mime").startsWith("image/"))return;CheckBox b=new CheckBox(this);b.setText("Includi nel backup / Drive");b.setChecked(d.optBoolean("backup",false));add(p,b);b.setOnCheckedChangeListener((v,checked)->apply(()->Store.put(d,"backup",checked)));}
    private void importDocument(Uri uri,String mime,String name,String job,String element,String kind,boolean backup){
        io("Importazione allegato…",()->{String file=store.addDocument(getContentResolver().openInputStream(uri));try{mutate(()->documents().put(Store.obj("id",Store.id(),"name",name,"mime",mime,"file",file,"job",job,"element",element,"kind",kind,"backup",backup)));}catch(Exception e){new File(store.docs,file).delete();throw e;}});
    }
    private void editClosure(JSONObject j,JSONObject current){
        LinearLayout p=form();List<String> types=Arrays.asList("Armadio","ARLO","PFS","ROE","PTE","PTA","Giunto di linea","Muffola","Pozzetto","POP","Altro");JSONObject x=current==null?new JSONObject():current;
        Spinner type=spinner(p,"Tipo elemento",types);type.setSelection(Math.max(0,types.indexOf(x.optString("type"))));
        EditText element=field(p,"Codice elemento / quartine",x.optString("element"),false),branch=field(p,"Ramo / quartine",x.optString("branch"),false),installation=field(p,"Tipo / posa / capacità UI",x.optString("installation"),false),cable=field(p,"Cavi / attestazioni",x.optString("cable"),false);
        EditText att=field(p,"Attestazioni",String.valueOf(x.optInt("attestations")),true),spill=field(p,"Spillamenti",String.valueOf(x.optInt("spillages")),true),count=field(p,"Giunzioni",String.valueOf(x.optInt("joints")),true),work=field(p,"Lavorazione e note",x.optString("work"),false),blocker=field(p,"Impedimenti / da fare",x.optString("blocker"),false);
        List<String> statuses=Arrays.asList("Da completare","In corso","Completato","KO / impedimento","Manca cavo","Proprietà privata");Spinner status=spinner(p,"Stato",statuses);status.setSelection(Math.max(0,statuses.indexOf(x.optBoolean("done")?"Completato":x.optString("workStatus"))));
        dialog(current==null?"Nuovo elemento":"Modifica elemento",p,"Salva",()->{String name=required(element);int n=num(count),at=num(att),sp=num(spill);if(n<0||at<0||sp<0||n>10000||at>10000||sp>10000)throw new IllegalArgumentException("Quantità non valida");
            mutate(()->{if(x.optString("id").isEmpty())Store.put(x,"id",Store.id());Store.put(x,"type",type.getSelectedItem().toString());Store.put(x,"element",name);Store.put(x,"branch",str(branch));Store.put(x,"installation",str(installation));Store.put(x,"cable",str(cable));Store.put(x,"attestations",at);Store.put(x,"spillages",sp);Store.put(x,"joints",n);Store.put(x,"work",str(work));Store.put(x,"blocker",str(blocker));Store.put(x,"workStatus",status.getSelectedItem().toString());Store.put(x,"done",status.getSelectedItemPosition()==2);Store.put(x,"date",JobReport.date());if(current==null){JSONArray a=j.optJSONArray("closures");if(a==null){a=new JSONArray();Store.put(j,"closures",a);}a.put(x);}});});
    }
    private void jobReport(JSONObject j){
        LinearLayout p=form();note(p,"Riepilogo generato da elementi e sessioni. Modifica il testo prima di esportare o inviare.");
        EditText e=new EditText(this);e.setText(JobReport.notes(j,sessions()));e.setTextSize(15);e.setGravity(Gravity.TOP);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);e.setMinLines(10);e.setMaxLines(15);add(p,e);
        CheckBox attachments=new CheckBox(this);attachments.setText("Allega anche documenti e foto del cantiere");add(p,attachments);
        action(p,"Copia note tecniche",false,()->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Rapporto",str(e)));toast("Note copiate");});
        action(p,"Genera PDF",true,()->reportShare(j,str(e),false,false));action(p,"Email con PDF",true,()->reportShare(j,str(e),true,attachments.isChecked()));
        ScrollView sc=new ScrollView(this);sc.addView(p);new AlertDialog.Builder(this).setTitle("Rapporto tecnico").setView(sc).setNegativeButton("Chiudi",null).show();
    }
    private void reportShare(JSONObject j,String content,boolean email,boolean withFiles){try{File pdf=JobReport.pdf(new File(getCacheDir(),"reports"),j.optString("name")+" · "+j.optString("city"),content);Uri u=FileProvider.getUriForFile(this,getPackageName()+".files",pdf);
        ArrayList<Uri> uris=new ArrayList<>();uris.add(u);if(withFiles)for(int i=0;i<documents().length();i++){JSONObject d=Store.item(documents(),i);if(j.optString("id").equals(d.optString("job"))&&store.file(d).isFile())uris.add(FileProvider.getUriForFile(this,getPackageName()+".files",store.file(d)));}
        Intent i;if(email){i=new Intent(Intent.ACTION_SEND_MULTIPLE).setType(uris.size()>1?"*/*":"application/pdf").putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris).putExtra(Intent.EXTRA_SUBJECT,"Rapporto tecnico – "+j.optString("name")).putExtra(Intent.EXTRA_TEXT,content);}else{i=new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,u);}
        ClipData clip=ClipData.newRawUri("Rapporto MESA",u);for(int k=1;k<uris.size();k++)clip.addItem(new ClipData.Item(uris.get(k)));i.setClipData(clip);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,email?"Invia rapporto con app email":"Salva o condividi PDF"));
    }catch(Exception e){error(e);}}
    private void jobMap(JSONObject j){selectedJob=j.optString("id");go("Mappatura");}
    private void mapPage(JSONObject j){
        note(body,"Posizioni delle foto rilevate sul campo · schema relativo, non cartografia stradale.");
        ArrayList<JSONObject> points=new ArrayList<>();for(int i=0;i<documents().length();i++){JSONObject d=Store.item(documents(),i);if(j.optString("id").equals(d.optString("job"))&&d.has("lat")&&d.has("lon"))points.add(d);}
        if(points.isEmpty())note(body,"Nessuna posizione registrata. Scatta foto GPS dagli elementi.");
        else{View mapView=new View(this){final Paint p=new Paint(3);protected void onDraw(Canvas c){float w=getWidth(),h=getHeight(),pad=dp(28);double minX=180,maxX=-180,minY=90,maxY=-90;for(JSONObject d:points){minX=Math.min(minX,d.optDouble("lon"));maxX=Math.max(maxX,d.optDouble("lon"));minY=Math.min(minY,d.optDouble("lat"));maxY=Math.max(maxY,d.optDouble("lat"));}c.drawColor(dark?SURFACE:0xffe8eff3);p.setColor(dark?SOFT:0xffcbdbe2);for(int k=1;k<8;k++){c.drawLine(w*k/8,0,w*k/8,h,p);c.drawLine(0,h*k/8,w,h*k/8,p);}p.setTextSize(dp(11));for(int k=0;k<points.size();k++){JSONObject d=points.get(k);float x=pad+(float)((d.optDouble("lon")-minX)/Math.max(0.00001,maxX-minX))*(w-2*pad),y=h-pad-(float)((d.optDouble("lat")-minY)/Math.max(0.00001,maxY-minY))*(h-2*pad);p.setColor(BLUE);c.drawCircle(x,y,dp(9),p);p.setColor(WHITE);c.drawText(""+(k+1),x-dp(3),y+dp(4),p);}}};body.addView(mapView,new LinearLayout.LayoutParams(-1,dp(290)));
        for(int k=0;k<points.size();k++){JSONObject d=points.get(k);action(body,(k+1)+" · "+elementName(d.optString("job"),d.optString("element")),false,()->map(d));}}
        action(body,"+ Allega planimetria / KML / GPX",false,()->pickDoc(j.optString("id"),"","Mappatura"));action(body,"← Cantiere",false,()->go("Cantiere"));
    }
    private void openEditor(JSONObject j){selectedJob=j.optString("id");go("Editor sinottico");}
    private void editorPage(JSONObject j){
        note(body,"Trascina un elemento per posizionarlo. Tocca per selezionare; collega due nodi con un cavo. Pizzica per zoom, trascina lo sfondo per spostarti.");
        NetworkEditor ed=new NetworkEditor(this,j,new NetworkEditor.Host(){
            public void change(Runnable r){mutate(r);}
            public void refresh(){render();}
            public void error(Exception e){MainActivity.this.error(e);}
            public void details(JSONObject x){openElement(j,x);}
            public void edit(JSONObject x){editClosure(j,x);}
            public void addNode(){newClosure(j);}
        });body.addView(ed,new LinearLayout.LayoutParams(-1,dp(560)));action(body,"← Cantiere",false,()->go("Cantiere"));
    }


    private void loadPalette(){
        BLUE=getSharedPreferences("MainActivity",MODE_PRIVATE).getInt("accent",0xff237ea8);INK=dark?0xffe6edf5:0xff182b37;MUTED=dark?0xffa5b6c7:0xff526575;BG=dark?0xff0c1521:0xfff0f3f6;SURFACE=dark?0xff172332:0xffffffff;SOFT=dark?0xff213449:0xffe6f1f8;
        getWindow().setStatusBarColor(dark?0xff0c1521:BLUE);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    boolean isDark(){return dark;}
    private void onboarding(){new AlertDialog.Builder(this).setTitle("Benvenuto in MESA").setMessage("Accedi con Google per collegare il tuo account e usare backup e ripristino cloud. Puoi utilizzare colorazioni, cantieri e giunzioni anche offline senza account.").setPositiveButton("Accedi con Google",(d,w)->googleSignIn()).setNegativeButton("Continua offline",(d,w)->getSharedPreferences("MainActivity",MODE_PRIVATE).edit().putBoolean("onboardingSeen",true).apply()).setCancelable(false).show();}
    private void cloud(boolean pull){if(!googleConnected||profile.isEmpty()){new AlertDialog.Builder(this).setTitle("Account Google necessario").setMessage("Per usare la sincronizzazione cloud accedi prima con Google. I dati locali restano disponibili.").setPositiveButton("Accedi",(d,w)->googleSignIn()).setNegativeButton("Annulla",null).show();return;}driveSync.start(pull,profile);}
    private void appearance(){
        LinearLayout c=card(body);add(c,text("Aspetto",24,INK,true));note(c,"Scegli il tema e il colore principale. I colori tecnici delle fibre non cambiano.");
        action(c,(dark?"✓  ":"")+"Scuro · predefinito",dark,()->setAppearance(true,BLUE));action(c,(!dark?"✓  ":"")+"Chiaro",!dark,()->setAppearance(false,BLUE));
        heading(c,"Colore principale");String[] names={"Blu oceano","Indaco","Verde petrolio","Viola","Arancio"};int[] accents={0xff237ea8,0xff4458b6,0xff167765,0xff7650ae,0xffa84f20};
        for(int i=0;i<names.length;i++){final int color=accents[i];LinearLayout r=horizontal();View sw=new View(this);sw.setBackground(bg(color,8));r.addView(sw,new LinearLayout.LayoutParams(dp(34),dp(34)));TextView t=text((BLUE==color?"✓  ":"")+names[i],16,INK,true);pad(t,12);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));r.setOnClickListener(v->setAppearance(dark,color));add(c,r);}
        action(c,"Riproduci splash screen",false,()->{starting=true;setContentView(new FusionSplash(this,dark,BLUE));new Handler(Looper.getMainLooper()).postDelayed(()->{if(!isFinishing()&&!isDestroyed()){starting=false;render();}},1550);});
    }
    private void setAppearance(boolean d,int color){getSharedPreferences("MainActivity",MODE_PRIVATE).edit().putBoolean("dark",d).putInt("accent",color).apply();recreate();}

}
