package dev.lydia.autochart

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private val mint=Color(0xFF78EACA)
private val base=Color(0xFF0B121C)
private val slate=Color(0xFF162230)
private val dim=Color(0xFFAABFCD)
private val amber=Color(0xFFFFCA78)
private val lanes=listOf(mint,Color(0xFFFF8183),amber,Color(0xFF78AAFF),Color(0xFFFF965B))
private fun clock(ms:Int)="%d:%02d".format(Locale.ROOT,ms/60000,ms/1000%60)
private val shape=RoundedCornerShape(22.dp)

@Composable
private fun Label(value:String) {
    Text(value,color=mint,fontWeight=FontWeight.Bold,letterSpacing=1.6.sp,fontSize=12.sp)
}

@Composable
private fun Panel(body:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().background(slate,shape).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp),content=body)
}

@Composable
private fun Transport(a:MainActivity,track:Track) {
    LaunchedEffect(a.playing) { while(a.playing) { delay(50);a.tick() } }
    val result=a.result
    val pos=a.position
    if(result!=null) {
        Text("${result.preview} guitar   ·   ${result.notes.size} notes",color=dim)
        Canvas(Modifier.fillMaxWidth().height(140.dp).background(base,RoundedCornerShape(12.dp))) {
            val gap=size.height/6
            lanes.forEachIndexed { i,col ->
                val y=gap*(i+1)
                drawLine(col.copy(alpha=.25f),Offset(0f,y),Offset(size.width,y),2f)
            }
            val head=size.width*.18f
            drawLine(Color.White,Offset(head,0f),Offset(head,size.height),3f)
            for((ms,lane) in result.notes) {
                val x=head+(ms-pos)*size.width/4800
                if(x !in 0f..size.width) continue
                if(lane==7) drawLine(Color.White,Offset(x,gap),Offset(x,5*gap),5f)
                else drawCircle(lanes[lane],gap*.29f,Offset(x,gap*(lane+1)))
            }
        }
    }
    Slider(value=pos.toFloat().coerceIn(0f,track.length.toFloat()),onValueChange={a.seek(it.toInt())},
        valueRange=0f..track.length.toFloat(),enabled=!a.running)
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
        FilledTonalButton(a::toggle,enabled=!a.running,modifier=Modifier.height(48.dp)) {
            Text(if(a.playing) "Pause" else "Play")
        }
        Text(clock(pos)+"  /  "+clock(track.length),color=dim)
    }
}

@Composable
private fun Source(a:MainActivity) {
    Panel {
        Label("01    AUDIO")
        val track=a.track
        if(track==null) {
            Canvas(Modifier.fillMaxWidth().height(110.dp).background(base,shape)) {
                val w=size.width/57
                for(i in 1..56){
                    val h=size.height*(.09f+.68f*kotlin.math.abs(kotlin.math.sin(i*.34)*kotlin.math.cos(i*.81)).toFloat())
                    drawRoundRect(lanes[i*5/57],Offset(w*i-w*.25f,(size.height-h)/2),Size(w*.5f,h),CornerRadius(w*.3f))
                }
            }
            Text("Choose a song",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            Text("Open an MP3 from Files. Your audio stays on this device.",color=dim)
        } else {
            Text(track.title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            Text(track.artist,color=dim)
            Transport(a,track)
        }
        OutlinedButton(a::pick,enabled=!a.busy&&!a.running,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){
            Text(if(track==null) "Choose MP3" else "Change song")
        }
        a.result?.let {
            Button(a::export,enabled=!a.busy,modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)){ Text("Save song ZIP") }
            Text("${it.name}   ·   song.ini   ·   song.mp3",color=dim,fontSize=13.sp)
        }
    }
}

@Composable
private fun Option(title:String,sub:String,on:Boolean,enabled:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clickable(enabled=enabled){change(!on)}.heightIn(min=60.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(Modifier.weight(1f)){
            Text(title,fontWeight=FontWeight.SemiBold)
            Text(sub,fontSize=13.sp,color=dim,lineHeight=18.sp)
        }
        Switch(on,change,enabled=enabled)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Options(a:MainActivity) {
    val enabled=!a.busy&&!a.running
    Panel {
        Label("02    CHART SETUP")
        Text("Difficulty",fontWeight=FontWeight.SemiBold)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Easy","Medium","Hard","Expert","All").forEach { d ->
                val selected=d==a.level
                Surface(onClick={a.level=d},enabled=enabled,shape=RoundedCornerShape(14.dp),
                    color=if(selected)mint else base,contentColor=if(selected)base else Color.White){
                    Box(Modifier.heightIn(min=48.dp).padding(horizontal=14.dp),contentAlignment=Alignment.Center){
                        Text(d,fontSize=14.sp,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }
        Option("Full band instruments","Add bass and Pro Drums to guitar",a.band,enabled){a.band=it}
        Option("Vocals Small","One vocal take for all difficulties",a.vocals,enabled){a.vocals=it}
        Option("Try GPU","Experimental WebGPU with CPU fallback",a.auto,enabled){a.auto=it}
        HorizontalDivider(color=dim.copy(alpha=.2f))
        val jobs=(if(a.band)3 else 1)*(if(a.level=="All")4 else 1)+(if(a.vocals)1 else 0)
        val size=708+(if(a.band)661 else 0)+(if(a.vocals)1028 else 0)
        Text("$jobs "+(if(jobs==1)"pass" else "passes")+"   ·   ~${size} MB of models",color=amber)
        Text("First use downloads models over the internet. Keep the app open while charting.",color=dim,fontSize=14.sp)
        if(a.status.isNotBlank()) Text(a.status,color=if(a.running||a.result!=null)mint else amber,fontWeight=FontWeight.Bold)
        if(a.running){
            Text(listOf(a.detail,a.backend).filter{it.isNotBlank()}.joinToString("  ·  "))
            if(a.fraction<0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress={a.fraction.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
            OutlinedButton({a.resetEngine("Generation stopped")},Modifier.fillMaxWidth().height(52.dp)){Text("Cancel")}
        } else {
            Button(a::generate,enabled=enabled&&a.ready&&a.track!=null,modifier=Modifier.fillMaxWidth().height(56.dp)){
                Text(if(!a.ready)"Starting engine…" else if(a.result!=null)"Generate again" else "Generate chart",fontWeight=FontWeight.Bold)
            }
        }
    }
}

@Composable
fun Studio(a:MainActivity) {
    val view=LocalView.current
    DisposableEffect(a.running) {
        view.keepScreenOn=a.running
        onDispose { view.keepScreenOn=false }
    }
    BackHandler(a.running){a.resetEngine("Generation stopped")}
    val id=a.epoch
    key(id) {
        AndroidView(factory={ctx->
            engine(ctx,File(ctx.cacheDir,"input.mp3"),a.models,{a.onEvent(id,it)}){
                if(id==a.epoch)a.resetEngine("Engine stopped. Try Hard guitar on CPU with a shorter MP3.")
            }.also {a.browser=it}
        },modifier=Modifier.size(1.dp),onRelease={it.destroy()})
        LaunchedEffect(id){
            delay(15000)
            if(!a.ready) a.status="Engine unavailable. Update Android System WebView and reopen the app."
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(primary=mint,onPrimary=base,surface=slate,onSurface=Color.White,
        secondaryContainer=Color(0xFF30445A),onSecondaryContainer=Color.White,background=base)) {
        Surface(Modifier.fillMaxSize(),color=base,contentColor=Color.White) {
            BoxWithConstraints(Modifier.safeDrawingPadding(),contentAlignment=Alignment.TopCenter) {
                val wide=maxWidth>=800.dp
                Column(Modifier.widthIn(max=1150.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(if(wide)28.dp else 16.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Autochart",fontSize=28.sp,fontWeight=FontWeight.Bold)
                        Text(" Studio",color=mint,fontSize=28.sp)
                        Spacer(Modifier.weight(1f))
                        if(wide) Label("ON DEVICE   /   01")
                    }
                    if(wide) Row(horizontalArrangement=Arrangement.spacedBy(18.dp)){
                        Box(Modifier.weight(1f)){Source(a)}
                        Box(Modifier.weight(1f)){Options(a)}
                    } else { Source(a);Options(a) }
                    val uri=androidx.compose.ui.platform.LocalUriHandler.current
                    Text("Built with Autochart   ↗    ·    Noncommercial use",color=dim,fontSize=13.sp,
                        modifier=Modifier.clickable { uri.openUri("https://github.com/dvar0/autochart") }.padding(vertical=14.dp))
                }
            }
        }
    }
}
