package online.captnuu.dcc
import androidx.compose.foundation.layout.*
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.*
import java.util.UUID

fun calendarInstant(value:String,allDay:Boolean):String=if(allDay)LocalDate.parse(value).toString() else LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant().toString()
internal fun calendarSources(state:WorkspaceState)=state.snapshots["calendar"]?.let{
 JSONObject(it).optJSONArray("calendars").objects()
}.orEmpty()

@Composable internal fun EventEditor(state:WorkspaceState,date:String,event:JSONObject?,model:WorkspaceModel,draft:JSONObject?=null,dismiss:()->Unit){
 val sources=remember(state.snapshots["calendar"]){calendarSources(state)}
 val calendars=sources.filterNot{it.optBoolean("readOnly")}
 val source=sources.find{it.optString("id")==event?.optString("calendarId")}
 val readOnly=event!=null&&(source?.optBoolean("readOnly")!=false||event.optBoolean("pending"))
 var title by rememberSaveable{mutableStateOf((draft?:event)?.optString("title")?:"")};var description by rememberSaveable{mutableStateOf((draft?:event)?.optString("description")?:"")};var location by rememberSaveable{mutableStateOf((draft?:event)?.optString("location")?:"")}
 var allDay by rememberSaveable{mutableStateOf((draft?:event)?.optBoolean("allDay")?:false)}
 fun local(value:String)=runCatching{Instant.parse(value).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()}.getOrDefault(value)
 var start by rememberSaveable{mutableStateOf((draft?:event)?.optString("start")?.let{if(allDay)it else local(it)}?:"${date}T09:00")}
 var end by rememberSaveable{mutableStateOf((draft?:event)?.optString("end")?.let{if(allDay)it else local(it)}?:"${date}T10:00")}
 var calendar by rememberSaveable{mutableStateOf((draft?:event)?.optString("calendarId")?:calendars.firstOrNull()?.optString("id").orEmpty())}
 var mutation by rememberSaveable{mutableStateOf(UUID.randomUUID().toString())};var error by rememberSaveable{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var confirm by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 fun save(delete:Boolean=false){if(readOnly||busy||!state.online)return;busy=true;scope.launch{try{
  val from=calendarInstant(start,allDay);val to=calendarInstant(end,allDay);require(title.isNotBlank()&&calendar.isNotBlank()&&(if(allDay)LocalDate.parse(to)>LocalDate.parse(from) else Instant.parse(to)>Instant.parse(from))){"Choose a calendar, title and an end after the start."}
  val body=JSONObject().put("id",mutation).put("calendarId",calendar).put("title",title).put("description",description).put("location",location).put("start",from).put("end",to).put("allDay",allDay)
  event?.let{body.put("eventId",it.getString("id")).put("etag",it.optString("etag"))};if(delete)body.put("operation","delete")
  model.mutate("/api/v1/calendar/changes",body);dismiss()
 }catch(e:Exception){error=e.message?:"Save failed; draft retained"}finally{busy=false}}}
 var dirty by rememberSaveable{mutableStateOf(false)}
 var preparing by rememberSaveable{mutableStateOf(false)}
 val form=EventForm(title,location,description,allDay,start,end,calendar)
 val options=calendars.map { it.optString("id") to it.optString("name",it.optString("id")) }
 EditorOverlay(false,dirty,dismiss,busy){close->
    EventPage(form,options,if(event!=null)source?.optString("name")?:"Calendar" else null,readOnly,
        state.online&&!busy,error,close,{next->
            title=next.title.take(500);location=next.location.take(1000);description=next.description.take(20000)
            allDay=next.allDay;start=next.start;end=next.end;calendar=next.calendar
            mutation=UUID.randomUUID().toString();dirty=true
        },{save()},{confirm=true},{preparing=true})
 }
 if(confirm)EditorOverlay(true,false,{confirm=false}){
    DeleteEventSheet(form,it,repeating=event!=null&&repeatingEvent(event,workspaceSnapshot(state,"calendar").optJSONArray("events").objects())){confirm=false;save(true)}
 }
 if(preparing&&event!=null)StudyEditor(state,event,model){preparing=false}
}

internal data class EventForm(val title:String,val location:String,val description:String,val allDay:Boolean,
    val start:String,val end:String,val calendar:String)

@Composable internal fun DeleteEventSheet(form:EventForm,close:()->Unit,
    inset:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),repeating:Boolean=false,delete:()->Unit){
    SheetBody("Delete this event?",close,inset=inset){
        Text("${form.title} on ${runCatching{LocalDate.parse(form.start.take(10)).label("EEE, MMM d")}.getOrDefault(form.start)} will be cancelled."+if(repeating)" Other weeks stay on your calendar." else "",
            style=fig(15,line=22.5f),color=LocalDccColors.current.ink)
        Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp)){
            ActionButton("Keep it",Modifier.weight(1f),primary=false,click=close)
            ActionButton("Delete",Modifier.weight(1f),danger=true,click=delete)
        }
    }
}

@Composable private fun EventTime(label:String,raw:String,allDay:Boolean,enabled:Boolean,update:(String)->Unit){
    val c=LocalDccColors.current
    val context=LocalContext.current
    val date=runCatching{LocalDate.parse(raw.take(10))}.getOrNull()
    if(date==null){DccField(label,raw,enabled=enabled,change=update);return}
    val time=runCatching{LocalTime.parse(raw.substringAfter("T"))}.getOrDefault(LocalTime.NOON)
    @Composable fun Picker(modifier:Modifier,name:String,value:String,icon:Int,click:()->Unit){
        Column(modifier,Arrangement.spacedBy(6.dp)){
            Label(name)
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).dccPress(RoundedCornerShape(14.dp),enabled,onClick=click)
                .background(c.sf2).padding(horizontal=14.dp),Arrangement.spacedBy(10.dp),Alignment.CenterVertically){
                Glyph(icon,20,c.ac)
                Text(value,Modifier.lineBox(fig(15,600,true),15f),color=c.ink,style=fig(15,600,true))
            }
        }
    }
    @Composable fun DateField(modifier:Modifier) {
        Picker(modifier,label,date.label(if(date.year==LocalDate.now().year)"EEE, MMM d" else "EEE, MMM d, yyyy"),R.drawable.dcc_cal){
            DatePickerDialog(context,{_,y,m,d->update(LocalDate.of(y,m+1,d).toString()+if(allDay)"" else "T$time")},date.year,date.monthValue-1,date.dayOfMonth).show()
        }
    }
    @Composable fun Clock(modifier:Modifier) {
        Picker(modifier,"Time",time.clockLabel(),R.drawable.dcc_timer){
            TimePickerDialog(context,{_,h,m->update(date.atTime(h,m).toString())},time.hour,time.minute,false).show()
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if(!allDay && maxWidth < 300.dp*androidx.compose.ui.platform.LocalDensity.current.fontScale)
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){DateField(Modifier.fillMaxWidth());Clock(Modifier.fillMaxWidth())}
        else Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp)){
            DateField(Modifier.weight(1f))
            if(!allDay) Clock(Modifier.width(136.dp))
        }
    }
}

internal fun LocalTime.clockLabel()=format(java.time.format.DateTimeFormatter.ofPattern("h:mm a",java.util.Locale.US))
internal fun repeatingEvent(event:JSONObject,events:List<JSONObject>):Boolean {
    if(!event.isNull("recurrenceId")&&event.optString("recurrenceId").isNotBlank())return true
    return !event.isNull("uid")&&event.optString("uid").isNotBlank()&&events.any{
        it.optString("id")!=event.optString("id") && it.optString("calendarId")==event.optString("calendarId") &&
            it.optString("uid")==event.optString("uid")
    }
}
internal fun EventForm.moveStart(value:String,zone:ZoneId=ZoneId.systemDefault()):EventForm {
    val moved=runCatching {
        if(allDay)LocalDate.parse(end).plusDays(LocalDate.parse(value).toEpochDay()-LocalDate.parse(start).toEpochDay()).toString()
        else {
            fun at(s:String)=LocalDateTime.parse(s).atZone(zone)
            at(value).plus(Duration.between(at(start),at(end))).toLocalDateTime().toString()
        }
    }.getOrDefault(end)
    return copy(start=value,end=moved)
}
internal fun lastDay(exclusive:String)=LocalDate.parse(exclusive).minusDays(1).toString()
internal fun afterLast(day:String)=LocalDate.parse(day).plusDays(1).toString()

@Composable internal fun EventPage(form:EventForm,options:List<Pair<String,String>>,source:String?,readOnly:Boolean,
    enabled:Boolean,error:String,close:()->Unit,change:(EventForm)->Unit,save:()->Unit,delete:()->Unit,prepare:()->Unit,
    top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),bottom:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()){
    val c=LocalDccColors.current
    var oldStart by rememberSaveable{mutableStateOf("09:00")}
    var oldEnd by rememberSaveable{mutableStateOf("10:00")}
    val edit=source!=null
    val canEdit=!readOnly && enabled
    FullPage(if(readOnly)"Event" else if(edit)"Edit event" else "New event",close,top=top,bottom=bottom,
        footer=if(readOnly)null else ({ActionButton(if(edit)"Save changes" else "Add to calendar",Modifier.fillMaxWidth(),enabled=canEdit,click=save)})){
        DccField("Title",form.title,placeholder="What’s happening?",emphasis=true,enabled=canEdit){change(form.copy(title=it))}
        if(source==null)Choices("Calendar",options.map{it.second},options.indexOfFirst{it.first==form.calendar},true){change(form.copy(calendar=options[it].first))}
        else Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Box(Modifier.size(8.dp).background(c.area(source),CircleShape))
            Text(source+" calendar"+if(readOnly)" · Read-only" else "",color=c.area(source),style=fig(13,600))
        }
        Box(Modifier.background(c.sf,RoundedCornerShape(20.dp)).padding(horizontal=16.dp,vertical=6.dp)){
            ToggleRow("All day",form.allDay,enabled=canEdit){active->
                if(active){
                    oldStart=form.start.substringAfter("T")
                    oldEnd=form.end.substringAfter("T")
                    change(form.copy(allDay=true,start=form.start.take(10),end=afterLast(form.end.take(10))))
                }else change(form.copy(allDay=false,start=form.start+"T"+oldStart,end=lastDay(form.end)+"T"+oldEnd))
            }
        }
        EventTime(if(form.allDay)"First day" else "Starts",form.start,form.allDay,canEdit){change(form.moveStart(it))}
        EventTime(if(form.allDay)"Last day" else "Ends",if(form.allDay)lastDay(form.end) else form.end,form.allDay,canEdit){
            change(form.copy(end=if(form.allDay)afterLast(it) else it))
        }
        DccField("Location",form.location,placeholder="Add a place",enabled=canEdit){change(form.copy(location=it))}
        DccField("Description",form.description,placeholder="Add details",lines=3,enabled=canEdit){change(form.copy(description=it))}
        if(edit)Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp)){
            ActionButton("Prepare for this",Modifier.weight(1f),primary=false,icon=R.drawable.dcc_book,enabled=enabled,click=prepare)
            if(!readOnly)ActionButton("Delete",primary=false,danger=true,icon=R.drawable.dcc_trash,enabled=canEdit,click=delete)
        }
        if(error.isNotEmpty())Text(error,color=c.bad,style=fig(14))
    }
}
