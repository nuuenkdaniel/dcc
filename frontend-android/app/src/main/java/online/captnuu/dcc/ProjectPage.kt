package online.captnuu.dcc

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalView
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONArray
import java.time.LocalDate
import java.util.UUID

fun projectFieldError(title:String,deadline:String,minutes:String):String? = when {
 title.isBlank() || title.length>240 -> "Enter a title (up to 240 characters)."
 deadline.isNotEmpty() && (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(deadline) || runCatching { LocalDate.parse(deadline) }.isFailure) -> "Use a valid due date: YYYY-MM-DD."
 minutes.toIntOrNull() !in 0..100000 -> "Time estimate must be 0–100000 minutes."
 else -> null
}
fun newProjectDraft()=JSONObject().put("id",UUID.randomUUID().toString()).put("title","").put("kind","project").put("category","school").put("description","").put("deadline","").put("importance",2).put("remainingMinutes",60).put("progress","").put("status","active").put("resources",JSONArray())

@Composable fun ProjectPage(state:WorkspaceState,model:WorkspaceModel?,refresh:()->Unit,complete:(JSONObject,Boolean)->Unit,onSettings:()->Unit={}) {
 val prefs=LocalContext.current.getSharedPreferences("dcc-ticket-view",0)
 var tickets by rememberSaveable{mutableStateOf(prefs.getBoolean("tickets",false))}
 var chooseStatus by rememberSaveable{mutableStateOf(false)}
 var initial by rememberSaveable{mutableStateOf("")}
 fun side(value:Boolean){tickets=value;prefs.edit().putBoolean("tickets",value).apply()}
 if(tickets){
  TicketPage(state,model,{side(false)},onSettings,initial,chooseStatus){initial="";chooseStatus=false}
  return
 }
 val planner=remember(state.snapshots["planner"],state.pending){workspaceSnapshot(state,"planner")}
 var filter by rememberSaveable {mutableStateOf("active")}
 var draft by rememberSaveable {mutableStateOf<String?>(null)}
 var version by rememberSaveable {mutableIntStateOf(0)}
 var working by remember {mutableStateOf(false)}
 var message by rememberSaveable {mutableStateOf("")}
 val scope=rememberCoroutineScope()
 val enabled=state.online && !working && model!=null
 val projects=planner.optJSONArray("projects").objects().filter{filter=="all"||it.getJSONObject("data").optString("status")==filter}.sortedBy{it.getJSONObject("data").optString("deadline").ifBlank{"9999"}}
 fun setStatus(entry:JSONObject,status:String){if(model==null)return;working=true;scope.launch {try{model.saveProject(JSONObject(entry.getJSONObject("data").toString()).put("status",status),entry.getInt("version"));message=""}catch(e:Exception){message=e.message?:"Could not update project."}finally{working=false}}}
 var selected by rememberSaveable{mutableStateOf<String?>(null)}
 var removal by remember { mutableStateOf<ProjectRemoval?>(null) }
 var menu by remember{mutableStateOf<String?>(null)}
 val failed=state.failedWrite?.let(::JSONObject)?.takeIf{it.optString("kind")=="planner"}?.optJSONObject("body")?.takeIf{it.optString("kind")=="project"}
 val all=planner.optJSONArray("projects").objects()
 fun entry(id:String?)=all.firstOrNull{it.getJSONObject("data").optString("id")==id}
 fun edit(e:JSONObject){version=e.getInt("version");draft=e.getJSONObject("data").toString()}
 Column{
  SaveBanner(failed!=null,"Project didn’t save",message.ifBlank{"Review your changes."}){
   failed?.getJSONObject("data")?.let{data->version=entry(data.optString("id"))?.optInt("version")?:0;draft=data.toString()}
  }
  if(message.isNotBlank())Text(message,style=fig(14),color=LocalDccColors.current.mu)
  ProjectList(planner,projects,filter,{filter=it},onSettings,{version=0;draft=newProjectDraft().toString()},
   enabled,{message="";selected=it},{menu=it},tickets={side(true)})
 }
 entry(selected)?.let{e->
  EditorOverlay(false,false,{selected=null}){close->
   ProjectDetail(e,planner,enabled,close,{edit(e)},{menu=selected},complete,feedback=message,jira=remember(state.snapshots["jira"]){workspaceSnapshot(state,"jira")},openTicket={id,status->initial=id;chooseStatus=status;side(true)})
  }
 }
 entry(menu)?.let{e->
  EditorOverlay(true,false,{menu=null}){close->
   val plan=projectRemoval(planner,e,model?.hermes?.ownerFence())
   ProjectActions(e.getJSONObject("data"),close,{menu=null;edit(e)},removeAll=plan?.let{{menu=null;removal=it}}){status->menu=null;selected=null;setStatus(e,status)}
  }
 }
 removal?.let{plan->
  val current=entry(plan.id)?.let{projectRemoval(planner,it,model?.hermes?.ownerFence())}
  val ready=enabled && current==plan
  val count=plan.tasks.size
  val prompt=when{
   !enabled->"Reconnect and try again."
   !ready->"The project changed. Close this and review the tasks again."
   else->"Permanently delete $count ${if(count==1)"task" else "tasks"} from “${plan.title}” (${plan.completed} completed)? The project stays."
  }
  DecisionSheet("Remove all tasks?",prompt,"Cancel","Remove all",{removal=null},destructive=true,enabled=ready){
   if(ready && removal==plan){
    removal=null
    working=true
    message="Saving…"
    scope.launch{
     try{message=model!!.clearProjectTasks(plan)}
     catch(e:Exception){message="Removal unconfirmed. Refresh before trying again."}
     finally{working=false}
    }
   }
  }
 }
 draft?.let {raw->ProjectEditor(raw,version,enabled,model,{draft=null},{draft=it},{message="";draft=null})}
}

internal data class ProjectRemoval(val id:String,val title:String,val version:Int,val tasks:Map<String,Int>,val completed:Int,val fence:HermesOwnerFence){
 fun body()=JSONObject().put("projectId",id).put("version",version).put("tasks",JSONArray().also{array->
  tasks.forEach{(key,revision)->array.put(JSONObject().put("id",key).put("version",revision))}
 })
}
internal fun projectRemoval(planner:JSONObject,entry:JSONObject,fence:HermesOwnerFence?):ProjectRemoval?{
 val d=entry.getJSONObject("data")
 val tasks=projectTasks(planner,d).filterNot{it.getJSONObject("data").has("preparationId")||it.getJSONObject("data").optString("source")=="jira"}
 if(fence==null||entry.optBoolean("pending")||tasks.isEmpty()||tasks.any{it.optBoolean("pending")})return null
 return ProjectRemoval(d.getString("id"),d.optString("title"),entry.optInt("version"),
  tasks.associate{it.getJSONObject("data").getString("id") to it.optInt("version")},tasks.count{it.done()},fence)
}
private fun projectTasks(planner:JSONObject,d:JSONObject)=planner.optJSONArray("actions").objects().filter{
 it.getJSONObject("data").optString("projectId")==d.getString("id")
}.sortedBy{it.getJSONObject("data").optString("date")}
private fun JSONObject.done()=getJSONObject("data").optBoolean("completed")
private fun JSONObject.dateOf(field:String)=runCatching{LocalDate.parse(optString(field))}.getOrNull()
private fun LocalDate.shortDay()=format(DateTimeFormatter.ofPattern("EEE, MMM d"))
private val priorities=listOf("Low","Medium","High")
private val statuses=listOf("active","complete","archived")
private val areas=listOf("school","work","personal","club")
private fun String.cap()=replaceFirstChar{it.uppercase()}

@Composable private fun AreaLabel(area:String){
 val c=LocalDccColors.current
 Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
  Box(Modifier.size(8.dp).background(c.area(area),CircleShape))
  Text(area.cap(),style=fig(13,600),color=c.ink)
 }
}
@Composable private fun ProjectProgress(area:String,tasks:List<JSONObject>,detail:Boolean=false){
 val c=LocalDccColors.current
 val done=tasks.count{it.done()}
 val amount=androidx.compose.animation.core.animateFloatAsState(done.toFloat()/tasks.size.coerceAtLeast(1),Motion.move(),label="Project progress")
 Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
  androidx.compose.foundation.Canvas(Modifier.weight(1f).height(if(detail)8.dp else 6.dp)){
   val radius=androidx.compose.ui.geometry.CornerRadius(size.height/2)
   drawRoundRect(c.sf2,cornerRadius=radius)
   drawRoundRect(c.area(area),size=size.copy(width=size.width*amount.value),cornerRadius=radius)
  }
  Text("$done of ${tasks.size}"+if(detail)" done" else "",style=fig(13,600),color=c.mu)
 }
}

@Composable internal fun ProjectList(planner:JSONObject,projects:List<JSONObject>,filter:String,change:(String)->Unit,settings:()->Unit,
 create:()->Unit,enabled:Boolean,open:(String)->Unit,menu:(String)->Unit,today:LocalDate=LocalDate.now(),
 top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),tickets:(()->Unit)?=null){
 val c=LocalDccColors.current
 val shape=RoundedCornerShape(20.dp)
 val active=planner.optJSONArray("projects").objects().count{it.getJSONObject("data").optString("status")=="active"}
 LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){
  item("header"){
   Column {
    TabHeader("Projects","$active active",settings,create,enabled,top)
    Spacer(Modifier.height(4.dp))
    if(tickets!=null){
     Segment(listOf("Projects","Tickets"),0){if(it==1)tickets()}
     Spacer(Modifier.height(16.dp))
    }
    val options=listOf("active","complete","all")
    Segment(options.map{it.cap()},options.indexOf(filter),"project-filter-"){change(options[it])}
   }
  }
  if(projects.isEmpty())item{Text(if(planner.has("projects"))"No projects in this view." else "Projects haven’t loaded yet.",color=c.mu,style=fig(15))}
  items(projects,key={it.getJSONObject("data").getString("id")}){entry->
   val d=entry.getJSONObject("data")
   val id=d.getString("id")
   val tasks=remember(planner,id){projectTasks(planner,d)}
   val area=d.optString("category")
   val deadline=d.dateOf("deadline")
   val days=deadline?.let{java.time.temporal.ChronoUnit.DAYS.between(today,it)}
   Column(Modifier.fillMaxWidth().animateItem(fadeInSpec=null,placementSpec=Motion.move(),fadeOutSpec=Motion.leave()).dccPress(shape){open(id)}.background(c.sf).padding(16.dp,12.dp),Arrangement.spacedBy(8.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     AreaLabel(area)
     Spacer(Modifier.weight(1f))
     Text(when{
      entry.optBoolean("pending")->"Saving…"
      d.optString("status")!="active"->d.optString("status").cap()
      deadline==null->"No due date"
      days==0L->"Due today"
      days==1L->"Due tomorrow"
      days!=null&&days in 2L..30L->"Due in $days days"
      else->"Due "+deadline.format(DateTimeFormatter.ofPattern("MMM d"))
     },style=fig(13),color=c.mu)
     Box(Modifier.size(32.dp).testTag("project-actions-$id").dccPress(CircleShape,enabled&&!entry.optBoolean("pending")){menu(id)},Alignment.Center){Glyph(R.drawable.dcc_more,18,c.mu,"Project actions")}
    }
    Text(d.optString("title"),style=fig(18,700),color=c.ink)
    ProjectProgress(area,tasks)
    tasks.firstOrNull{!it.done()&&!it.getJSONObject("data").optBoolean("dismissed")}?.let{
     Text("Next: "+it.getJSONObject("data").optString("title"),style=fig(14),color=c.mu)
    }
   }
  }
 }
}

@Composable internal fun ProjectActions(d:JSONObject,close:()->Unit,edit:()->Unit,removeAll:(()->Unit)?=null,change:(String)->Unit){
 val status=d.optString("status")
 SheetBody(d.optString("title"),close){
  @Composable fun option(label:String,tag:String,icon:Int,click:()->Unit){
   Row(Modifier.fillMaxWidth().heightIn(min=44.dp).testTag("project-$tag").dccPress(RoundedCornerShape(12.dp),onClick=click),
    Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
    val tint=if(tag=="remove-all")LocalDccColors.current.bad else LocalDccColors.current.ink
    Glyph(icon,20,tint)
    Text(label,style=fig(16,600),color=tint)
   }
  }
  option("Edit","edit",R.drawable.dcc_edit,edit)
  if(status!="complete")option("Mark complete","mark-complete",R.drawable.dcc_check){change("complete")}
  if(status=="complete"||status=="archived")option("Reopen","reopen",R.drawable.dcc_reset){change("active")}
  if(status!="archived")option("Archive","archive",R.drawable.dcc_archive){change("archived")}
  else option("Restore","restore",R.drawable.dcc_reset){change("active")}
  if(removeAll!=null)option("Remove all tasks","remove-all",R.drawable.dcc_trash,removeAll)
  ActionButton("Cancel",Modifier.fillMaxWidth(),false,click=close)
 }
}

@Composable internal fun ProjectDetail(entry:JSONObject,planner:JSONObject,enabled:Boolean,close:()->Unit,edit:()->Unit,menu:()->Unit,
 complete:(JSONObject,Boolean)->Unit,today:LocalDate=LocalDate.now(),top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),feedback:String="",jira:JSONObject=JSONObject(),openTicket:((String,Boolean)->Unit)?=null){
 val c=LocalDccColors.current
 val d=entry.getJSONObject("data")
 val tasks=remember(planner,d){projectTasks(planner,d)}
 val view=LocalView.current
 val area=d.optString("category")
 val mins=d.optInt("remainingMinutes")
 val canEdit=enabled&&!entry.optBoolean("pending")
 Column(Modifier.fillMaxSize().background(c.bg).navigationBarsPadding()){
  Row(Modifier.padding(start=16.dp,end=16.dp,top=maxOf(44.dp,top+12.dp),bottom=12.dp),Arrangement.spacedBy(12.dp)){
   RoundAction(R.drawable.dcc_back,"Back",onClick=close)
   Spacer(Modifier.weight(1f))
   RoundAction(R.drawable.dcc_edit,"Edit project",canEdit,edit)
   RoundAction(R.drawable.dcc_more,"Project actions",canEdit,menu)
  }
  Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp,6.dp),Arrangement.spacedBy(12.dp)){
   AreaLabel(area)
   Text(d.optString("title"),style=DccType.sheet,color=c.ink)
   if(feedback.isNotBlank())Text(feedback,style=fig(14),color=c.mu)
   if(d.optString("description").isNotBlank())Text(d.optString("description"),style=fig(15),color=c.mu)
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
    @Composable fun RowScope.stat(label:String,value:String,weight:Float){
     Column(Modifier.weight(weight).background(c.sf,RoundedCornerShape(20.dp)).padding(10.dp,12.dp)){
      Text(label,color=c.mu,style=fig(13))
      Text(value,color=c.ink,style=fig(15,600))
     }
    }
    stat("Due",d.dateOf("deadline")?.shortDay()?:"None",1f)
    stat("Time estimate","${mins/60} h ${mins%60} min",1.1f)
    stat("Priority",priorities.getOrNull(d.optInt("importance")-1)?:"—",.68f)
   }
   ProjectProgress(area,tasks,true)
   if(tasks.isEmpty())Label("No tasks yet. Ask Hermes to add tasks to this project.")
   val tickets=remember(jira){jira.rows("tickets").associateBy{it.ticketId}}
   fun match(a:JSONObject)=tickets[a.str("jiraSite")+":"+a.str("jiraKey")]
   val groups=tasks.groupBy{when{
    it.done()->"Done"
    it.getJSONObject("data").optString("source")=="jira"->"Open"
    it.getJSONObject("data").dateOf("date")?.isBefore(today.plusDays((8-today.dayOfWeek.value).toLong()))==true->"This week"
    else->"Later"
   }}
   listOf("Open","This week","Later","Done").forEach{group->groups[group]?.let{items->
    val rows=if(group=="Open")items.sortedBy{match(it.getJSONObject("data"))?.str("due")?.jDay()?:LocalDate.MAX} else items
    Column{
     Text(group,color=c.ink,style=fig(17,700))
     rows.forEach{task->
      val a=task.getJSONObject("data")
      key(a.getString("id")){
       if(a.optString("source")=="jira"){
        val uri=androidx.compose.ui.platform.LocalUriHandler.current
        val ticket=a.getString("jiraKey")
        val site=a.getString("jiraSite")
        val saved=match(a)
        fun route(status:Boolean){
         if(openTicket!=null && saved!=null)openTicket("$site:$ticket",status)
         else uri.openUri("https://$site.atlassian.net/browse/$ticket")
        }
        val date=saved?.takeIf{if(task.done())it.group=="done" else it.group!="done" && it.str("due").jDay()!=null}
        val label=date?.dueLabel(today).orEmpty()
        val status=saved?.str("status").orEmpty().ifBlank{a.str("jiraStatus")}
        CheckRow(DayTask(a.getString("id"),a.str("title"),task.done()),enabled,
         {route(true)},{route(false)},detail=if(task.done() && label.isNotEmpty())ticket else listOf(ticket,status).filter{it.isNotBlank()}.joinToString(" · "),
         badge=JiraBadge(ticket,label,date?.tone(c,today,c.mu)?:c.mu))
       }else{
        val origin=if(a.optString("source")=="manual-project"&&a.optString("origin")!="hermes")"Manual" else "Hermes"
        var notes by rememberSaveable{mutableStateOf(false)}
        val date=a.dateOf("date")
        val dismissed=a.optBoolean("dismissed")
        val label=when{date==null->"Unscheduled";task.done()->date.format(DateTimeFormatter.ofPattern("MMM d"));date==today->"Today";else->date.shortDay()}
        CheckRow(DayTask(a.getString("id"),a.optString("title"),task.done(),saving=task.optBoolean("pending")),enabled&&!dismissed,
         {if(!it.completed)view.lightTick();complete(task,!it.completed)},{notes=!notes},detail="$origin · "+label+(if(!task.done())" · ${a.optInt("minutes")} min" else "")+(if(dismissed)" · Dismissed" else ""))
        if(a.optString("notes").isNotBlank())MotionTextButton(onClick={notes=!notes}){Text(if(notes)"Hide notes" else "Task notes")}
        if(notes&&a.optString("notes").isNotBlank())Text(a.optString("notes"),color=c.mu,style=fig(14))
       }
      }
     }
    }
   }}
   if(d.optString("progress").isNotBlank())Text("Progress: "+d.optString("progress"),style=fig(14),color=c.mu)
   val resources=d.optJSONArray("resources").objects()
   if(resources.isNotEmpty())Text("Materials",color=c.ink,style=fig(17,700))
   resources.forEach{r->
    var show by remember{mutableStateOf(false)}
    ActionButton(r.optString("name"),Modifier.fillMaxWidth(),false,icon=R.drawable.dcc_clip){show=!show}
    if(show)Text(r.optString("text"),style=fig(14),color=c.ink)
   }
  }
 }
}
@Composable private fun ProjectEditor(raw:String,version:Int,enabled:Boolean,model:WorkspaceModel?,dismiss:()->Unit,update:(String)->Unit,saved:()->Unit) {
 val d=JSONObject(raw)
 var busy by remember {mutableStateOf(false)}
 var error by rememberSaveable {mutableStateOf("")}
 var minutes by rememberSaveable(d.getString("id")){mutableStateOf(d.optInt("remainingMinutes").toString())}
 val scope=rememberCoroutineScope();val context=LocalContext.current
 fun field(k:String,v:Any){update(JSONObject(raw).put(k,v).toString())}
 val latestRaw by rememberUpdatedState(raw)
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null){busy=true;scope.launch {try{
  val material=withContext(Dispatchers.IO){
   val resolver=context.contentResolver
   val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:"instructions.txt"
   require(name.length<=200 && name.substringAfterLast('.').lowercase() in listOf("pdf","txt","md")){"Choose PDF, TXT or Markdown (name up to 200 characters)."}
   val bytes=resolver.openInputStream(uri)?.use{readProjectMaterial(it,5*1024*1024)}?:error("Could not read file")
   require(bytes.size<=5*1024*1024){"Maximum file size is 5 MB."}
   model!!.projectMaterial(name,Base64.encodeToString(bytes,Base64.NO_WRAP))
  }
  val current=JSONObject(latestRaw);val resources=current.optJSONArray("resources")?.objects().orEmpty()+material
  require(resources.size<=20&&resources.sumOf{it.optString("text").length}<=100000){"Maximum 20 resources / 100,000 characters."}
  update(current.put("resources",JSONArray(resources)).toString());error=""
 }catch(e:Exception){error=e.message?:"Attachment failed"}finally{busy=false}}}}
 val original=rememberSaveable{raw}
 EditorOverlay(false,original!=raw||minutes!=JSONObject(original).optInt("remainingMinutes").toString(),dismiss,busy){close->
  ProjectForm(d,version,minutes,enabled,busy,error,close,::field,{minutes=it},
   {picker.launch(arrayOf("application/pdf","text/plain","text/markdown","text/x-markdown"))}){
   val validation=projectFieldError(d.optString("title"),d.optString("deadline"),minutes)
   if(validation!=null)error=validation else {
    busy=true
    scope.launch{try{model!!.saveProject(JSONObject(raw).put("remainingMinutes",minutes.toInt()),version);saved()}
     catch(e:Exception){error=e.message?:"Save failed. Your draft is retained."}finally{busy=false}}
   }
  }
 }
}

@Composable internal fun ProjectForm(d:JSONObject,version:Int,minutes:String,enabled:Boolean,busy:Boolean,error:String,
 close:()->Unit,field:(String,Any)->Unit,time:(String)->Unit,attach:()->Unit,save:()->Unit){
 val c=LocalDccColors.current
 val context=LocalContext.current
 FullPage(if(version==0)"New project" else "Edit project",close,footer={
  Column{
   if(error.isNotBlank())Text(error,color=c.bad,style=fig(14))
   ActionButton(if(busy)"Saving…" else "Save project",Modifier.fillMaxWidth(),enabled=enabled&&!busy,click=save)
  }
 }){
  DccField("Title",d.optString("title"),enabled=!busy,emphasis=true){field("title",it.take(240))}
  Choices("Category",areas.map{it.cap()},areas.indexOf(d.optString("category")),true){if(!busy)field("category",areas[it])}
  Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
   Column(Modifier.weight(1f),Arrangement.spacedBy(6.dp)){
    Label("Due date")
    val date=d.dateOf("deadline")
    ActionButton(date?.shortDay()?:"Pick date",Modifier.fillMaxWidth(),false,!busy){
     val start=date?:LocalDate.now()
     val picker=android.app.DatePickerDialog(context,{_,y,m,day->field("deadline",LocalDate.of(y,m+1,day).toString())},start.year,start.monthValue-1,start.dayOfMonth)
     picker.setButton(android.content.DialogInterface.BUTTON_NEUTRAL,"Clear"){_,_->field("deadline","")}
     picker.show()
    }
   }
   DccField("Estimate (min)",minutes,Modifier.weight(1f),keyboard=numberKeyboard,enabled=!busy,change=time)
  }
  Column(verticalArrangement=Arrangement.spacedBy(6.dp)){Label("Priority");Segment(priorities,d.optInt("importance")-1){if(!busy)field("importance",it+1)}}
  DccField("Instructions",d.optString("description"),lines=4,enabled=!busy){field("description",it.take(12000))}
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Label("Materials")
   val resources=d.optJSONArray("resources").objects()
   resources.forEachIndexed{i,r->
    Row(Modifier.fillMaxWidth().background(c.sf,RoundedCornerShape(16.dp)).padding(start=12.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
     Glyph(R.drawable.dcc_clip,20,c.ac)
     Text(r.optString("name"),Modifier.weight(1f),style=fig(15),color=c.ink)
     RoundAction(R.drawable.dcc_x,"Remove "+r.optString("name"),!busy){field("resources",JSONArray(resources.filterIndexed{index,_->index!=i}))}
    }
   }
   ActionButton("Attach a file",Modifier.fillMaxWidth(),false,enabled&&!busy,icon=R.drawable.dcc_plus,click=attach)
   Text("PDF, text or Markdown, up to 5 MB",style=fig(13),color=c.mu)
  }
  DccField("Progress notes",d.optString("progress"),placeholder="Where are you with this?",lines=3,enabled=!busy){field("progress",it.take(4000))}
  Column(verticalArrangement=Arrangement.spacedBy(6.dp)){Label("Status");Segment(statuses.map{it.cap()},statuses.indexOf(d.optString("status"))){if(!busy)field("status",statuses[it])}}
 }
}
