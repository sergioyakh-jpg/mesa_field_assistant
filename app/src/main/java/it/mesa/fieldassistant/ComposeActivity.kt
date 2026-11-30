package it.mesa.fieldassistant

import android.Manifest
import android.accounts.Account
import android.content.*
import android.content.pm.PackageManager
import android.location.*
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.credentials.*
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.*
import org.json.*
import java.io.*
import java.util.Locale

private data class Field(val key:String,val label:String,val value:String="",val options:List<String> = emptyList(),val multi:Boolean=false)
private data class Form(val title:String,val fields:List<Field>,val save:(Map<String,String>)->Unit)
private data class Prompt(val title:String,val text:String,val yes:String="Conferma",val no:String="Annulla",val action:()->Unit,val negative:(()->Unit)?=null)
private val TYPES=listOf("Armadio","ARLO","PFS","ROE","PTE","PTA","Giunto di linea","Muffola","Pozzetto","POP","Altro")
private val STATES=listOf("Da completare","In corso","Completato","KO / impedimento","Manca cavo","Proprietà privata")

class ComposeActivity:ComponentActivity(){
    private lateinit var store:Store
    private val prefs by lazy{getSharedPreferences("MainActivity",MODE_PRIVATE)}
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var revision by mutableIntStateOf(0)
    private var page by mutableStateOf("Home")
    private var jobId by mutableStateOf("")
    private var sessionId by mutableStateOf("")
    private var elementId by mutableStateOf("")
    private var selectedNode by mutableStateOf("")
    private var selectedEdge by mutableStateOf("")
    private var connectFrom by mutableStateOf("")
    private var dark by mutableStateOf(true)
    private var accent by mutableIntStateOf(0xff237ea8.toInt())
    private var profile by mutableStateOf("")
    private var form by mutableStateOf<Form?>(null)
    private var prompt by mutableStateOf<Prompt?>(null)
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var busyLabel by mutableStateOf("")
    private var reportText by mutableStateOf("")
    private var pairPage by mutableIntStateOf(0)
    private var pendingJob=""
    private var pendingElement=""
    private var pendingKind=""
    private var photoFile=""
    private var pullDrive=false
    private var graph:NetworkCanvas?=null
    private var locationManager:LocationManager?=null
    private var locationListener:LocationListener?=null
    private val handler=Handler(Looper.getMainLooper())
    private var locationTimeout:Runnable?=null
    private var capturedFix:Location?=null
    private var capturedAt=""
    private val openDocument=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)guard{
        val mime=contentResolver.getType(uri)?:"application/octet-stream";val name=displayName(uri);val j=pendingJob;val e=pendingElement;val kind=pendingKind
        if(mime.startsWith("image/"))askPhoto{include->importFile(uri,mime,name,j,e,kind,include)}else importFile(uri,mime,name,j,e,kind,true)
    }}
    private val exportZip=registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri->if(uri!=null)work("Esportazione ZIP"){store.exportZip(contentResolver.openOutputStream(uri))}}
    private val restoreZip=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)askRestore{work("Ripristino ZIP"){store.restore(contentResolver.openInputStream(uri))}}}
    private val camera=registerForActivityResult(ActivityResultContracts.TakePicture()){ok->if(ok&&File(photoFile).isFile)locatePhoto()else{File(photoFile).delete();photoFile=""}}
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){launchCamera()}
    private val driveAuth=registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->if(result.resultCode==RESULT_OK)guard{driveAuthorized(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data))}}
    override fun onCreate(savedInstanceState:Bundle?){
        setTheme(if(prefs.getBoolean("dark",true))R.style.AppThemeDark else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        dark=prefs.getBoolean("dark",true);accent=prefs.getInt("accent",0xff237ea8.toInt());profile=if(prefs.getBoolean("googleConnected",false))prefs.getString("profile","").orEmpty()else ""
        if(savedInstanceState!=null){page=savedInstanceState.getString("page","Home");jobId=savedInstanceState.getString("job","");elementId=savedInstanceState.getString("element","");sessionId=savedInstanceState.getString("session","");pendingJob=savedInstanceState.getString("pendingJob","");pendingElement=savedInstanceState.getString("pendingElement","");pendingKind=savedInstanceState.getString("pendingKind","Documento");photoFile=savedInstanceState.getString("photo","");pullDrive=savedInstanceState.getBoolean("pullDrive")}
        try{store=Store(this)}catch(e:Exception){setContent{MaterialTheme{Column(Modifier.padding(24.dp)){Text("Archivio non leggibile");Text(e.message.orEmpty());Button(onClick={finish()}){Text("Chiudi")}}}};return}
        setContent{
            var splash by remember{mutableStateOf(savedInstanceState==null)}
            if(splash){AndroidView(factory={FusionSplash(it,dark,accent)},modifier=Modifier.fillMaxSize());LaunchedEffect(Unit){delay(1550);splash=false;if(profile.isEmpty()&&!prefs.getBoolean("onboardingSeen",false))onboarding()}}
            else App()
        }
    }
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putString("page",page);out.putString("job",jobId);out.putString("element",elementId);out.putString("session",sessionId);out.putString("pendingJob",pendingJob);out.putString("pendingElement",pendingElement);out.putString("pendingKind",pendingKind);out.putString("photo",photoFile);out.putBoolean("pullDrive",pullDrive)}
    override fun onDestroy(){stopLocation();scope.cancel();super.onDestroy()}
    private fun jobs()=Store.array(store.data,"jobs").items()
    private fun sessions()=Store.array(store.data,"sessions").items()
    private fun documents()=Store.array(store.data,"documents").items()
    private fun job()=jobs().find{it.optString("id")==jobId}
    private fun elements(j:JSONObject)=j.optJSONArray("closures")?.items().orEmpty()
    private fun element(j:JSONObject?)=j?.let{elements(it).find{x->x.optString("id")==elementId}}
    private fun session()=sessions().find{it.optString("id")==sessionId}
    private fun name(x:JSONObject)=x.optString("type")+" "+x.optString("element")
    private fun touch(){revision++}
    private fun guard(run:()->Unit){try{run()}catch(e:Exception){message=e.message?:e.javaClass.simpleName}}
    private fun mutate(run:()->Unit){val old=JSONObject(store.data.toString());try{run();store.save();touch()}catch(e:Exception){store.data=old;touch();throw e}}
    private fun work(label:String,run:()->Unit)=work(label,run,{})
    private fun work(label:String,run:()->Unit,after:()->Unit){if(busy)return;busy=true;busyLabel=label;scope.launch{try{withContext(Dispatchers.IO){run()};touch();after();message="Operazione completata"}catch(e:Exception){message=e.message?:"Operazione non riuscita"}finally{busy=false}}}
    private fun confirm(title:String,text:String,run:()->Unit){prompt=Prompt(title,text,action=run)}
    private fun go(p:String){page=p;if(p!="Editor sinottico"){selectedNode="";selectedEdge="";connectFrom=""}}
    private fun openJob(j:JSONObject){jobId=j.optString("id");go("Cantiere")}
    private fun openSession(s:JSONObject){sessionId=s.optString("id");pairPage=0;go("Sessione")}
    private fun openElement(j:JSONObject,x:JSONObject){if(x.optString("id").isEmpty())mutate{x.put("id",Store.id())};jobId=j.optString("id");elementId=x.optString("id");go("Elemento")}
    private fun openEditor(j:JSONObject){if(elements(j).any{it.optString("id").isEmpty()})mutate{elements(j).filter{it.optString("id").isEmpty()}.forEach{it.put("id",Store.id())}};jobId=j.optString("id");selectedNode="";selectedEdge="";connectFrom="";go("Editor sinottico")}
    private fun showForm(title:String,fields:List<Field>,save:(Map<String,String>)->Unit){form=Form(title,fields,save)}
    private fun required(v:Map<String,String>,k:String)=v[k].orEmpty().trim().also{require(it.isNotBlank()){"Campo obbligatorio: $k"}}
    private fun num(v:Map<String,String>,k:String)=v[k].orEmpty().toIntOrNull()?:throw IllegalArgumentException("Numero non valido: $k")
    private fun fld(x:JSONObject?,k:String,label:String,default:String="",options:List<String> = emptyList(),multi:Boolean=false)=Field(k,label,x?.optString(k,default)?:default,options,multi)
    private fun completed(s:JSONObject)=s.arr("pairs").items().count{it.optBoolean("done")}
    private fun cableFields(x:JSONObject?=null,n:String="",fo:Int=24):List<Field>{val per=FiberRules.defaultPer(fo);return listOf(fld(x,"name","Identificativo cavo",n),fld(x,"total","Fibre totali","$fo"),fld(x,"tubes","Tubetti","${fo/per}"),fld(x,"per","Fibre per tubetto","$per",listOf("12","24","36")),fld(x,"quartine","Quartine / denominazione"),fld(x,"endpoint","Elemento / giunto collegato"))}
    private fun readCable(v:Map<String,String>,direction:String):JSONObject=Store.cable(FiberRules.Cable(required(v,"name"),num(v,"total"),num(v,"tubes"),num(v,"per"))).apply{put("direction",direction);put("quartine",v["quartine"].orEmpty());put("endpoint",v["endpoint"].orEmpty())}
    private fun newJob(){showForm("Nuovo cantiere",listOf(Field("name","Nome / codice"),Field("city","Comune"),Field("notes","Note",multi=true))){v->val j=Store.obj("id",Store.id(),"name",required(v,"name"),"city",required(v,"city"),"notes",v["notes"],"status","Aperto","closures",JSONArray(),"edges",JSONArray());mutate{store.data.arr("jobs").put(j)};openJob(j)}}
    private fun editElement(j:JSONObject,x:JSONObject?=null){showForm(if(x==null)"Nuovo elemento" else "Modifica elemento",listOf(fld(x,"type","Tipo","Armadio",TYPES),fld(x,"element","Codice / quartine"),fld(x,"branch","Ramo / quartine"),fld(x,"installation","Modello / posa / capacità UI"),fld(x,"cable","Cavi / attestazioni"),fld(x,"attestations","Attestazioni","0"),fld(x,"spillages","Spillamenti","0"),fld(x,"joints","Giunzioni","0"),fld(x,"workStatus","Stato",if(x?.optBoolean("done")==true)"Completato" else STATES.first(),STATES),fld(x,"work","Lavorazioni",multi=true),fld(x,"blocker","Impedimenti / da fare",multi=true))){v->
        val code=required(v,"element");val quantities=listOf("attestations","spillages","joints").associateWith{num(v,it).also{n->require(n in 0..10000){"Quantità non valida"}}}
        mutate{val n=x?:Store.obj("id",Store.id());if(n.optString("id").isEmpty())n.put("id",Store.id());for((k,value) in v)n.put(k,quantities[k]?:value);n.put("element",code);n.put("done",v["workStatus"]=="Completato");n.put("date",FieldServices.date());if(x==null)j.arr("closures").put(n)}
    }}
    private fun newSession(j:String="",e:String=""){showForm("Nuova sessione",listOf(Field("title","Nome sessione"))+cableFields(n="N-",fo=96)){v->val s=Store.obj("id",Store.id(),"title",required(v,"title"),"job",j,"element",e,"profile",FiberRules.PROFILE,"source",readCable(v,"IN"),"targets",JSONArray(),"pairs",JSONArray());mutate{store.data.arr("sessions").put(s)};openSession(s)}}
    private fun addTarget(s:JSONObject){showForm("Cavo OUT",cableFields()){v->val c=readCable(v,"OUT");val n=c.optString("name");require((listOf(s.getJSONObject("source"))+s.arr("targets").items()).none{it.optString("name").equals(n,true)}){"Nome cavo duplicato"};c.put("id",Store.id());mutate{s.arr("targets").put(c)}}}
    private fun editCable(s:JSONObject,c:JSONObject){showForm("Modifica dati cavo",listOf(fld(c,"name","Identificativo"),fld(c,"quartine","Quartine"),fld(c,"endpoint","Elemento collegato"))){v->val n=required(v,"name");require((listOf(s.getJSONObject("source"))+s.arr("targets").items()).filter{it!==c}.none{it.optString("name").equals(n,true)}){"Nome duplicato"};mutate{c.put("name",n);c.put("quartine",v["quartine"]);c.put("endpoint",v["endpoint"])}}}
    private fun addPairs(s:JSONObject,t:JSONObject){showForm("Associa fibre",listOf(Field("a","FO IN iniziale","1"),Field("b","FO OUT iniziale","1"),Field("count","Quantità","1"))){v->val pairs=s.arr("pairs").items();val id=t.optString("id");val range=FiberRules.range(Store.readCable(s.optJSONObject("source")),Store.readCable(t),num(v,"a"),num(v,"b"),num(v,"count"),pairs.map{it.optInt("a")}.toSet(),pairs.filter{it.optString("target")==id}.map{it.optInt("b")}.toSet());mutate{range.forEach{s.arr("pairs").put(Store.obj("a",it.source,"b",it.target,"target",id,"done",false))}}}}
    private fun linkSession(s:JSONObject){val choices=mutableListOf("Nessun elemento" to (s.optString("job") to ""));jobs().forEach{j->elements(j).forEach{x->if(x.optString("id").isEmpty())mutate{x.put("id",Store.id())};choices.add((j.optString("name")+" · "+name(x)+" ["+x.optString("id").take(6)+"]") to (j.optString("id") to x.optString("id")))}};showForm("Collega sessione",listOf(Field("pick","Elemento",choices.first().first,choices.map{it.first}))){v->val pair=choices.first{it.first==v["pick"]}.second;mutate{s.put("job",pair.first);s.put("element",pair.second)}}}
    private fun edgeForm(j:JSONObject,from:String,to:String,e:JSONObject?=null){showForm("Cavo IN → OUT",listOf(fld(e,"name","Identificativo"),fld(e,"kind","Tipo / posa"),fld(e,"fo","Fibre","24"),fld(e,"length","Metri"),fld(e,"quartine","Quartine"),fld(e,"notes","Note"),fld(e,"status","Stato","Previsto",listOf("Previsto","Posato","Attestato","Guasto / KO")))){v->val n=required(v,"name");val fo=num(v,"fo");require(fo in 1..3456){"Numero FO non valido"};val len=v["length"].orEmpty();require(len.isBlank()||len.toDoubleOrNull()?.let{it.isFinite()&&it>=0}==true){"Lunghezza non valida"};val x=e?:Store.obj("id",Store.id(),"from",from,"to",to);mutate{for((k,value)in v)x.put(k,if(k=="fo")fo else value);x.put("name",n);if(e==null)j.arr("edges").put(x)};selectedEdge=x.optString("id");selectedNode=""}}
    private fun importPick(j:String,e:String="",kind:String="Documento"){pendingJob=j;pendingElement=e;pendingKind=kind;openDocument.launch(arrayOf("*/*"))}
    private fun displayName(u:Uri):String=contentResolver.query(u,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else "Documento"}?:"Documento"
    private fun askPhoto(run:(Boolean)->Unit){prompt=Prompt("Includere la foto nel backup?","La foto resta sul dispositivo. Scegli se includerla anche negli archivi e su Drive.","Includi","Solo telefono",{run(true)},{run(false)})}
    private fun importFile(u:Uri,mime:String,n:String,j:String,e:String,kind:String,include:Boolean){work("Importazione allegato"){val f=store.addDocument(contentResolver.openInputStream(u));try{store.data.arr("documents").put(Store.obj("id",Store.id(),"file",f,"name",n,"mime",mime,"job",j,"element",e,"kind",kind,"backup",include));store.save()}catch(x:Exception){File(store.docs,f).delete();throw x}}}
    private fun fileUri(f:File)=FileProvider.getUriForFile(this,packageName+".files",f)
    private fun openFile(d:JSONObject){val f=store.file(d);require(f.isFile){"Allegato mancante"};startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(fileUri(f),d.optString("mime","application/octet-stream")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Apri allegato"))}
    private fun share(files:List<File>,mime:String,subject:String="",text:String=""){val uris=ArrayList(files.map{fileUri(it)});val i=Intent(if(uris.size==1)Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(mime).putExtra(Intent.EXTRA_SUBJECT,subject).putExtra(Intent.EXTRA_TEXT,text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);if(uris.size==1)i.putExtra(Intent.EXTRA_STREAM,uris[0])else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);if(uris.isNotEmpty()){val clip=ClipData.newRawUri("MESA",uris[0]);uris.drop(1).forEach{clip.addItem(ClipData.Item(it))};i.clipData=clip};startActivity(Intent.createChooser(i,"Condividi / invia email"))}
    private fun capture(j:JSONObject,x:JSONObject){pendingJob=j.optString("id");pendingElement=x.optString("id");if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED)permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))else launchCamera()}
    private fun launchCamera(){guard{val dir=File(cacheDir,"camera").apply{mkdirs()};val f=File(dir,Store.id()+".jpg");photoFile=f.path;camera.launch(fileUri(f))}}
    private fun locatePhoto(){capturedAt=FieldServices.date();capturedFix=null;val allowed=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;if(!allowed){photoConsent(null);return};val lm=getSystemService(LOCATION_SERVICE) as LocationManager;locationManager=lm;busy=true;busyLabel="Ricerca GPS dopo lo scatto…";val listener=object:LocationListener{override fun onLocationChanged(l:Location){if(!l.hasAccuracy()||SystemClock.elapsedRealtimeNanos()-l.elapsedRealtimeNanos>15_000_000_000L)return;if(capturedFix==null||l.accuracy<capturedFix!!.accuracy)capturedFix=Location(l);if(l.accuracy<=25f)finishLocation()};override fun onStatusChanged(p:String?,s:Int,b:Bundle?){};override fun onProviderEnabled(p:String){};override fun onProviderDisabled(p:String){}};locationListener=listener;var active=false
        for(p in listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)){try{if(lm.isProviderEnabled(p)){lm.requestLocationUpdates(p,1000L,0f,listener,Looper.getMainLooper());active=true}}catch(_:Exception){}}
        if(!active){finishLocation();return};locationTimeout=Runnable{finishLocation()};handler.postDelayed(locationTimeout!!,20000)
    }
    private fun stopLocation(){locationTimeout?.let{handler.removeCallbacks(it)};locationTimeout=null;locationListener?.let{try{locationManager?.removeUpdates(it)}catch(_:Exception){}};locationListener=null}
    private fun finishLocation(){stopLocation();busy=false;val fix=capturedFix?.takeIf{SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos<=15_000_000_000L};if(fix!=null&&fix.accuracy<=25f)photoConsent(fix)else prompt=Prompt("Posizione GPS",if(fix==null)"GPS non disponibile. Salvare senza coordinate?" else "Precisione stimata ±${fix.accuracy.toInt()} m. Usare questa posizione?",if(fix==null)"Salva" else "Usa posizione",if(fix==null)"Annulla foto" else "Senza GPS",{photoConsent(fix)},{if(fix==null){File(photoFile).delete();photoFile=""}else photoConsent(null)})}
    private fun photoConsent(fix:Location?){val input=File(photoFile);val j=pendingJob;val e=pendingElement;val label=jobs().find{it.optString("id")==j}?.let{elements(it).find{x->x.optString("id")==e}}?.let{ name(it)}?:"Elemento";val date=capturedAt
        askPhoto{include->work("Salvataggio foto GPS"){val out=File(cacheDir,"camera/"+Store.id()+"-stamp.jpg");try{FieldServices.stamp(input,out,label,date,fix);val f=store.addDocument(out.inputStream());val d=Store.obj("id",Store.id(),"file",f,"name",label+" · "+date,"mime","image/jpeg","job",j,"element",e,"kind","Foto GPS","gpsPhoto",true,"capturedAt",date,"backup",include);if(fix!=null){d.put("lat",fix.latitude);d.put("lon",fix.longitude);d.put("accuracy",fix.accuracy.toDouble());d.put("fixTime",fix.time)};store.data.arr("documents").put(d);store.save()}finally{out.delete();input.delete();photoFile=""}}}
    }
    private fun map(d:JSONObject){require(d.has("lat")&&d.has("lon")){"Posizione mancante"};val pos=String.format(Locale.US,"%.6f,%.6f",d.optDouble("lat"),d.optDouble("lon"));startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("geo:$pos?q="+Uri.encode(pos+" ("+d.optString("name")+")"))))}
    private fun onboarding(){prompt=Prompt("Benvenuto in MESA","Accedi con Google per backup e ripristino cloud. Puoi usare gli strumenti locali senza account.","Accedi Google","Continua offline",{signIn()},{prefs.edit().putBoolean("onboardingSeen",true).apply()})}
    private fun signIn(){val client=getString(R.string.google_client_id).trim();if(client.isEmpty()){message="Configura MESA_GOOGLE_CLIENT_ID e SHA-1 in Google Cloud.";return};scope.launch{try{val req=GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(client).build()).build();val r=CredentialManager.create(this@ComposeActivity).getCredential(this@ComposeActivity,req);val google=GoogleIdTokenCredential.createFrom(r.credential.data);profile=google.id;prefs.edit().putString("profile",profile).putBoolean("googleConnected",true).putBoolean("onboardingSeen",true).apply()}catch(e:Exception){message=e.message?:"Accesso non riuscito"}}}
    private fun cloud(pull:Boolean){if(profile.isEmpty()){onboarding();return};pullDrive=pull;guard{val req=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).setAccount(Account(profile,"com.google")).build();Identity.getAuthorizationClient(this).authorize(req).addOnSuccessListener(this){r->guard{if(r.hasResolution()){val p=requireNotNull(r.pendingIntent);driveAuth.launch(androidx.activity.result.IntentSenderRequest.Builder(p.intentSender).build())}else driveAuthorized(r)}}.addOnFailureListener(this){message=it.message?:"Autorizzazione Drive fallita"}}}
    private fun driveAuthorized(r:AuthorizationResult){val token=requireNotNull(r.accessToken){"Token Drive non disponibile"};val pull=pullDrive;work(if(pull)"Ripristino Drive" else "Backup Drive",{val d=DriveArchive(this,store);if(pull)d.restore(token)else d.upload(token)},{prefs.edit().putString("driveLast",FieldServices.date()).apply();if(pull)go("Home")})}
    private fun askRestore(run:()->Unit){confirm("Sostituire archivio locale?","Il ripristino sostituisce tutti i dati e gli allegati. Le foto escluse non saranno ripristinate.",run)}
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable private fun App(){
        val colors=if(dark)darkColorScheme(primary=Color(0xff77c7ef),onPrimary=Color(0xff071823),primaryContainer=Color(accent),onPrimaryContainer=Color.White,background=Color(0xff0c1521),surface=Color(0xff172332),surfaceVariant=Color(0xff213449))else lightColorScheme(primary=Color(accent),onPrimary=Color.White,background=Color(0xfff0f3f6),surface=Color.White,surfaceVariant=Color(0xffe6f1f8))
        MaterialTheme(colorScheme=colors){
            val drawer=rememberDrawerState(DrawerValue.Closed);val cs=rememberCoroutineScope()
            val nav=listOf("Home","Colorazioni","Cantieri","Sessioni","Sinottici","GPS Map Camera","Backup e account","Aspetto")
            ModalNavigationDrawer(drawerState=drawer,drawerContent={ModalDrawerSheet{Column(Modifier.fillMaxWidth().background(Color(accent)).padding(24.dp)){Text("MESA",color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold);Text("Field Assistant",color=Color.White);Text(profile.ifBlank{"Offline"},color=Color.White,fontSize=12.sp)};nav.forEach{n->NavigationDrawerItem(label={Text(n)},selected=page==n,onClick={go(n);cs.launch{drawer.close()}},modifier=Modifier.padding(horizontal=12.dp))}}}){
                Scaffold(topBar={TopAppBar(title={Text(if(page=="Home")"MESA Field Assistant" else page)},navigationIcon={IconButton(onClick={cs.launch{drawer.open()}}){Text("☰",fontSize=24.sp)}},actions={TextButton(onClick={go("Backup e account")}){Text(if(profile.isEmpty())"Offline" else "Google")}})},containerColor=colors.background){padding->
                    val version=revision
                    key(page){LazyColumn(Modifier.fillMaxSize().padding(padding),contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        item{key(version){when(page){"Colorazioni"->ColorsPage();"Cantieri"->JobsPage();"Cantiere"->JobPage();"Elemento"->ElementPage();"Sessioni"->SessionsPage();"Sessione"->SessionPage();"Sinottici"->Diagrams();"Editor sinottico"->Editor();"Mappatura"->MapPage();"Rapporto tecnico"->ReportPage();"GPS Map Camera"->CameraPage();"Backup e account"->BackupPage();"Aspetto"->Appearance();else->Home()}}}
                    }}
                }
            }
            form?.let{f->key(f){FormDialog(f)}}
            prompt?.let{p->AlertDialog(onDismissRequest={},title={Text(p.title)},text={Text(p.text)},confirmButton={TextButton(onClick={prompt=null;guard(p.action)}){Text(p.yes)}},dismissButton={TextButton(onClick={prompt=null;p.negative?.let{guard(it)}}){Text(p.no)}})}
            if(busy)AlertDialog(onDismissRequest={},title={Text(busyLabel)},text={LinearProgressIndicator(Modifier.fillMaxWidth())},confirmButton={})
            if(message.isNotEmpty())AlertDialog(onDismissRequest={message=""},text={Text(message)},confirmButton={TextButton(onClick={message=""}){Text("OK")}})
        }
    }
    @Composable private fun FormDialog(f:Form){val values=remember(f){mutableStateMapOf<String,String>().apply{f.fields.forEach{put(it.key,it.value)}}};var error by remember{mutableStateOf("")}
        AlertDialog(onDismissRequest={form=null},title={Text(f.title)},text={Column(Modifier.heightIn(max=550.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){f.fields.forEach{x->if(x.options.isEmpty()){OutlinedTextField(values[x.key].orEmpty(),{values[x.key]=it},label={Text(x.label)},singleLine=!x.multi,modifier=Modifier.fillMaxWidth())}else{var open by remember{mutableStateOf(false)};Text(x.label,style=MaterialTheme.typography.labelMedium);Box{OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text(values[x.key].orEmpty()+" ▾")};DropdownMenu(expanded=open,onDismissRequest={open=false}){x.options.forEach{o->DropdownMenuItem(text={Text(o)},onClick={values[x.key]=o;open=false})}}}}};if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)}},confirmButton={TextButton(onClick={try{f.save(values.mapValues{it.value.trim()});if(form===f)form=null}catch(e:Exception){error=e.message?:"Dati non validi"}}){Text("Salva")}},dismissButton={TextButton(onClick={form=null}){Text("Annulla")}})
    }
    @Composable private fun Panel(title:String,content:@Composable ColumnScope.()->Unit){Card(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){if(title.isNotEmpty())Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold);content()}}}
    @Composable private fun Btn(label:String,primary:Boolean=false,onClick:()->Unit){if(primary)Button(onClick={guard(onClick)},modifier=Modifier.fillMaxWidth()){Text(label)}else OutlinedButton(onClick={guard(onClick)},modifier=Modifier.fillMaxWidth()){Text(label)}}
    @Composable private fun Note(s:String){Text(s,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    @Composable private fun Home(){Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel("Assistente di campo"){Note("Cantieri ${jobs().size} · Sessioni ${sessions().size} · Giunzioni ${sessions().sumOf{completed(it)}}");Btn("+ Cantiere",true){newJob()};Btn("+ Sessione",true){newSession()}}
        for((n,t) in listOf("Colorazioni" to "Fibre, tubetti e tacche","Cantieri" to "Lavorazioni, foto e documenti","Sinottici" to "Editor di rete","GPS Map Camera" to "Foto geolocalizzate","Backup e account" to "Drive e archivi"))Panel(n){Note(t);Btn("Apri"){go(n)}}}}
    @Composable private fun ColorsPage(){var total by remember{mutableStateOf("192")};var tubes by remember{mutableStateOf("8")};var per by remember{mutableIntStateOf(24)};var number by remember{mutableStateOf("1")};var tube by remember{mutableStateOf("1")};var pos by remember{mutableStateOf("1")}
        Panel("FiberCop"){Note(FiberRules.PROFILE+" · verifica sul cavo reale");OutlinedTextField(total,{total=it},label={Text("Fibre totali")});OutlinedTextField(tubes,{tubes=it},label={Text("Tubetti")});Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(12,24,36).forEach{n->FilterChip(selected=per==n,onClick={per=n},label={Text("$n")})}};Btn("Ricalcola tubetti"){require(total.toInt()%per==0){"Totale non divisibile"};tubes=(total.toInt()/per).toString()};OutlinedTextField(number,{number=it},label={Text("Numero fibra")});val r=runCatching{FiberRules.at(FiberRules.Cable("N",total.toInt(),tubes.toInt(),per),number.toInt())};r.getOrNull()?.let{Swatch(it);Text(it.description())}?:Note(r.exceptionOrNull()?.message.orEmpty());HorizontalDivider();OutlinedTextField(tube,{tube=it},label={Text("Tubetto")});OutlinedTextField(pos,{pos=it},label={Text("Posizione nel tubetto")});Btn("Trova numero FO"){number=FiberRules.number(FiberRules.Cable("N",total.toInt(),tubes.toInt(),per),tube.toInt(),pos.toInt()).toString()};HorizontalDivider();Text("Sequenza 1–$per");for(i in 1..per){val f=FiberRules.at(FiberRules.Cable("T",per,1,per),i);Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.width(90.dp)){Swatch(f)};Spacer(Modifier.width(10.dp));Text("$i · "+f.name)}}}
    }
    @Composable private fun Swatch(f:FiberRules.Fiber){Canvas(Modifier.fillMaxWidth().height(20.dp).border(1.5.dp,Color(0xff8a9cac),RoundedCornerShape(6.dp)).padding(3.dp)){drawRoundRect(Color(f.color),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4f));if(f.transparent)for(i in 1..6){val x=size.width*i/7;drawLine(Color(0xffc7d4da),Offset(x,0f),Offset(x,size.height),2f)};if(f.marks>0)for(i in 1..3){val x=size.width*i/4;drawLine(Color.Black,Offset(x,0f),Offset(x,size.height),3f);if(f.marks==2)drawLine(Color.Black,Offset(x+5,0f),Offset(x+5,size.height),3f)}}}
    @Composable private fun JobsPage(){Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Btn("+ Cantiere",true){newJob()};jobs().forEach{j->Panel(j.optString("name")){Note(j.optString("city")+" · "+j.optString("status"));Btn("Apri"){openJob(j)}}}}}
    @Composable private fun JobPage(){val j=job();if(j==null){Note("Cantiere non disponibile");return};Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel(j.optString("name")){Note(j.optString("city")+" · "+j.optString("status")+"\n"+j.optString("notes"));Btn("Editor sinottico",true){openEditor(j)};Btn("+ Elemento",true){editElement(j)};Btn("+ Sessione"){newSession(jobId)};Btn("Note tecniche · PDF · email"){reportText=FieldServices.report(j,sessions());go("Rapporto tecnico")};Btn("Mappatura"){go("Mappatura")};Btn("+ Sinottico"){importPick(jobId,kind="Sinottico")};Btn("+ Mappatura"){importPick(jobId,kind="Mappatura")};Btn("+ File"){importPick(jobId)};Btn(if(j.optString("status")=="Chiuso")"Riapri" else "Chiudi cantiere"){confirm("Cambia stato","Le lavorazioni restano archiviate."){mutate{j.put("status",if(j.optString("status")=="Chiuso")"Aperto" else "Chiuso")}}}}
        elements(j).forEach{x->Panel(name(x)){Note(x.optString("workStatus")+" · "+x.optInt("joints")+" giunzioni");Btn("Apri scheda"){openElement(j,x)};Btn("Modifica"){editElement(j,x)}}};sessions().filter{it.optString("job")==jobId}.forEach{s->Panel(s.optString("title")){Note("${completed(s)}/${s.arr("pairs").length()}");Btn("Sessione"){openSession(s)}}};documents().filter{it.optString("job")==jobId}.forEach{DocumentCard(it)}}}
    @Composable private fun ElementPage(){val j=job();val x=element(j);if(j==null||x==null){Note("Elemento non disponibile");return};Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel(name(x)){Note(x.optString("installation")+"\n"+x.optString("work"));Btn("GPS Map Camera · scatta",true){capture(j,x)};Btn("+ Foto / file"){importPick(jobId,elementId)};Btn("+ Sessione"){newSession(jobId,elementId)};Btn("Modifica"){editElement(j,x)};Btn("Cantiere"){go("Cantiere")}}
        sessions().filter{it.optString("job")==jobId&&it.optString("element")==elementId}.forEach{s->Panel(s.optString("title")){Btn("Apri sessione"){openSession(s)}}};documents().filter{it.optString("job")==jobId&&it.optString("element")==elementId}.forEach{DocumentCard(it)}}}
    @Composable private fun SessionsPage(){Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Btn("+ Sessione",true){newSession()};sessions().forEach{s->Panel(s.optString("title")){Note("${completed(s)}/${s.arr("pairs").length()} giunzioni");Btn("Apri"){openSession(s)}}}}}
    @Composable private fun SessionPage(){val s=session();if(s==null){Note("Sessione non disponibile");return};val src=s.getJSONObject("source");val pairs=s.arr("pairs").items();val targets=s.arr("targets").items();Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel(s.optString("title")){Note("IN · "+src.optString("name")+" · "+src.optInt("total")+" FO · "+src.optString("quartine")+" · "+src.optString("endpoint"));Text("${completed(s)}/${pairs.size} eseguite");Btn("Modifica cavo IN"){editCable(s,src)};Btn("Collega a elemento"){linkSession(s)};Btn("+ Cavo OUT",true){addTarget(s)};Btn("Condividi riepilogo"){val content=buildString{appendLine(s.optString("title"));pairs.forEach{p->val t=targets.find{it.optString("id")==p.optString("target")}?:return@forEach;appendLine(FiberRules.at(Store.readCable(src),p.optInt("a")).description()+" → "+t.optString("name")+" "+FiberRules.at(Store.readCable(t),p.optInt("b")).description())}};startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,content),"Condividi"))};Btn("Elimina sessione"){confirm("Eliminare sessione?","Le associazioni verranno rimosse."){mutate{val a=store.data.arr("sessions");a.items().indexOf(s).takeIf{it>=0}?.let{a.remove(it)}};go("Sessioni")}}}
        targets.forEach{t->Panel("OUT · "+t.optString("name")){Note(t.optInt("total").toString()+" FO · "+t.optString("quartine")+" · "+t.optString("endpoint"));Btn("Associa fibre",true){addPairs(s,t)};Btn("Modifica cavo"){editCable(s,t)}}}
        val maxPage=((pairs.size-1).coerceAtLeast(0))/24;val current=pairPage.coerceIn(0,maxPage);Panel("Giunzioni · pagina ${current+1}/${maxPage+1}"){Row{TextButton(onClick={pairPage=(current-1).coerceAtLeast(0)}){Text("‹ Precedente")};TextButton(onClick={pairPage=(current+1).coerceAtMost(maxPage)}){Text("Successiva ›")}}
            pairs.drop(current*24).take(24).forEachIndexed{i,p->val t=targets.find{it.optString("id")==p.optString("target")};if(t!=null){val a=FiberRules.at(Store.readCable(src),p.optInt("a"));val b=FiberRules.at(Store.readCable(t),p.optInt("b"));Text(FiberRules.tray(current*24+i+1),fontWeight=FontWeight.SemiBold);Swatch(a);Note("IN "+a.description());Swatch(b);Note("OUT "+t.optString("name")+" · "+b.description());Row(verticalAlignment=Alignment.CenterVertically){Checkbox(p.optBoolean("done"),{v->guard{mutate{p.put("done",v)}}});Text("Eseguita");TextButton(onClick={confirm("Rimuovere giunzione?",""){mutate{val ar=s.arr("pairs");ar.items().indexOf(p).takeIf{it>=0}?.let{ar.remove(it)}}}}){Text("Elimina")}};HorizontalDivider()}}}
    }}
    @Composable private fun Diagrams(){Column(verticalArrangement=Arrangement.spacedBy(12.dp)){jobs().forEach{j->Panel(j.optString("name")){Note("${elements(j).size} elementi · ${j.optJSONArray("edges")?.length()?:0} cavi");Btn("Editor",true){openEditor(j)}}};Btn("Importa sinottico"){importPick("",kind="Sinottico")};documents().filter{it.optString("kind")=="Sinottico"}.forEach{DocumentCard(it)}}}
    @Composable private fun Editor(){val j=job();if(j==null){Note("Cantiere non disponibile");return};var search by remember{mutableStateOf("")};Panel(j.optString("name")){Note(if(connectFrom.isNotEmpty())"Tocca la destinazione del cavo" else "Trascina elementi, pizzica per zoom e tocca per selezionare.");Btn("+ Elemento",true){editElement(j)};Row{TextButton(onClick={guard{if(connectFrom.isNotEmpty())connectFrom="" else{require(selectedNode.isNotEmpty()){"Seleziona un nodo"};connectFrom=selectedNode}}}){Text(if(connectFrom.isEmpty())"Collega" else "Annulla")};TextButton(onClick={graph?.fit()}){Text("Adatta")};TextButton(onClick={graph?.zoomBy(1.3f)}){Text("+")};TextButton(onClick={graph?.zoomBy(.77f)}){Text("−")}}
        AndroidView(factory={ctx->NetworkCanvas(ctx,j,dark,{n,e->guard{if(connectFrom.isNotEmpty()&&n.isNotEmpty()&&n!=connectFrom){val from=connectFrom;connectFrom="";edgeForm(j,from,n)};selectedNode=n;selectedEdge=e}},{n,x,y->guard{val item=elements(j).find{it.optString("id")==n}?:return@guard;mutate{item.put("diagramX",x.toDouble());item.put("diagramY",y.toDouble())};selectedNode=n;selectedEdge=""}}).also{graph=it}},update={it.update(j,dark,selectedNode,selectedEdge);graph=it},modifier=Modifier.fillMaxWidth().height(410.dp))
        OutlinedTextField(search,{search=it},label={Text("Cerca quartina / elemento")},modifier=Modifier.fillMaxWidth());Btn("Cerca"){val x=elements(j).find{name(it).contains(search,true)||it.optString("branch").contains(search,true)}?:throw IllegalArgumentException("Elemento non trovato");selectedNode=x.optString("id");graph?.focus(selectedNode)}
        val node=elements(j).find{it.optString("id")==selectedNode};val edge=j.optJSONArray("edges")?.items()?.find{it.optString("id")==selectedEdge}
        if(node!=null){Note(name(node));Btn("Scheda"){openElement(j,node)};Btn("Modifica"){editElement(j,node)}};if(edge!=null){Note(edge.optString("name")+" · "+edge.optInt("fo")+" FO");Btn("Modifica cavo"){edgeForm(j,edge.optString("from"),edge.optString("to"),edge)};Btn("Elimina cavo"){confirm("Eliminare cavo?",edge.optString("name")){mutate{val a=j.arr("edges");a.items().indexOf(edge).takeIf{it>=0}?.let{a.remove(it)}};selectedEdge=""}}};Btn("PDF sinottico",true){val g=requireNotNull(graph);share(listOf(g.pdf()),"application/pdf")};Btn("Cantiere"){go("Cantiere")}}
    }
    @Composable private fun DocumentCard(d:JSONObject){Panel(d.optString("name")){Note(d.optString("kind","Documento")+(if(d.has("lat"))String.format(Locale.US," · GPS %.6f, %.6f ±%.0f m",d.optDouble("lat"),d.optDouble("lon"),d.optDouble("accuracy"))else ""));Btn("Apri"){openFile(d)};if(d.has("lat"))Btn("Mappa"){map(d)};if(d.optString("mime").startsWith("image/"))Row(verticalAlignment=Alignment.CenterVertically){Checkbox(d.optBoolean("backup"),{v->guard{mutate{d.put("backup",v)}}});Text("Includi nel backup")};Btn("Condividi"){share(listOf(store.file(d)),d.optString("mime"))};Btn("Elimina allegato"){confirm("Eliminare allegato?",d.optString("name")){val f=store.file(d);mutate{val a=store.data.arr("documents");a.items().indexOf(d).takeIf{it>=0}?.let{a.remove(it)}};f.delete()}}}}
    @Composable private fun CameraPage(){Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel("GPS Map Camera"){Note("Scegli un elemento del cantiere per scattare e associare una foto.");Btn("Scegli elemento",true){val list=jobs().flatMap{j->elements(j).map{x->Triple(j,x,j.optString("name")+" · "+name(x)+" ["+x.optString("id").take(6)+"]")}};require(list.isNotEmpty()){"Crea prima un elemento"};showForm("Elemento",listOf(Field("pick","Elemento",list.first().third,list.map{it.third}))){v->val t=list.first{it.third==v["pick"]};if(t.second.optString("id").isEmpty())mutate{t.second.put("id",Store.id())};capture(t.first,t.second)}}};documents().filter{it.optBoolean("gpsPhoto")}.forEach{DocumentCard(it)}}}
    @Composable private fun MapPage(){val points=documents().filter{it.optString("job")==jobId&&it.has("lat")&&it.has("lon")};Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel("Mappatura"){Note("Schema relativo delle coordinate GPS; non cartografia stradale.");if(points.isNotEmpty()){Canvas(Modifier.fillMaxWidth().height(230.dp).background(MaterialTheme.colorScheme.surfaceVariant)){val minX=points.minOf{it.optDouble("lon")};val maxX=points.maxOf{it.optDouble("lon")};val minY=points.minOf{it.optDouble("lat")};val maxY=points.maxOf{it.optDouble("lat")};for(d in points){val x=20f+((d.optDouble("lon")-minX)/maxOf(.00001,maxX-minX)).toFloat()*(size.width-40);val y=size.height-20f-((d.optDouble("lat")-minY)/maxOf(.00001,maxY-minY)).toFloat()*(size.height-40);drawCircle(Color(0xff65c9f8),8f,Offset(x,y))}}}else Note("Nessuna foto GPS.");points.forEach{d->Btn(d.optString("name")){map(d)}};Btn("+ Allega mappatura"){importPick(jobId,kind="Mappatura")};Btn("Cantiere"){go("Cantiere")}}}}
    @Composable private fun ReportPage(){val j=job();if(j==null)return;var attach by remember{mutableStateOf(false)};Panel("Rapporto tecnico"){OutlinedTextField(reportText,{reportText=it},modifier=Modifier.fillMaxWidth().heightIn(min=240.dp),minLines=10);Row(verticalAlignment=Alignment.CenterVertically){Checkbox(attach,{attach=it});Text("Allega anche documenti e foto")};Btn("Copia testo"){(getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(ClipData.newPlainText("Rapporto MESA",reportText))};Btn("Genera PDF",true){share(listOf(FieldServices.pdf(this@ComposeActivity,j.optString("name"),reportText)),"application/pdf")};Btn("Email con PDF"){val f=FieldServices.pdf(this@ComposeActivity,j.optString("name"),reportText);val all=listOf(f)+if(attach)documents().filter{it.optString("job")==jobId}.map{store.file(it)}.filter{it.isFile}else emptyList();share(all,if(all.size>1)"*/*" else "application/pdf","Rapporto "+j.optString("name"),reportText)};Btn("Cantiere"){go("Cantiere")}}}
    @Composable private fun BackupPage(){Column(verticalArrangement=Arrangement.spacedBy(12.dp)){Panel("Account Google"){Note(profile.ifBlank{"Modalità offline · cloud bloccato"});Btn("Accedi con Google",true){signIn()};if(profile.isNotEmpty())Btn("Disconnetti"){profile="";prefs.edit().remove("profile").remove("googleConnected").apply()}};Panel("Backup e ripristino"){Note("Foto incluse solo se autorizzate. Snapshot manuali, non cifrati.");Btn("Sincronizza Google Drive",true){cloud(false)};Note("Ultima operazione Drive: "+prefs.getString("driveLast","mai"));Btn("Ripristina da Drive"){askRestore{cloud(true)}};Btn("Esporta ZIP"){exportZip.launch("MESA-backup.zip")};Btn("Importa ZIP"){restoreZip.launch(arrayOf("application/zip","application/octet-stream"))}}}}
    @Composable private fun Appearance(){Panel("Aspetto"){Row(verticalAlignment=Alignment.CenterVertically){Text("Tema scuro",Modifier.weight(1f));Switch(dark,{dark=it;prefs.edit().putBoolean("dark",it).apply()})};listOf("Oceano" to 0xff237ea8.toInt(),"Indaco" to 0xff4458b6.toInt(),"Petrolio" to 0xff167765.toInt(),"Viola" to 0xff7650ae.toInt(),"Arancio" to 0xffa84f20.toInt()).forEach{(n,c)->TextButton(onClick={accent=c;prefs.edit().putInt("accent",c).apply()}){Box(Modifier.size(24.dp).background(Color(c),RoundedCornerShape(6.dp)));Spacer(Modifier.width(8.dp));Text(if(c==accent)"✓ $n" else n)}}}}
}
