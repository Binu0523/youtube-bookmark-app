package kr.local.vault

import android.graphics.BitmapFactory
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import org.json.*
import java.io.*
import java.util.zip.*

private fun ZipOutputStream.entry(name:String,data:ByteArray) {
    putNextEntry(ZipEntry(name))
    write(data)
    closeEntry()
}

suspend fun Vault.exportTo(out:OutputStream) = withTransaction {
    val s=store()
    val p=s.settings().first() ?: Prefs()
    val videos=s.videos().first()
    ZipOutputStream(out.buffered()).use { zip ->
        val folders=JSONArray()
        s.folders().first().forEach { f ->
            folders.put(JSONObject().put("id",f.id).put("name",f.name).put("remind",f.remind))
        }
        val head=JSONObject().put("version",1).put("folders",folders).put("count",videos.size)
            .put("enabled",p.enabled).put("minute",p.minute).put("week",p.week).put("days",p.days)
            .put("uncategorized",p.uncategorized).put("showDone",p.showDone).put("sort",p.sort)
        zip.entry("vault.json",head.toString().toByteArray())
        for (v in videos) {
            val obj=JSONObject().put("id",v.id).put("title",v.title).put("channel",v.channel)
                .put("folder",v.folder).put("note",v.note).put("added",v.added).put("done",v.done ?: -1L)
                .put("pinned",v.pinned).put("rank",v.rank).put("image",v.hasImage)
            zip.entry("${v.id}.json",obj.toString().toByteArray())
            if(v.hasImage) zip.entry("${v.id}.jpg",requireNotNull(s.image(v.id)))
        }
        zip.entry("complete",byteArrayOf(1))
    }
}

private fun ZipInputStream.part(limit:Int):ByteArray {
    val out=ByteArrayOutputStream()
    val buf=ByteArray(8192)
    while(true) {
        val n=read(buf)
        if(n<0) return out.toByteArray()
        require(out.size()+n<=limit)
        out.write(buf,0,n)
    }
}

suspend fun Vault.merge(input:InputStream):Int = withTransaction {
    val s=store()
    ZipInputStream(input.buffered()).use { zip ->
        require(zip.nextEntry.name=="vault.json")
        val h=JSONObject(String(zip.part(8*1024*1024)))
        require(h.getInt("version")==1)
        val p=Prefs(1,h.getBoolean("enabled"),h.getInt("days"),h.getInt("minute"),h.getString("week"),
            h.getBoolean("uncategorized"),h.getBoolean("showDone"),h.getInt("sort"))
        require(p.days in listOf(1,3,7,14,30) && p.minute in 0..1439 && p.sort in 0..3 &&
            p.week.all { it in '1'..'7' } && p.week.toSet().size==p.week.length)
        val old=s.folders().first().associateBy { it.name }
        val map=mutableMapOf(0L to 0L)
        val folders=h.getJSONArray("folders")
        val names=mutableSetOf<String>()
        for(i in 0 until folders.length()) {
            val obj=folders.getJSONObject(i)
            val name=obj.getString("name")
            val key=obj.getLong("id")
            require(key>0 && key !in map && name.isNotBlank() && name.length<=100 && names.add(name) &&
                name !in listOf("전체","미분류"))
            val f=Folder(name=name,position=old.size+i,remind=obj.getBoolean("remind"))
            map[key]=old[name]?.id ?: s.create(f)
        }
        var saved=0
        val ids=mutableSetOf<String>()
        val count=h.getInt("count")
        require(count>=0)
        repeat(count) {
            val file=zip.nextEntry.name
            val obj=JSONObject(String(zip.part(1024*1024)))
            val id=obj.getString("id")
            require(validId.matches(id) && file=="$id.json" && ids.add(id))
            val v=Video(id,url(id),obj.getString("title"),obj.getString("channel"),map.getValue(obj.getLong("folder")),
                obj.getString("note"),obj.getLong("added"),obj.getLong("done").takeUnless { it == -1L },
                obj.getBoolean("pinned"),obj.getLong("rank"),obj.getBoolean("image"))
            require(v.title.isNotBlank() && v.added>=0 && (v.done ?: 0)>=0)
            val inserted=s.insert(v)!=-1L
            if(inserted) saved++
            if(v.hasImage) {
                require(zip.nextEntry.name=="$id.jpg")
                val bytes=zip.part(500000)
                val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                require(opts.outWidth in 1..1280 && opts.outHeight in 1..720)
                if(inserted) s.put(Thumb(id,bytes))
            }
        }
        require(zip.nextEntry.name=="complete" && zip.part(1).contentEquals(byteArrayOf(1)))
        s.save(p)
        saved
    }
}
