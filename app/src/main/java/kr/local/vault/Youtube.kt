package kr.local.vault

import java.net.*
import kotlinx.coroutines.*
import org.json.JSONObject

data class Preview(val title:String="",val channel:String="",val bytes:ByteArray?=null)

private fun fetch(address:String):ByteArray {
    val conn=URL(address).openConnection() as HttpURLConnection
    return try {
        conn.connectTimeout=4500
        conn.readTimeout=5000
        check(conn.responseCode==200)
        conn.inputStream.use { it.readBytes() }
    } finally { conn.disconnect() }
}

suspend fun preview(id:String):Preview = coroutineScope {
    require(validId.matches(id))
    val info=async(Dispatchers.IO) {
        runCatching {
            val meta=JSONObject(String(fetch("https://www.youtube.com/oembed?url="+
                URLEncoder.encode(url(id),"UTF-8")+"&format=json")))
            Preview(meta.getString("title"),meta.getString("author_name"))
        }.getOrDefault(Preview())
    }
    val image=async(Dispatchers.IO) {
        runCatching { fetch("https://i.ytimg.com/vi/$id/mqdefault.jpg").takeIf { it.size in 100..500000 } }.getOrNull()
    }
    info.await().copy(bytes=image.await())
}
