package dev.lydia.autochart

import android.content.Context
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One disk copy per catalog hash. Incomplete downloads are never served. */
class Models(context: Context) {
    private val root=File(context.filesDir,"models").apply { mkdirs() }
    private val files=context.assets.open("engine/files.json").bufferedReader().use { reader ->
        val catalog=JSONObject(reader.readText())
        catalog.keys().asSequence().associateWith { key ->
            val f=catalog.getJSONObject(key)
            Model(f.getString("id"),f.getString("url"),f.getString("sha"),f.getLong("size"),f.optBoolean("gpuOnly"))
        }
    }
    private data class Model(val id:String,val url:String,val sha:String,val size:Long,val gpuOnly:Boolean)
    fun local(key:String):File? = files[key]?.let { File(root,it.sha) }

    suspend fun prepare(band:Boolean,vocals:Boolean,auto:Boolean,progress:(Float,String)->Unit)=withContext(Dispatchers.IO) {
        val parts=mutableSetOf("melsplit-1","mel-80-1","md-beat-1","f3-guitar-1")
        if(band) parts.addAll(listOf("f3-bass-1","f3-drums-1"))
        if(vocals) parts.addAll(listOf("vocals-0.6b-1","vocal-aligner-1"))
        val todo=files.values.distinctBy { it.id to it.sha }.filter {
            it.id in parts && (auto || !it.gpuOnly) && File(root,it.sha).length()!=it.size
        }.distinctBy { it.sha }
        val total=todo.sumOf { it.size }
        if(total>0) require(root.usableSpace>total+100_000_000) { "Free at least ${total/1_000_000+100} MB for the model download." }
        var done=0L
        for(m in todo) {
            ensureActive()
            val temp=File.createTempFile("model-",".part",root)
            val con=URL(m.url).openConnection() as HttpURLConnection
            try {
                con.connectTimeout=25000
                con.readTimeout=60000
                con.setRequestProperty("Accept-Encoding","identity")
                val hash=MessageDigest.getInstance("SHA-256")
                var written=0L
                var last=-1L
                con.inputStream.buffered().use { src ->
                    temp.outputStream().buffered().use { dst ->
                        val buf=ByteArray(128*1024)
                        while(true) {
                            ensureActive()
                            val n=src.read(buf)
                            if(n<0) break
                            written+=n
                            check(written<=m.size) { "Unexpected model size" }
                            dst.write(buf,0,n)
                            hash.update(buf,0,n)
                            val mb=(done+written)/1_000_000
                            if(last!=mb) {
                                last=mb
                                withContext(Dispatchers.Main) { progress((done+written).toFloat()/total,"$mb / ${total/1_000_000} MB") }
                            }
                        }
                    }
                }
                check(written==m.size && hash.digest().joinToString(""){"%02x".format(it)}==m.sha) { "Checksum mismatch" }
                ensureActive()
                check(temp.renameTo(File(root,m.sha))) { "Cannot save model" }
                done+=m.size
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { throw IllegalStateException("Download failed for ${m.id} · ${e.message}. Retry to resume.",e) }
            finally { con.disconnect();temp.delete() }
        }
    }
}
