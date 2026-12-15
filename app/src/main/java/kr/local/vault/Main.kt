package kr.local.vault

import android.content.*
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import kotlinx.coroutines.flow.*
import java.text.SimpleDateFormat
import java.util.*

private val uiDispatcher by lazy { android.os.Handler(android.os.Looper.getMainLooper()).asCoroutineDispatcher().immediate }

fun Context.message(text:String) = Toast.makeText(this,text,Toast.LENGTH_SHORT).show()

@Composable fun Theme(content:@Composable ()->Unit) {
    val colors=if(isSystemInDarkTheme()) darkColorScheme(primary=Color(0xffb5c4ff),
        background=Color(0xff121419),surface=Color(0xff181a21),secondaryContainer=Color(0xff303d69))
    else lightColorScheme(primary=Color(0xff334edc),background=Color(0xfff6f7fb),
        surface=Color.White,secondaryContainer=Color(0xffe6ebff),onSecondaryContainer=Color(0xff233caf))
    MaterialTheme(colorScheme=colors) {
        Surface(Modifier.fillMaxSize(),color=colors.background) {
            Box(Modifier.safeDrawingPadding().imePadding()) { content() }
        }
    }
}

class MainActivity:ComponentActivity() {
    private var route by mutableIntStateOf(0)
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route++
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Theme { key(route) { Library(Vault.get(this),intent.action==DUE) } } }
    }
}

class ShareActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val text=if(intent.action==Intent.ACTION_SEND) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty() else ""
        setContent { Theme { Editor(Vault.get(this),initial=videoId(text)?.let(::url) ?: text,close={ finish() }) } }
    }
}

@Composable fun Action(icon:ImageVector,desc:String,click:()->Unit) {
    IconButton(onClick=click) { Icon(icon,desc) }
}
@Composable fun Photo(data:ByteArray?,mod:Modifier) {
    val bitmap by produceState<ImageBitmap?>(null,data) {
        value=withContext(Dispatchers.Default) { data?.let { BitmapFactory.decodeByteArray(it,0,it.size)?.asImageBitmap() } }
    }
    Surface(mod.aspectRatio(16f/9),shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment=Alignment.Center) {
            bitmap?.let { Image(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
                ?: Icon(Icons.Default.PlayArrow,null,Modifier.size(32.dp))
        }
    }
}

@Composable fun Editor(db:Vault,initial:String="",old:Video?=null,selected:Long=0,close:()->Unit) {
    val dao=db.store()
    val folders by remember { dao.folders() }.collectAsState(emptyList())
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    val permission=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        if(!it) c.message("영상은 저장됐어요. 알림은 설정에서 켤 수 있어요.")
        close()
    }
    var raw by rememberSaveable { mutableStateOf(old?.link ?: initial) }
    var title by rememberSaveable { mutableStateOf(old?.title?.takeUnless { it==old.id }.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
    var group by rememberSaveable { mutableLongStateOf(old?.folder ?: selected.coerceAtLeast(0)) }
    var retry by remember { mutableIntStateOf(0) }
    val id=remember(raw) { videoId(raw) }
    var data by remember(id) { mutableStateOf(Preview()) }
    var loading by remember(id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(id,retry) {
        if(id==null) return@LaunchedEffect
        if(old!=null && retry==0) {
            data=Preview(if(old.title==id) "" else old.title,old.channel,dao.image(id))
            return@LaunchedEffect
        }
        loading=true
        delay(300)
        val result=preview(id)
        if(old!=null && title==old.title && result.title.isNotBlank()) title=result.title
        data=result.copy(bytes=result.bytes ?: data.bytes,channel=result.channel.ifBlank { data.channel })
        loading=false
    }
    BackHandler { if(!busy) close() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(if(old==null) "영상 추가" else "영상 수정",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            Action(Icons.Default.Close,"닫기") { if(!busy) close() }
        }
        OutlinedTextField(raw,{ raw=it; title="" },Modifier.fillMaxWidth(),label={ Text("유튜브 URL") },readOnly=old!=null,
            maxLines=3,isError=raw.isNotBlank() && id==null)
        if(raw.isNotBlank() && id==null) Text("유튜브 영상 링크를 확인해 주세요.",color=MaterialTheme.colorScheme.error)
        if(id!=null) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Photo(data.bytes,Modifier.width(140.dp))
                Column {
                    Text(data.title.ifBlank { id },maxLines=3,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Bold)
                    Text(data.channel,style=MaterialTheme.typography.bodySmall)
                }
            }
            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(data.title.isBlank() || data.bytes==null || old!=null) {
                if(data.title.isBlank() || data.bytes==null) Text("일부 정보가 없어도 저장할 수 있어요.")
                TextButton(onClick={ retry++ }) { Text("정보 다시 불러오기") }
            }
        }
        OutlinedTextField(title,{title=it.take(500)},Modifier.fillMaxWidth(),label={Text("제목")},placeholder={Text(data.title.ifBlank { "직접 입력 가능" })})
        Text("카테고리",fontWeight=FontWeight.Bold)
        Tabs(folders,group,null,{ group=it },{creating=true},false)
        OutlinedTextField(note,{ note=it.take(20000) },Modifier.fillMaxWidth(),label={ Text("메모 (선택)") },minLines=2,maxLines=5)
        Button(onClick={
            if(id!=null && !busy) {
                busy=true
                scope.launch(uiDispatcher) {
                    val result=runCatching {
                        db.withTransaction {
                            val current=dao.find(id)
                            if(old==null && current!=null) return@withTransaction "이미 저장된 영상입니다."
                            if(old!=null && current==null) return@withTransaction "삭제된 영상입니다."
                            val v=(current ?: Video(id)).copy(title=title.trim().ifBlank { data.title.ifBlank { old?.title ?: id } },
                                channel=data.channel,note=note,folder=dao.folders().first().find { it.id==group }?.id ?: 0L,
                                hasImage=data.bytes!=null || current?.hasImage==true)
                            if(old==null) dao.insert(v) else dao.update(v)
                            data.bytes?.let { dao.put(Thumb(id,it)) }
                            null
                        }
                    }
                    busy=false
                    if(result.isFailure) c.message("저장 실패 • 저장 공간을 확인해 주세요.")
                    else if(result.getOrNull()!=null) c.message(result.getOrThrow()!!)
                    else {
                        val settings=dao.settings().first() ?: Prefs()
                        schedule(c,settings,false)
                        c.message("저장했어요")
                        val local=c.getSharedPreferences("delivery",Context.MODE_PRIVATE)
                        if(android.os.Build.VERSION.SDK_INT>=33 && settings.enabled && !allowed(c) && !local.getBoolean("asked",false)) {
                            local.edit().putBoolean("asked",true).apply()
                            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else close()
                    }
                }
            }
        },enabled=id!=null && !busy,modifier=Modifier.fillMaxWidth().height(52.dp)) { Text(if(loading) "현재 정보로 저장" else "저장") }
    }
    if(creating) FolderDialog(dao,folders,null,{creating=false}) { group=it }
}

@Composable fun Tabs(folders:List<Folder>,selected:Long,items:List<Video>?,choose:(Long)->Unit,add:()->Unit,all:Boolean=true) {
    val counts=remember(items) { items?.groupingBy { it.folder }?.eachCount() }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
        val tabs=buildList {
            if(all) add(-1L to "전체")
            add(0L to "미분류")
            folders.forEach { add(it.id to it.name) }
        }
        tabs.forEach { (id,name) ->
            val count=if(items==null) "" else "  ${if(id<0) items.size else counts?.get(id) ?: 0}"
            FilterChip(selected==id,{choose(id)},{ Text(name+count) },shape=RoundedCornerShape(24.dp))
        }
        Action(Icons.Default.Add,"카테고리 추가",add)
    }
}

private fun play(c:Context,v:Video) {
    val intent=Intent(Intent.ACTION_VIEW,Uri.parse(url(v.id)))
    runCatching { c.startActivity(intent.setPackage("com.google.android.youtube")) }
        .recoverCatching { c.startActivity(intent.setPackage(null)) }
        .onFailure { c.message("영상을 열 앱이 없습니다. URL을 복사해 주세요.") }
}

@Composable fun Library(db:Vault,fromNotice:Boolean) {
    val dao=db.store()
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    val items by remember { dao.videos() }.collectAsState(emptyList())
    val groups by remember { dao.folders() }.collectAsState(emptyList())
    val prefs by remember { dao.settings().map { it ?: Prefs() } }.collectAsState(Prefs())
    var page by rememberSaveable { mutableIntStateOf(if(fromNotice) 3 else 0) }
    var folder by rememberSaveable { mutableLongStateOf(-1L) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Video?>(null) }
    var sorting by remember { mutableStateOf(false) }
    val now=remember(page,items,prefs,groups) { System.currentTimeMillis() }
    LaunchedEffect(Unit) { schedule(c,dao.settings().first() ?: Prefs(),false) }
    val selected=if(groups.any { it.id==folder } || folder<=0) folder else -1L
    fun navigate(i:Int) { page=i; search=""; searching=false; folder=-1 }
    if(editor!=null) {
        val old=items.find { it.id==editor }
        if(editor=="" || old!=null) Editor(db,old=old,selected=selected) { editor=null }
        else BackHandler { editor=null }
        return
    }
    BackHandler(searching || page!=0 || selected!=-1L) {
        if(searching) { search=""; searching=false } else navigate(0)
    }
    val pool=remember(items,page,prefs,groups,now) {
        when(page) {
            3 -> due(items,groups,prefs,now)
            1 -> items.filter { it.done!=null }
            else -> items.filter { prefs.showDone || it.done==null }
        }
    }
    val rows=remember(pool,selected,search,prefs.sort) { visible(pool,selected,search,prefs.sort) }
    val labels=listOf("보관함","시청 완료","설정")
    val sorts=listOf("최근 등록순","오래된 등록순","제목순","수동 정렬")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start=16.dp,end=6.dp).heightIn(min=64.dp),verticalAlignment=Alignment.CenterVertically) {
            if(page==3) Action(Icons.AutoMirrored.Filled.ArrowBack,"보관함") { navigate(0) }
            Text(when(page){ 0->"영상보관함"; 3->"리마인더"; else->labels[page] },
                Modifier.weight(1f),fontSize=23.sp,fontWeight=FontWeight.Bold)
            if(page!=2) {
                Action(Icons.Default.Search,"검색") { searching=!searching; search="" }
                FilledIconButton(onClick={editor=""}) { Icon(Icons.Default.Add,"영상 추가") }
            }
        }
        Box(Modifier.weight(1f)) {
            if(page==2) Settings(db,prefs,groups,items)
            else Column(Modifier.fillMaxSize()) {
                if(searching) OutlinedTextField(search,{search=it},Modifier.fillMaxWidth().padding(horizontal=16.dp),
                    singleLine=true,placeholder={Text("제목, 채널명, 메모 검색")},trailingIcon={ Action(Icons.Default.Close,"검색 닫기"){search="";searching=false} })
                Row(Modifier.padding(start=16.dp)) {
                    Tabs(groups,selected,pool,{folder=it},{creating=true})
                }
                Row(Modifier.padding(start=18.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(if(page==3) "${prefs.days}일 이상 미시청 · ${rows.size}개" else "영상 ${rows.size}개",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                    Box {
                        TextButton(onClick={sorting=true}) { Text(sorts[prefs.sort]); Icon(Icons.Default.ArrowDropDown,null) }
                        DropdownMenu(sorting,{sorting=false}) {
                            sorts.forEachIndexed { i,name -> DropdownMenuItem({Text(name)},onClick={
                                sorting=false; scope.launch { dao.save(prefs.copy(sort=i)) }
                            }) }
                        }
                    }
                }
                if(rows.isEmpty()) Column(Modifier.fillMaxWidth().weight(1f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    Icon(Icons.Default.PlayArrow,null,Modifier.size(56.dp),tint=MaterialTheme.colorScheme.primary)
                    Text(when { search.isNotEmpty()->"검색 결과가 없어요"; page==3->"리마인더 대상이 없어요"
                        page==1->"시청 완료한 영상이 없어요"; else->"나중에 볼 영상을 저장해 보세요" },fontWeight=FontWeight.Bold)
                    if(page==0 && search.isEmpty()) TextButton(onClick={editor=""}) { Text("링크로 영상 추가") }
                }
                key(selected,page,search,prefs.sort) {
                    val state=rememberLazyListState()
                    LazyColumn(Modifier.fillMaxWidth(),state=state,contentPadding=PaddingValues(12.dp,0.dp,12.dp,16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(rows,key={_,v->v.id}) { index,v ->
                            var offset by remember { mutableFloatStateOf(0f) }
                            val drag=if(prefs.sort!=3) null else Modifier.pointerInput(rows,index) {
                                detectDragGestures(onDragCancel={offset=0f},onDragEnd={
                                    val layout=state.layoutInfo.visibleItemsInfo
                                    val src=layout.find { it.index==index }
                                    if(src!=null) {
                                        val y=src.offset+src.size/2+offset
                                        val dest=layout.filter { rows[it.index].pinned==v.pinned }
                                            .minByOrNull { kotlin.math.abs(it.offset+it.size/2-y) }?.index
                                        if(dest!=null && dest!=index) {
                                            val order=visible(items,-1,"",3).toMutableList()
                                            val target=order.indexOf(rows[dest])
                                            order.remove(v); order.add(target,v)
                                            scope.launch { dao.reorder(order) }
                                        }
                                    }
                                    offset=0f
                                }) { change,delta -> change.consume(); offset+=delta.y }
                            }
                            Box(Modifier.zIndex(if(offset==0f) 0f else 1f).graphicsLayer { translationY=offset }) {
                                VideoRow(v,dao,groups.find { it.id==v.folder }?.name ?: "미분류",drag,
                                    {editor=v.id},{remove=v},{ updated-> scope.launch { dao.update(updated) } })
                            }
                        }
                    }
                }
            }
        }
        NavigationBar(windowInsets=WindowInsets(0),containerColor=MaterialTheme.colorScheme.surface) {
            labels.forEachIndexed { i,name ->
                NavigationBarItem(page==i || (i==0 && page==3),{navigate(i)},
                    icon={Icon(listOf(Icons.Default.Home,Icons.Default.CheckCircle,Icons.Default.Settings)[i],null)},label={Text(name)})
            }
        }
    }
    if(creating) FolderDialog(dao,groups,null,{creating=false}) { folder=it }
    remove?.let { v -> Confirm("영상을 삭제할까요?",v.title,"삭제",{remove=null}) { scope.launch { dao.delete(v) } } }
}

@Composable private fun VideoRow(v:Video,dao:Store,category:String,drag:Modifier?,edit:()->Unit,remove:()->Unit,update:(Video)->Unit) {
    val c=LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val bytes by produceState<ByteArray?>(null,v) { value=if(v.hasImage) dao.image(v.id) else null }
    val date=remember(v.added) { SimpleDateFormat("yyyy.MM.dd",Locale.KOREA).format(Date(v.added)) }
    val muted=MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start=12.dp,end=10.dp,top=12.dp)) {
            Row(Modifier.fillMaxWidth().clickable { play(c,v) },horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Photo(bytes,Modifier.fillMaxWidth(.45f))
                Column {
                    Text(v.title,maxLines=3,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold,fontSize=15.sp,lineHeight=20.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(v.channel.ifBlank { "채널 정보 없음" },color=muted,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(date,color=muted,style=MaterialTheme.typography.bodySmall)
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                if(drag!=null) Box(drag.size(48.dp),contentAlignment=Alignment.Center) { Icon(Icons.Default.Menu,"드래그 정렬") }
                if(v.pinned) Text("고정  ",color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
                Text(category,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,color=muted,style=MaterialTheme.typography.labelMedium)
                TextButton(onClick={update(v.copy(done=if(v.done==null) System.currentTimeMillis() else null))}) {
                    Icon(if(v.done==null) Icons.Default.PlayArrow else Icons.Default.CheckCircle,null,Modifier.size(16.dp))
                    Text(if(v.done==null) " 미시청" else " 시청 완료",fontSize=12.sp)
                }
                Box {
                    Action(Icons.Default.MoreVert,"더보기") {menu=true}
                    DropdownMenu(menu,{menu=false}) {
                        DropdownMenuItem({Text("제목 · 카테고리 · 메모 수정")},{menu=false;edit()})
                        DropdownMenuItem({Text(if(v.pinned) "고정 해제" else "상단 고정")},{menu=false;update(v.copy(pinned=!v.pinned))})
                        DropdownMenuItem({Text("URL 복사")},{menu=false;c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("YouTube",v.link))})
                        DropdownMenuItem({Text("삭제",color=MaterialTheme.colorScheme.error)},{menu=false;remove()})
                    }
                }
            }
        }
    }
}
