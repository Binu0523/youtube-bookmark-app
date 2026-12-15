package kr.local.vault

import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate

@Composable fun Confirm(label:String,body:String,action:String,dismiss:()->Unit,ok:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text(label)},text={Text(body)},
        dismissButton={TextButton(onClick=dismiss){Text("취소")}},
        confirmButton={TextButton(onClick={dismiss();ok()}){Text(action)}})
}

@Composable fun FolderDialog(dao:Store,list:List<Folder>,old:Folder?,dismiss:()->Unit,select:(Long)->Unit={}) {
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    val scope=rememberCoroutineScope()
    val valid=name.isNotBlank() && name.trim() !in listOf("전체","미분류") && list.none { it.name==name.trim() && it.id!=old?.id }
    AlertDialog(onDismissRequest=dismiss,title={ Text(if(old==null) "카테고리 추가" else "이름 변경") },
        text={OutlinedTextField(name,{name=it.take(100)},singleLine=true,label={Text("카테고리 이름")},isError=name.isNotEmpty() && !valid,
            supportingText={if(name.isNotEmpty() && !valid) Text("사용할 수 없는 이름입니다.")})},
        dismissButton={TextButton(onClick=dismiss){Text("취소")}},
        confirmButton={TextButton(enabled=valid,onClick={
            scope.launch {
                if(old==null) select(dao.create(Folder(name=name.trim(),position=list.size)))
                else dao.update(old.copy(name=name.trim()))
                dismiss()
            }
        }) {Text("저장")}})
}
@Composable fun Section(title:String) {
    Text(title,Modifier.padding(top=20.dp,bottom=6.dp),fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
}
@Composable fun Toggle(title:String,checked:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f))
        Switch(checked,change)
    }
}

@Composable fun Settings(db:Vault,p:Prefs,groups:List<Folder>,items:List<Video>) {
    val c=LocalContext.current
    val dao=db.store()
    val scope=rememberCoroutineScope()
    var edit by remember { mutableStateOf<Folder?>(null) }
    var adding by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Folder?>(null) }
    var restore by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf(false) }
    fun save(next:Prefs) {
        scope.launch { dao.save(next); schedule(c,next) }
    }
    fun send() {
        val list=due(items,groups,p,System.currentTimeMillis())
        if(!notifyUser(c,list,p.days,true)) c.message("시스템 설정에서 알림을 허용해 주세요.")
    }
    val permission=rememberLauncherForActivityResult(RequestPermission()) {
        if(it && test) send()
        if(!it) c.message("알림 권한이 없습니다. 영상 저장은 계속 사용할 수 있어요.")
    }
    fun request(sendTest:Boolean) {
        test=sendTest
        if(!allowed(c) && Build.VERSION.SDK_INT>=33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else if(sendTest) send()
    }
    val backup=rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if(uri!=null) scope.launch {
            working=true
            val result=withContext(Dispatchers.IO) { runCatching {
                requireNotNull(c.contentResolver.openOutputStream(uri,"wt")).use { db.exportTo(it) }
            } }
            working=false
            c.message(if(result.isSuccess) "백업 완료" else "백업 실패 • 저장 위치와 용량을 확인해 주세요.")
        }
    }
    val picker=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            working=true
            val result=withContext(Dispatchers.IO) { runCatching {
                requireNotNull(c.contentResolver.openInputStream(uri)).use { db.merge(it) }
            } }
            working=false
            if(result.isSuccess) {
                schedule(c,dao.settings().first() ?: Prefs())
                c.message("복원 완료 • 영상 ${result.getOrThrow()}개 추가")
            } else c.message("복원 실패 • 영상보관함 ZIP 파일인지 확인해 주세요.")
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp)) {
        Toggle("보관함에 시청 완료 영상 표시",p.showDone){save(p.copy(showDone=it))}
        Section("미시청 리마인더")
        Toggle("리마인더 사용",p.enabled){save(p.copy(enabled=it));if(it) request(false)}
        Text("등록 후 경과 기간")
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf(1,3,7,14,30).forEach { n-> FilterChip(n==p.days,{save(p.copy(days=n))},{Text("${n}일")}) }
        }
        TextButton(onClick={TimePickerDialog(c,{_,h,m->save(p.copy(minute=h*60+m))},p.minute/60,p.minute%60,true).show()}) {
            Text("알림 시간    %02d:%02d".format(p.minute/60,p.minute%60))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            "월화수목금토일".forEachIndexed { i,ch->
                val day=(i+1).toString()
                FilterChip(day in p.week,{save(p.copy(week=if(day in p.week) p.week.replace(day,"") else p.week+day))},{Text(ch.toString())})
            }
        }
        Text(if(p.week.isEmpty()) "선택한 요일이 없어 알림을 보내지 않아요." else "배터리 절약 설정에 따라 알림이 늦어질 수 있어요.",style=MaterialTheme.typography.bodySmall)
        Row {
            TextButton(onClick={request(true)}) { Text("테스트 알림") }
            TextButton(onClick={runCatching { c.startActivity(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE,c.packageName)) }}) { Text("시스템 알림 설정") }
        }
        Section("카테고리 관리")
        Text("스위치로 카테고리별 알림을 선택하세요.",style=MaterialTheme.typography.bodySmall)
        Toggle("미분류",p.uncategorized) { save(p.copy(uncategorized=it)) }
        groups.forEachIndexed { i,f ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(f.name,Modifier.weight(1f).clickable { edit=f }.padding(vertical=12.dp))
                fun move(j:Int) {
                    if(j in groups.indices) scope.launch { dao.arrange(groups.toMutableList().apply { add(j,removeAt(i)) }) }
                }
                Action(Icons.Default.KeyboardArrowUp,"위로"){move(i-1)}
                Action(Icons.Default.KeyboardArrowDown,"아래로"){move(i+1)}
                Action(Icons.Default.Edit,"이름 변경"){edit=f}
                Action(Icons.Default.Delete,"삭제"){remove=f}
                Switch(f.remind,{scope.launch {dao.update(f.copy(remind=it))}})
            }
        }
        TextButton(onClick={adding=true}) {Text("＋ 카테고리 추가")}
        Section("백업 및 복원")
        Text("메모, 썸네일과 알림 설정이 포함된 ZIP 파일입니다. 안전한 위치에 보관하세요.",style=MaterialTheme.typography.bodySmall)
        if(working) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row {
            TextButton(enabled=!working,onClick={backup.launch("영상보관함-${LocalDate.now()}.zip")}) { Text("전체 백업") }
            TextButton(enabled=!working,onClick={restore=true}) { Text("병합 복원") }
        }
        Spacer(Modifier.height(28.dp))
    }
    if(adding || edit!=null) FolderDialog(dao,groups,edit,{edit=null;adding=false})
    remove?.let { f->Confirm("카테고리 삭제","‘${f.name}’의 영상은 모두 미분류로 이동합니다.","삭제",{remove=null}) { scope.launch {dao.remove(f)} } }
    if(restore) Confirm("병합 복원","기존 영상과 같은 이름의 카테고리는 유지합니다. 알림과 표시 설정은 백업 값으로 바뀝니다.","파일 선택",{restore=false}) { picker.launch(arrayOf("*/*")) }
}
