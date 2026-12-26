package online.captnuu.dcc

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import org.json.JSONObject
import kotlinx.coroutines.*

internal data class Agenda(val entries:List<JSONObject>,val sources:Map<String,JSONObject>,val planner:JSONObject) {
    fun forDate(day:LocalDate):List<JSONObject> = entries.filter {
        eventOnDay(it.optString("start"),it.optString("end"),it.optBoolean("allDay"),day,ZoneId.systemDefault())
    }
    fun name(event:JSONObject)=sources[event.optString("calendarId")]?.optString("name") ?: event.optString("calendarName")
    fun appointment(event:JSONObject):Appointment {
        fun time(field:String)=runCatching { eventInstant(event.getString(field),ZoneId.systemDefault())
            .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a",java.util.Locale.US)) }.getOrDefault("")
        val allDay=event.optBoolean("allDay")
        return Appointment(event.optString("id"),event.optString("title",event.optString("summary")),
            if(allDay)"All day" else time("start"),if(allDay)"" else time("end"),name(event),event.optString("location"),
            sources[event.optString("calendarId")]?.optBoolean("readOnly")==true,event.optBoolean("pending"))
    }
}

@Composable internal fun TodayScreen(state:WorkspaceState,onComplete:(JSONObject,Boolean)->Unit,model:WorkspaceModel?,
    onRefresh:()->Unit,onSettings:()->Unit,initialTasksVisible:Boolean,launchDay:String?=null,consumed:()->Unit={},today:LocalDate=currentDay()) {
    LaunchedEffect(model) {
        model?.hermes?.state?.map { Triple(it.ownerKey, it.displaySyncVersion, it.receipt) }
            ?.distinctUntilChanged()?.collect { model.refreshLegacyTasksIfNeeded() }
    }
    var chosen by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val date=chosen?:today
    var month by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var study by rememberSaveable { mutableStateOf<String?>(null) }
    val agenda by produceState<Agenda?>(null,state.snapshots,state.pending) {
        value=withContext(Dispatchers.Default) {
            val calendar=workspaceSnapshot(state,"calendar")
            Agenda(calendar.optJSONArray("events").objects().sortedBy{it.optString("start")},
                calendar.optJSONArray("calendars").objects().associateBy{it.optString("id")},workspaceSnapshot(state,"planner"))
        }
    }
    val data=agenda ?: Agenda(emptyList(),emptyMap(),JSONObject())
    val offline=!state.restoring && (state.restorePending || (state.signedIn && !state.online)) && state.snapshots.isNotEmpty()
    var review by rememberSaveable { mutableStateOf(false) }
    val failure=remember(state.failedWrite){state.failedWrite?.let(::JSONObject)}
    val body=failure?.optJSONObject("body")
    val failedTask=body?.optJSONObject("task")
    val failedEvent=body?.takeIf{failure?.optString("kind")=="calendar"}
    val failed=failedTask ?: failedEvent
    if(review && failedEvent!=null && model!=null) {
        val id=failedEvent.optString("eventId")
        val original=data.entries.find{it.optString("id")==id}
        if(id.isNotEmpty() && original==null)EditorOverlay(true,false,{review=false}){close->
            SheetBody("Event unavailable",close){
                Text("The original event is unavailable. Your draft is retained.",style=fig(15),color=LocalDccColors.current.ink)
                ActionButton("Close",Modifier.fillMaxWidth(),click=close)
            }
        }
        else EventEditor(state,date.toString(),original,model,failedEvent){review=false}
    }
    val dots by produceState<Map<LocalDate,List<String>>>(emptyMap(),data,YearMonth.from(date)) {
        value=withContext(Dispatchers.Default) {
            val first=date.withDayOfMonth(1).minusDays(7)
            (0L..44L).associate { n -> val d=first.plusDays(n); d to data.forDate(d).map(data::name).distinct() }
        }
    }
    val list=rememberLazyListState()
    LaunchedEffect(launchDay){
        if(launchDay!=null){
            chosen=null
            month=false
            withFrameNanos{}
            list.scrollToItem(if(launchDay==OPEN_MORNING)0 else 4)
            consumed()
        }
    }
    LaunchedEffect(review){ if(initialTasksVisible || review)list.scrollToItem(4) }
    val writable=model!=null && state.online && data.sources.values.any{!it.optBoolean("readOnly")}
    val context=androidx.compose.ui.platform.LocalContext.current
    val saved=remember(state.snapshots,today,offline){
        if(offline) savedLabel(today,listOf("calendar","planner","task").map{context.morningPrefs().getLong("refresh-$it",0)}) else ""
    }
    val snapshot=remember(state.snapshots["calendar"]){workspaceSnapshot(state,"calendar")}
    TodayPage(date,month&&!offline,dots,{ day -> data.forDate(day).map(data::appointment) },list,
        onSettings,{chosen=it.takeUnless{day->day==today}},{month=it},if(writable)({creating=true}) else null,
        {selected=it.id},{study=it.id}, offline=offline,today=today,covered={ !offline || snapshot.coversDay(it) }, banners={
            SaveBanner(offline,"You’re offline",saved,true,onRefresh)
            SaveBanner(failed!=null,if(failedTask!=null)"One task didn’t save" else "One event didn’t save",failed?.optString("title").orEmpty()){
                month=false;review=true
            }
        }) { day ->
        ManualTasks(day.toString(),model,data.planner,onComplete,review && failedTask!=null){review=false}
    }
    if(creating&&model!=null)EventEditor(state,date.toString(),null,model){creating=false}
    data.entries.firstOrNull{it.optString("id")==selected}?.let { event ->
        if(model!=null)EventEditor(state,date.toString(),event,model){selected=null}
    }
    if(model!=null)data.entries.firstOrNull{it.optString("id")==study}?.let { event ->
        StudyEditor(state,event,model){study=null}
    }
}

internal fun LocalDate.moveCalendar(month:Boolean,step:Long,preferredDay:Int):LocalDate {
    if(!month)return plusWeeks(step)
    val target=YearMonth.from(this).plusMonths(step)
    return target.atDay(minOf(preferredDay,target.lengthOfMonth()))
}

internal fun calendarSwipeStep(distance:Float,threshold:Float):Long = when {
    distance <= -threshold -> 1L
    distance >= threshold -> -1L
    else -> 0L
}

@Composable private fun CalendarSwipe(month:Boolean,move:(Long)->Unit,content:@Composable ()->Unit) {
    val navigate by rememberUpdatedState(move)
    var drag by remember(month){mutableFloatStateOf(0f)}
    val displacement=animateFloatAsState(drag,Motion.settle(),label="Calendar swipe")
    val unit=if(month)"month" else "week"
    Box(Modifier.fillMaxWidth().testTag("calendar-swipe").semantics {
        customActions=listOf(
            CustomAccessibilityAction("Previous $unit"){navigate(-1);true},
            CustomAccessibilityAction("Next $unit"){navigate(1);true}
        )
    }.pointerInput(month){
        val threshold=40.dp.toPx()
        val limit=Motion.DayShift.toPx()
        var distance=0f
        detectHorizontalDragGestures(
            onDragStart={distance=0f},
            onDragCancel={drag=0f},
            onDragEnd={
                drag=0f
                val step=calendarSwipeStep(distance,threshold)
                if(step!=0L)navigate(step)
            }
        ){change,delta->
            change.consume()
            distance+=delta
            drag=(distance/threshold).coerceIn(-1f,1f)*limit
        }
    }){
        Box(Modifier.graphicsLayer { translationX=displacement.value }){content()}
    }
}

@Composable internal fun TodayPage(
    date:LocalDate, month:Boolean, dots:Map<LocalDate,List<String>>, events:(LocalDate)->List<Appointment>,
    list:LazyListState, settings:()->Unit, choose:(LocalDate)->Unit, mode:(Boolean)->Unit,
    newEvent:(()->Unit)?, open:(Appointment)->Unit, prepare:(Appointment)->Unit,
    inset:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
    offline:Boolean=false,today:LocalDate=LocalDate.now(),covered:(LocalDate)->Boolean={true},
    banners:@Composable ()->Unit={},
    tasks:@Composable (LocalDate)->Unit
) {
    var preferredDay by rememberSaveable(month){mutableIntStateOf(date.dayOfMonth)}
    val move:(Long)->Unit={step->choose(date.moveCalendar(month,step,preferredDay))}
    val reset:()->Unit={preferredDay=today.dayOfMonth;choose(today)}
    val title=date.label(if(month)"MMMM" else "EEEE")
    val measure=androidx.compose.ui.text.rememberTextMeasurer()
    val density=androidx.compose.ui.platform.LocalDensity.current
    val required=with(density){ (measure.measure(title,DccType.tab).size.width+measure.measure("Today",fig(14,700)).size.width).toDp() }+96.dp
    BoxWithConstraints {
    val inHeader=!month && maxWidth>=required
    val beside=date!=today && !inHeader
    LazyColumn(Modifier.fillMaxSize().testTag("today-list"),state=list,contentPadding=PaddingValues(bottom=20.dp)) {
        item("today-header") {
            TabHeader(title,date.label(if(month)"yyyy" else "MMMM d"),settings,
                todayAction=if(inHeader&&date!=today)reset else null,statusInset=inset,changeMonth=if(month)move else null)
        }
        item("today-view") {
            Spacer(Modifier.height(4.dp))
            if(offline && beside){TodayButton(reset);Spacer(Modifier.height(8.dp))}
            banners()
            if(!offline)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Box(Modifier.weight(1f)){Segment(listOf("Day","Month"),if(month)1 else 0){ mode(it==1) }}
                if(beside)TodayButton(reset)
            }
        }
        item("dates") {
            Spacer(Modifier.height(10.dp))
            CalendarSwipe(month,move) {
                DateShift(if(month)date.withDayOfMonth(1) else date.minusDays(date.dayOfWeek.value-1L)) { anchor ->
                    val shown=if(month)anchor.withDayOfMonth(minOf(anchor.lengthOfMonth(),date.dayOfMonth)) else anchor.plusDays(date.dayOfWeek.value-1L)
                    CalendarGrid(shown,month,dots,today){day->
                        preferredDay=day.dayOfMonth
                        choose(day)
                    }
                }
            }
        }
        item("schedule") {
            if(!offline)Spacer(Modifier.height(10.dp))
            DateShift(date) { day -> Schedule(if(month)day.label("EEEE, MMMM d") else "Schedule",events(day),month,newEvent,open,prepare,covered(day)) }
        }
        if(!month)item("tasks") {
            Spacer(Modifier.height(10.dp))
            DateShift(date) { tasks(it) }
        }
    }
}
}

internal fun JSONObject.coversDay(day:LocalDate,zone:ZoneId=ZoneId.systemDefault())=runCatching{
    day.atStartOfDay(zone).toInstant()>=Instant.parse(getString("coverageStart")) &&
        day.plusDays(1).atStartOfDay(zone).toInstant()<=Instant.parse(getString("coverageEnd"))
}.getOrDefault(false)

internal fun savedLabel(today:LocalDate,times:List<Long>):String{
    val time=times.minOrNull()?.takeIf{it>0}?:return "Showing saved data"
    val local=Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    val pattern=if(local.toLocalDate()==today)"'Saved at' h:mm a" else "'Saved' MMM d, h:mm a"
    return local.format(DateTimeFormatter.ofPattern(pattern,java.util.Locale.US))
}
