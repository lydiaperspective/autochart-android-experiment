package dev.lydia.autochart

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class Track(val title: String,val artist: String,val length: Int)
data class Export(val name: String,val data: ByteArray,val ini: String,val notes: List<Pair<Int,Int>>,val preview:String)

class MainActivity : ComponentActivity() {
    val models by lazy { Models(this) }
    private var download: Job? = null
    private val mp3 by lazy { File(cacheDir,"input.mp3") }
    private var player: MediaPlayer? = null
    var track by mutableStateOf<Track?>(null)
    var result by mutableStateOf<Export?>(null)
    var busy by mutableStateOf(false)
    var running by mutableStateOf(false)
    var ready by mutableStateOf(false)
    var status by mutableStateOf("")
    var detail by mutableStateOf("")
    var backend by mutableStateOf("")
    var fraction by mutableFloatStateOf(-1f)
    var level by mutableStateOf("Hard")
    var band by mutableStateOf(false)
    var vocals by mutableStateOf(false)
    var auto by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var position by mutableIntStateOf(0)
    var epoch by mutableIntStateOf(0)
    var browser: WebView? = null

    private val open = registerForActivityResult(OpenDocument()) { uri -> uri?.let(::load) }
    private val save = registerForActivityResult(CreateDocument("application/zip")) { uri -> uri?.let(::write) }
    fun pick() = open.launch(arrayOf("audio/mpeg","audio/mp3"))
    fun export() = save.launch(track!!.title.replace(Regex("[^\\p{L}\\p{N} ._-]"),"_").take(90)+".zip")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Studio(this) }
    }

    fun resetEngine(message:String) {
        download?.cancel()
        epoch++
        ready=false
        running=false
        status=message
        fraction=-1f
        detail=""
    }
    fun onEvent(id:Int,raw:String) = runOnUiThread {
        if (id!=epoch || isDestroyed) return@runOnUiThread
        try {
            val e=JSONObject(raw)
            if(e.has("ready")) { ready=true; return@runOnUiThread }
            if(!running) return@runOnUiThread
            when {
                e.has("error") -> resetEngine(e.getString("error"))
                e.has("name") -> {
                    val notes=e.getJSONArray("notes")
                    val preview=if(level=="All") "Hard" else level
                    result=Export(e.getString("name"),Base64.decode(e.getString("data"),Base64.DEFAULT),
                        e.getString("ini"),List(notes.length()) {
                            val pair=notes.getJSONArray(it)
                            pair.getInt(0) to pair.getInt(1)
                        },preview)
                    resetEngine(if(vocals&&!e.optBoolean("sung")) "Chart ready · No pitched singing detected" else "Chart ready")
                }
                e.has("stage") -> {
                    val stage=e.getString("stage")
                    if(e.has("backend")) backend=e.optString("backend").uppercase()
                    status="Part ${e.getInt("step")} of ${e.getInt("total")}  •  "+e.getString("label").replaceFirstChar{it.uppercase()}
                    fraction=e.optDouble("fraction",-1.0).toFloat()
                    detail=when(stage) {
                        "demucs" -> "Separating instruments"
                        "timing" -> "Finding beats"
                        "transcription" -> "Writing notes"
                        "queued" -> "Checking models"
                        else -> stage.replaceFirstChar{it.uppercase()}
                    }
                }
            }
        } catch (e:Exception) { resetEngine("Engine error · "+e.message) }
    }

    private fun load(uri:Uri) {
        pause()
        busy=true
        status="Reading MP3…"
        lifecycleScope.launch {
            try {
                val temp=File(cacheDir,"import.mp3")
                val song=withContext(Dispatchers.IO) {
                    val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                        if(it.moveToFirst()) it.getString(0) else null
                    } ?: "Song.mp3"
                    require(name.endsWith(".mp3",true)) { "Choose an MP3 file." }
                    requireNotNull(contentResolver.openInputStream(uri)).use { src ->
                        temp.outputStream().use { dest -> src.copyTo(dest) }
                    }
                    val tags=MediaMetadataRetriever()
                    try {
                        tags.setDataSource(temp.path)
                        val ms=tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull()?:0
                        require(ms>0) { "Could not read the audio duration." }
                        Track(tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?:name.dropLast(4),
                            tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?:"Unknown artist",ms)
                    } finally { tags.release() }
                }
                check(temp.renameTo(mp3))
                player?.release()
                player=null
                result=null
                track=song
                position=0
                status=""
                player=MediaPlayer.create(this@MainActivity,Uri.fromFile(mp3))?.apply {
                    setOnCompletionListener { playing=false; position=0; it.seekTo(0) }
                }
            } catch(e:Exception) { status=e.message?:"Cannot open MP3" }
            finally { busy=false }
        }
    }

    fun generate() {
        val song=track?:return
        pause()
        result=null
        backend=""
        status="Decoding audio…"
        running=true
        val options=JSONObject().put("title",song.title).put("artist",song.artist)
            .put("level",level.lowercase()).put("band",band).put("vocals",vocals)
            .put("device",if(auto)"auto" else "cpu")
        val id=epoch
        status="Checking models…"
        download=lifecycleScope.launch {
            try {
                models.prepare(band,vocals,auto) { ratio,mb ->
                    status="Downloading models"
                    detail=mb
                    fraction=ratio
                }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { resetEngine(e.message?:"Download failed");return@launch }
            if(id!=epoch) return@launch
            fraction=-1f
            status="Decoding audio…"
            detail=""
            browser?.evaluateJavascript("typeof window.chart==='function' && (window.chart($options),true)") {
                if (id==epoch && it!="true" && running) resetEngine("Engine unavailable. Update Android System WebView and retry.")
            }
        }
    }

    private fun write(uri:Uri) {
        val chart=result?:return
        busy=true
        status="Saving ZIP…"
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ZipOutputStream(requireNotNull(contentResolver.openOutputStream(uri,"wt")).buffered()).use { zip ->
                        fun entry(name:String,block:()->Unit) {
                            zip.putNextEntry(ZipEntry(name))
                            block()
                            zip.closeEntry()
                        }
                        entry(chart.name) { zip.write(chart.data) }
                        entry("song.ini") { zip.write(chart.ini.toByteArray()) }
                        entry("song.mp3") { mp3.inputStream().use { it.copyTo(zip) } }
                    }
                }
                status="ZIP saved · Extract into a song folder"
            } catch(e:Exception) { status="Save failed · "+e.message }
            finally { busy=false }
        }
    }
    fun tick() { if(playing) position=player?.currentPosition?:0 }
    fun seek(ms:Int) { position=ms; player?.seekTo(ms) }
    fun toggle() {
        if (playing) pause() else player?.let { it.start();playing=true }
    }
    private fun pause() { if(playing) player?.pause(); playing=false }
    override fun onStop() { pause(); super.onStop() }
    override fun onDestroy() { player?.release();super.onDestroy() }
}
