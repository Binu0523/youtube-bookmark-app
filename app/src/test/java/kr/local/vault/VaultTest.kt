package kr.local.vault

import android.app.*
import android.content.Intent
import android.graphics.Bitmap
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.io.*
import java.time.*

private const val ID="jNQXAC9IVRw"

class CoreTest {
    @Test fun links() {
        listOf("youtube.com/watch?v=$ID&t=56","환영 https://youtu.be/$ID?si=abc",
            "https://m.youtube.com/shorts/$ID","www.youtube.com/live/$ID?x=2",
            "https://youtube.com/watch?list=12&v=$ID").forEach { assertEquals(ID,videoId(it)) }
        listOf("https://bad.youtube.com/watch?v=$ID","youtu.be/$ID-","youtube.com/watch?v=bad",
            "https://notyoutube.com/live/$ID","example.com/https://youtu.be/$ID").forEach { assertNull(videoId(it)) }
    }
    @Test fun sorting() {
        val a=Video(ID,title="나",channel="Alice",added=5,note="강의",rank=0)
        val b=Video("b",title="가",added=10,rank=1)
        val pin=Video("c",pinned=true)
        val all=listOf(a,b,pin)
        assertEquals(listOf(pin,b,a),visible(all,-1,"",0))
        assertEquals(listOf(pin,a,b),visible(all,-1,"",1))
        assertEquals(listOf(pin,b,a),visible(all,-1,"",2))
        assertEquals(listOf(pin,a,b),visible(all,-1,"",3))
        listOf("alice","강의","나").forEach { assertEquals(listOf(a),visible(all,-1,it,0)) }
    }
    @Test fun reminders() {
        val v=Video(ID,added=0)
        val items=listOf(v,v.copy(folder=1),v.copy(done=10),v.copy(added=1))
        val groups=listOf(Folder(1,"과학",0,false))
        assertEquals(listOf(v),due(items,groups,Prefs(),604800000))
        assertTrue(due(items,groups,Prefs(uncategorized=false),604800000).isEmpty())
        val now=ZonedDateTime.parse("2026-01-05T20:01+09:00")
        assertEquals(now.plusDays(7).minusMinutes(1),nextRun(now,Prefs(week="1")))
        assertNull(nextRun(now,Prefs(week="")))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class VaultTest {
    private val app get()=RuntimeEnvironment.getApplication()
    @Test fun persistenceAndMerge() = runBlocking {
        fun open()=Room.databaseBuilder(app,Vault::class.java,"test.db").build()
        var db=open()
        val folder=Folder(1,"여행",0,false)
        val v=Video(ID,folder=1,hasImage=true,note="여름")
        val data=ByteArrayOutputStream().also { Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG,90,it) }.toByteArray()
        val p=Prefs(days=14,minute=450)
        db.store().apply {
            save(p); create(folder); insert(v); put(Thumb(ID,data))
            assertEquals(-1L,insert(v))
            update(v.copy(done=1))
            assertEquals(1L,find(ID)?.done)
            update(v)
        }
        db.close()
        db=open()
        val dao=db.store()
        assertEquals(v,dao.find(ID))
        assertArrayEquals(data,dao.image(ID))
        val out=ByteArrayOutputStream()
        db.exportTo(out)
        val bytes=out.toByteArray()
        dao.remove(folder)
        assertEquals(0L,dao.find(ID)?.folder)
        dao.delete(v)
        dao.save(Prefs())
        assertTrue(runCatching { db.merge(bytes.copyOf(bytes.size/2).inputStream()) }.isFailure)
        assertTrue(dao.folders().first().isEmpty())
        assertNull(dao.find(ID))
        assertEquals(1,db.merge(bytes.inputStream()))
        assertEquals(p,dao.settings().first())
        assertArrayEquals(data,dao.image(ID))
        assertEquals(dao.folders().first().single().id,dao.find(ID)?.folder)
        dao.update(dao.find(ID)!!.copy(note="keep"))
        assertEquals(0,db.merge(bytes.inputStream()))
        assertEquals("keep",dao.find(ID)?.note)
        db.close()
    }
    @Test fun notification() {
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(notifyUser(app,emptyList(),7))
        assertTrue(notifyUser(app,emptyList(),7,true))
        val note=app.getSystemService(NotificationManager::class.java).activeNotifications.single().notification
        val intent=Shadows.shadowOf(note.contentIntent).savedIntent
        assertEquals(DUE,intent.action)
        assertEquals(MainActivity::class.java.name,intent.component?.className)
    }
    @Test fun shareTarget() {
        val intent=Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(app.packageName)
            .putExtra(Intent.EXTRA_TEXT,"https://youtu.be/$ID")
        assertEquals(ShareActivity::class.java.name,intent.resolveActivity(app.packageManager)?.className)
    }
}
