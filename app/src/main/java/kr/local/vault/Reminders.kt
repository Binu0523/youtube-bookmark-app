package kr.local.vault

import android.app.*
import android.content.*
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.flow.first
import java.time.*
import java.util.concurrent.TimeUnit

const val DUE = "kr.local.vault.DUE"
private const val CHANNEL = "watch"

fun allowed(c:Context):Boolean {
    val manager=c.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL,"미시청 영상",NotificationManager.IMPORTANCE_DEFAULT))
    return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

fun notifyUser(c:Context, list:List<Video>, days:Int, test:Boolean=false):Boolean {
    if (!allowed(c) || (!test && list.isEmpty())) return false
    val launch=Intent(c,MainActivity::class.java).setAction(DUE)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val tap=PendingIntent.getActivity(c,1,launch,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val summary="${days}일 이상 보지 않은 영상이 ${list.size}개 있습니다."
    val body=list.firstOrNull()?.let { "$summary\n${it.title}" } ?: summary
    val note=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(R.drawable.notice)
        .setContentTitle(if(test) "영상보관함 테스트 알림" else "저장해 둔 영상이 있어요!")
        .setContentText(summary).setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setContentIntent(tap).setAutoCancel(true).build()
    return try { c.getSystemService(NotificationManager::class.java).notify(if(test) 2 else 1,note); true }
        catch (_:SecurityException) { false }
}

fun schedule(c:Context,p:Prefs,replace:Boolean=true) {
    val wm=WorkManager.getInstance(c)
    if (!p.enabled || p.week.isEmpty()) { wm.cancelUniqueWork(CHANNEL); return }
    val now=ZonedDateTime.now()
    val target=nextRun(now,p) ?: return
    val work=PeriodicWorkRequestBuilder<Reminder>(15,TimeUnit.MINUTES)
        .setInitialDelay(Duration.between(now,target).toMillis(),TimeUnit.MILLISECONDS).build()
    wm.enqueueUniquePeriodicWork(CHANNEL,if(replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,work)
}

class Reminder(c:Context,params:WorkerParameters):CoroutineWorker(c,params) {
    override suspend fun doWork():Result {
        val c=applicationContext
        val dao=Vault.get(c).store()
        val p=dao.settings().first() ?: Prefs()
        val now=ZonedDateTime.now()
        val today=now.toLocalDate().toString()
        val state=c.getSharedPreferences("delivery",Context.MODE_PRIVATE)
        if(!p.enabled || now.dayOfWeek.value.toString() !in p.week ||
            now.hour*60+now.minute < p.minute || state.getString("last",null)==today || !allowed(c))
            return Result.success()
        val list=due(dao.videos().first(),dao.folders().first(),p,now.toInstant().toEpochMilli())
        if (notifyUser(c,list,p.days)) state.edit().putString("last",today).commit()
        return Result.success()
    }
}
