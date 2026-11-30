package it.mesa.fieldassistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

class ComposeActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("MainActivity", MODE_PRIVATE) }
    private var dark by mutableStateOf(true)
    private var accent by mutableStateOf(0xff237ea8.toInt())
    private var account by mutableStateOf("")
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if(prefs.getBoolean("dark",true)) R.style.AppThemeDark else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        refresh()
        setContent {
            var splash by remember { mutableStateOf(savedInstanceState==null) }
            if(splash) {
                AndroidView(factory={ context -> FusionSplash(context,dark,accent) },modifier=Modifier.fillMaxSize())
                LaunchedEffect(Unit){
                    delay(1550)
                    splash=false
                    if(!prefs.getBoolean("onboardingSeen",false)) startActivity(Intent(this@ComposeActivity,MainActivity::class.java).putExtra("mesaPage","Backup e account").putExtra("mesaOnboard",true))
                }
            } else MesaApp(dark,accent,account,::open, { d,c -> prefs.edit().putBoolean("dark",d).putInt("accent",c).apply(); refresh() })
        }
    }
    override fun onResume(){super.onResume();refresh()}
    private fun refresh(){dark=prefs.getBoolean("dark",true);accent=prefs.getInt("accent",0xff237ea8.toInt());account=if(prefs.getBoolean("googleConnected",false))prefs.getString("profile","") ?: "" else ""}
    private fun open(page:String){startActivity(Intent(this,MainActivity::class.java).putExtra("mesaPage",page))}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MesaApp(dark:Boolean, accent:Int, account:String, open:(String)->Unit, appearance:(Boolean,Int)->Unit) {
    val primary=Color(accent)
    val scheme=if(dark) darkColorScheme(primary=Color(0xff77c7ef),onPrimary=Color(0xff071823),background=Color(0xff0c1521),surface=Color(0xff172332),surfaceVariant=Color(0xff213449),primaryContainer=primary,onPrimaryContainer=Color.White) else lightColorScheme(primary=primary,onPrimary=Color.White,background=Color(0xfff0f3f6),surface=Color.White,surfaceVariant=Color(0xffe6f1f8))
    MaterialTheme(colorScheme=scheme) {
        val drawer=rememberDrawerState(DrawerValue.Closed)
        val scope=rememberCoroutineScope()
        var page by remember { mutableStateOf("Home") }
        val sections=listOf("Home","Colorazioni","Sessioni","Cantieri","Sinottici","GPS Map Camera","Backup e account","Aspetto")
        fun navigate(s:String){scope.launch { drawer.close() };if(s in listOf("Home","Colorazioni","Aspetto"))page=s else open(s)}
        ModalNavigationDrawer(drawerState=drawer,drawerContent={
            ModalDrawerSheet {
                Column(Modifier.fillMaxWidth().background(primary).padding(24.dp)) {
                    Text("MESA",color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold)
                    Text("Field Assistant",color=Color.White)
                    Spacer(Modifier.height(12.dp)); Text(if(account.isEmpty())"Modalità offline" else account,color=Color.White,fontSize=12.sp)
                }
                Spacer(Modifier.height(12.dp))
                sections.forEach { s -> NavigationDrawerItem(label={Text(s)},selected=page==s,onClick={navigate(s)},modifier=Modifier.padding(horizontal=12.dp)) }
            }
        }) {
            Scaffold(topBar={TopAppBar(title={Text(if(page=="Home")"MESA Field Assistant" else page)},navigationIcon={IconButton(onClick={scope.launch{drawer.open()}}){Text("☰",fontSize=24.sp)}},actions={TextButton(onClick={open("Backup e account")}){Text(if(account.isEmpty())"Offline" else "Google")}})},containerColor=scheme.background){padding->
                LazyColumn(Modifier.fillMaxSize().padding(padding),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    when(page){
                        "Home" -> {
                            item { ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(20.dp)){Text("Assistente di campo",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold);Text("Giunzioni, cantieri e sinottici · offline");Spacer(Modifier.height(12.dp));Button(onClick={open("Sessioni")},modifier=Modifier.fillMaxWidth()){Text("Sessioni di giunzione")}}} }
                            items(listOf("Colorazioni" to "Numero fibra, tubetto e tacche","Cantieri" to "Lavorazioni, foto e documenti","Sinottici" to "Editor di rete e PDF","GPS Map Camera" to "Foto associate agli elementi","Backup e account" to "Google Drive e archivi","Aspetto" to "Tema e colore")){ (title,subtitle)-> Card(onClick={navigate(title)},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(18.dp)){Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold);Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=scheme.onSurfaceVariant)}} }
                        }
                        "Colorazioni" -> item { FiberCalculator() }
                        "Aspetto" -> item {
                            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                                Text("Tema",style=MaterialTheme.typography.titleLarge)
                                Row(verticalAlignment=Alignment.CenterVertically){Text("Scuro",Modifier.weight(1f));Switch(checked=dark,onCheckedChange={appearance(it,accent)})}
                                Text("Colore principale")
                                listOf("Blu oceano" to 0xff237ea8.toInt(),"Indaco" to 0xff4458b6.toInt(),"Petrolio" to 0xff167765.toInt(),"Viola" to 0xff7650ae.toInt(),"Arancio" to 0xffa84f20.toInt()).forEach{(n,c)->TextButton(onClick={appearance(dark,c)}){Box(Modifier.size(24.dp).background(Color(c),RoundedCornerShape(8.dp)));Spacer(Modifier.width(10.dp));Text(if(c==accent)"✓ "+n else n)}}
                            }}
                        }
                    }
                }
            }
        }
    }
}
@Composable private fun FiberCalculator(){
    var total by remember { mutableStateOf("192") };var tubes by remember{mutableStateOf("8")};var per by remember{mutableStateOf(24)};var number by remember{mutableStateOf("1")}
    val result=remember(total,tubes,per,number){runCatching{FiberRules.at(FiberRules.Cable("N",total.toInt(),tubes.toInt(),per),number.toInt())}}
    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("FiberCop",style=MaterialTheme.typography.headlineSmall);Text("Profilo CREATION · verifica il cavo reale")
        OutlinedTextField(total,{total=it},label={Text("Fibre totali")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(tubes,{tubes=it},label={Text("Tubetti")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(12,24,36).forEach { n -> FilterChip(selected=per==n,onClick={per=n},label={Text(n.toString())}) }}
        OutlinedTextField(number,{number=it},label={Text("Numero fibra")},singleLine=true,modifier=Modifier.fillMaxWidth())
        result.onSuccess{f->Text(f.description(),fontWeight=FontWeight.Bold);FiberSwatch(f)}.onFailure{Text(it.message?:"Dati non validi",color=MaterialTheme.colorScheme.error)}
        HorizontalDivider();Text("Sequenza nel tubetto",fontWeight=FontWeight.Bold)
        val cable=FiberRules.Cable("T",per,1,per)
        for(i in 1..per){val f=FiberRules.at(cable,i);Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.width(80.dp)){FiberSwatch(f)};Spacer(Modifier.width(8.dp));Text("$i · "+f.name)}}
    }}
}
@Composable private fun FiberSwatch(f:FiberRules.Fiber){
    Canvas(Modifier.fillMaxWidth().height(20.dp).border(1.dp,Color(0xff8a9cac),RoundedCornerShape(6.dp)).padding(3.dp)){
        drawRoundRect(Color(f.color),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4f))
        if(f.transparent){for(i in 1..6){val x=size.width*i/7;drawLine(Color(0xffc7d4da),Offset(x,0f),Offset(x,size.height),strokeWidth=2f)}}
        for(i in 1..3){if(f.marks>0){val x=size.width*i/4;drawLine(Color.Black,Offset(x,0f),Offset(x,size.height),strokeWidth=3f);if(f.marks==2)drawLine(Color.Black,Offset(x+5,0f),Offset(x+5,size.height),strokeWidth=3f)}}
    }
}
