package online.captnuu.dcc

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.time.*
import java.util.UUID

@Composable fun StudyEditor(state:WorkspaceState,event:JSONObject,model:WorkspaceModel,dismiss:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 val existing=state.snapshots["planner"]?.let{JSONObject(it).optJSONArray("preparations").objects()}.orEmpty().firstOrNull {entry->val e=entry.getJSONObject("data").optJSONObject("event");e?.optString("calendarId")==event.optString("calendarId")&&e?.optString("uid")==event.optString("uid")&&e?.optString("recurrenceId","")==event.optString("recurrenceId","")}
 val draftStore=remember{EncryptedSessionStorage(context,"study-"+UUID.nameUUIDFromBytes((event.optString("calendarId")+":"+event.optString("uid")+":"+event.optString("recurrenceId","")).toByteArray())+".enc",strict=true)}
 val restored=remember{runCatching{draftStore.read()?.let{JSONObject(it)}}}
 val base=remember{restored.getOrNull()?.optInt("version")?:existing?.optInt("version")?:0}
 var raw by remember{mutableStateOf((restored.getOrNull()?.optJSONObject("draft")?:existing?.getJSONObject("data")?:JSONObject().put("id",UUID.randomUUID().toString()).put("title",event.optString("title")).put("event",JSONObject().put("id",event.optString("id")).put("calendarId",event.optString("calendarId")).put("uid",event.optString("uid")).put("recurrenceId",event.opt("recurrenceId")?:JSONObject.NULL).put("start",event.optString("start")).put("allDay",event.optBoolean("allDay")).put("title",event.optString("title"))).put("startDate","").put("status","active").put("topics",JSONArray()).put("progress","")).toString())}
 var text by remember{mutableStateOf(restored.getOrNull()?.optString("text").orEmpty())};var session by remember{mutableStateOf("")};var reviewed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var message by remember{mutableStateOf(if(restored.isFailure)"Saved study draft could not be read. Editing is paused." else "")};var file by remember{mutableStateOf("")}
 val data=remember(raw){JSONObject(raw)}
 LaunchedEffect(raw,text){if(restored.isSuccess)try{withContext(Dispatchers.IO){draftStore.write(JSONObject().put("version",base).put("draft",JSONObject(raw)).put("text",text).toString())}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message="Could not persist study draft. Keep this screen open until saved."}}
 val deadline=if(event.optBoolean("allDay"))event.optString("start").take(10) else runCatching{Instant.parse(event.getString("start")).atZone(ZoneId.of("America/New_York")).toLocalDate().toString()}.getOrDefault("")
 fun field(key:String,value:Any){raw=JSONObject(raw).put(key,value).toString();reviewed=false}
 fun run(block:suspend()->Unit){busy=true;scope.launch{try{block()}catch(e:Exception){message=e.message?:"Request failed; draft retained"}finally{busy=false}}}
 fun append(source:String){require(text.length+source.length+1<=100000){"Combined context exceeds 100,000 characters."};text+="\n"+source;reviewed=false}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)run{
  val material=withContext(Dispatchers.IO){val resolver=context.contentResolver;val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:"material.txt";val bytes=resolver.openInputStream(uri)?.use{readProjectMaterial(it,5*1024*1024)}?:error("Cannot read material");name to model.projectMaterial(name,Base64.encodeToString(bytes,Base64.NO_WRAP))}
  append(material.second.getString("text"));file=material.first;message="Material loaded. Review source text before extraction."
 }}
 EditorOverlay(false,false,dismiss,busy){close->
  StudyPage(data,deadline,text,file,session,reviewed,busy,restored.isSuccess,message,close,::field,
   {text=it.take(100000);reviewed=false},{session=it},{reviewed=it},
   {picker.launch(arrayOf("application/pdf","text/plain","text/markdown"))},
   {run{append(model.api("/api/v1/planner/session",JSONObject().put("sessionId",session)).getString("text"))}},
   {next->run{
    val result=model.api("/api/v1/planner/extract",JSONObject().put("title",event.optString("title")).put("text",text))
    field("topics",result.getJSONArray("topics"));field("progress",result.optString("progress"))
    message="Review the proposed topics before saving.";next()
   }},
   {run{
    val start=LocalDate.parse(data.getString("startDate"));require(start<LocalDate.parse(deadline)){"Start before exam day."}
    val topics=data.getJSONArray("topics").objects()
    require(topics.isNotEmpty()&&topics.all{it.optString("title").isNotBlank()&&it.optInt("minutes") in 5..1800}){"Review topic titles and estimates."}
    model.mutate("/api/v1/planner/entity",JSONObject().put("kind","preparation").put("version",base).put("data",data))
    withContext(Dispatchers.IO){draftStore.clear()};dismiss()
   }})
 }
}

@Composable internal fun StudyPage(data:JSONObject,deadline:String,text:String,file:String,session:String,reviewed:Boolean,
 busy:Boolean,writable:Boolean,message:String,close:()->Unit,field:(String,Any)->Unit,source:(String)->Unit,
 sessionChange:(String)->Unit,review:(Boolean)->Unit,upload:()->Unit,load:()->Unit,extract:(()->Unit)->Unit,save:()->Unit,
 today:LocalDate=LocalDate.now()){
 val c=LocalDccColors.current
 val topics=data.optJSONArray("topics").objects()
 val enabled=writable&&!busy
 var stage by remember{mutableIntStateOf(if(topics.isEmpty())0 else 1)}
 var remove by remember{mutableStateOf<String?>(null)}
 var confirm by remember{mutableStateOf(false)}
 val shape=RoundedCornerShape(20.dp)
 val date=runCatching{LocalDate.parse(deadline)}.getOrNull()
 val context=LocalContext.current
 val start=runCatching{LocalDate.parse(data.optString("startDate"))}.getOrNull()
 val minutes=topics.sumOf{it.optInt("minutes")}
 val format=java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d")
 fun pull()=extract{stage=1}
 remove?.let{id->
  DecisionSheet("Remove topic?","This removes the topic and its references from your plan.",
   "Keep","Remove",{remove=null},destructive=true,enabled=enabled){
   field("topics",JSONArray(topics.filter{it.getString("id")!=id}));remove=null
  }
 }
 if(confirm)DecisionSheet("Replace current topics and progress?","The new outline will replace the topics and progress you have entered.",
  "Keep","Replace",{confirm=false},destructive=true,enabled=enabled){confirm=false;pull()}
 FullPage("Prepare for exam",close,true,footer={
  Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
   if(message.isNotBlank())Text(message,color=c.mu,style=fig(13))
   if(stage==0)ActionButton(if(busy)"Working…" else if(text.isBlank())"Enter topics manually" else "Pull out topics",
    Modifier.fillMaxWidth(),enabled=enabled,icon=R.drawable.dcc_book){
    if(text.isBlank())stage=1 else if(topics.isNotEmpty()||data.optString("progress").isNotBlank())confirm=true else pull()
   } else ActionButton(if(busy)"Saving…" else "Save preparation",Modifier.fillMaxWidth(),enabled=enabled&&reviewed,click=save)
  }
 }){
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   listOf("Materials","Topics","Review").forEachIndexed{i,title->
    Column(Modifier.weight(1f).dccPress(RoundedCornerShape(4.dp),!busy){stage=i},verticalArrangement=Arrangement.spacedBy(6.dp)){
     Box(Modifier.fillMaxWidth().height(4.dp).background(if(i<=stage)c.ac else c.ln,shape))
     Text(title,style=fig(13,600),color=if(i==stage)c.ink else c.mu)
    }
   }
  }
  Crossfade(stage==0,animationSpec=Motion.move(),label="Study stage"){materials->
   Column(verticalArrangement=Arrangement.spacedBy(18.dp)){
    if(materials){
     Row(Modifier.fillMaxWidth().background(c.sf,shape).padding(16.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
      if(date!=null)Column(Modifier.sizeIn(minWidth=52.dp,minHeight=52.dp).background(c.sf2,RoundedCornerShape(14.dp)),Arrangement.Center,Alignment.CenterHorizontally){
       Text(date.format(java.time.format.DateTimeFormatter.ofPattern("MMM")),style=fig(12,600),color=c.mu)
       Text(date.dayOfMonth.toString(),style=DccType.page,color=c.ink)
      }
      Column{
       Text(data.optString("title"),style=fig(17,700),color=c.ink)
       val days=date?.let{java.time.temporal.ChronoUnit.DAYS.between(today,it)}
       Text(if(days!=null&&days>0)"$days days away · study ends the day before" else "Study ends before exam day",style=fig(13),color=c.mu)
      }
     }
     Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
      Column(Modifier.weight(1f),Arrangement.spacedBy(6.dp)){
       Text("Start studying",style=fig(13,600),color=c.mu)
       ActionButton(start?.format(format)?:"Pick date",Modifier.fillMaxWidth(),false,enabled,icon=R.drawable.dcc_cal){
        val d=start?:today
        android.app.DatePickerDialog(context,{_,y,m,day->field("startDate",LocalDate.of(y,m+1,day).toString())},d.year,d.monthValue-1,d.dayOfMonth).show()
       }
      }
      Column(Modifier.weight(1f),Arrangement.spacedBy(6.dp)){
       Text("Status",style=fig(13,600),color=c.mu)
       Segment(listOf("Active","Paused"),if(data.optString("status")=="paused")1 else 0){if(enabled)field("status",if(it==0)"active" else "paused")}
      }
     }
     Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text("What should I study from?",style=fig(17,700),color=c.ink)
      if(file.isNotBlank())Row(Modifier.fillMaxWidth().background(c.sf,shape).padding(14.dp,10.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
       Glyph(R.drawable.dcc_clip,22,c.ac,null)
       Column{Text(file,style=fig(15,600),color=c.ink);Text("Text added below",style=fig(13),color=c.mu)}
      }
      ActionButton("Upload PDF, text or Markdown",Modifier.fillMaxWidth(),false,enabled,icon=R.drawable.dcc_plus,click=upload)
     }
     Column{
      DccField("Source text",text,lines=4,enabled=enabled,change=source)
      Text("Check this before pulling topics from it.",color=c.mu,style=fig(13))
     }
     DccField("Hermes session ID (optional)",session,keyboard=androidx.compose.foundation.text.KeyboardOptions.Default,placeholder="Paste an ID to load that chat",enabled=enabled,change=sessionChange)
     if(session.isNotEmpty())ActionButton("Load selected session",primary=false,enabled=enabled&&Regex("^[a-f0-9]{12,64}$").matches(session),click=load)
    }else{
     Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween){
      Text("Topics",style=fig(17,700),color=c.ink)
      Text("${topics.size} topics · ${minutes/60} h ${minutes%60} min",style=fig(13),color=c.mu)
     }
     MovingRows(topics,{it.getString("id")},spacing=18.dp){topic,present->
      val editable=enabled && present
      fun update(k:String,v:Any)=field("topics",JSONArray(topics.map{if(it===topic)JSONObject(it.toString()).put(k,v) else it}))
      var edit by remember{mutableStateOf(topic.optString("title").isBlank())}
      Column(Modifier.fillMaxWidth().animateContentSize(Motion.move()).background(c.sf,shape).padding(14.dp),Arrangement.spacedBy(6.dp)){
       if(edit){
        DccField("Topic",topic.optString("title"),enabled=editable){update("title",it.take(240))}
        DccField("References / definition of done",topic.optString("notes"),lines=3,enabled=editable){update("notes",it.take(4000))}
        DccField("Total minutes (5–1800)",topic.optString("minutes"),keyboard=numberKeyboard,enabled=editable){if(it.isEmpty()||it.toIntOrNull()!=null)update("minutes",it.toIntOrNull()?:"")}
        Row{
         ActionButton("Remove topic",primary=false,enabled=editable,danger=true){remove=topic.getString("id")}
         ActionButton("Done",primary=false){edit=false}
        }
       }else{
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
         Text(topic.optString("title"),Modifier.weight(1f),style=fig(16,600),color=c.ink)
         RoundAction(R.drawable.dcc_edit,"Edit topic",editable){edit=true}
        }
        Text(topic.optString("notes"),style=fig(14),color=c.mu)
        val n=topic.optInt("minutes")
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
         for(delta in listOf(-5,5)){
          if(delta>0)Text("$n min",style=fig(15,600),color=c.ink)
          Box(Modifier.size(44.dp).background(c.sf2,shape).dccPress(shape,editable&&n+delta in 5..1800){update("minutes",n+delta)},Alignment.Center){
           Text(if(delta<0)"−" else "+",style=fig(20),color=c.ink)
          }
         }
         Spacer(Modifier.weight(1f))
         RoundAction(R.drawable.dcc_trash,"Remove topic",editable){remove=topic.getString("id")}
        }
       }
      }
     }
     ActionButton("Add a topic",Modifier.fillMaxWidth(),false,enabled&&topics.size<60,icon=R.drawable.dcc_plus){
      field("topics",JSONArray(topics).put(JSONObject().put("id",UUID.randomUUID().toString()).put("title","").put("notes","").put("minutes",45)))
     }
     DccField("Progress and weak areas",data.optString("progress"),lines=3,enabled=enabled){field("progress",it.take(4000))}
     Box(Modifier.background(c.sf,shape).padding(14.dp,8.dp)){ToggleRow("I’ve reviewed this plan",reviewed,"Topics, times and weak areas",enabled){review(it);stage=if(it)2 else 1}}
    }
   }
  }
 }
}
