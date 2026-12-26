package online.captnuu.dcc

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal fun JSONObject.str(k:String)=if(isNull(k))"" else optString(k)
internal fun JSONObject.rows(k:String)=optJSONArray(k).objects()
internal val JSONObject.ticketId get()=str("site")+":"+str("key")
internal val JSONObject.group get()=str("category").takeIf{it=="done"||it=="indeterminate"}?:"new"
internal fun String.jDay()=runCatching{LocalDate.parse(take(10))}.getOrNull()
internal fun String.shortDate()=jDay()?.format(DateTimeFormatter.ofPattern("MMM d",Locale.US)).orEmpty()
internal fun String.elapsed(now:Instant):String{
 val minutes=runCatching{Duration.between(Instant.parse(this),now).toMinutes()}.getOrNull()?:return shortDate()
 return when{minutes<1->"just now";minutes<60->"$minutes min ago";minutes<1440->"${minutes/60} h ago";else->shortDate()}
}
internal fun JSONObject.dueLabel(today:LocalDate):String{
 val due=str("due")
 return when{
  group=="done"->str("finished").shortDate().let{if(it.isBlank())"" else "Finished $it"}
  due.jDay()==null->"No due date"
  due.jDay()!!<today->"Overdue, "+due.shortDate()
  else->"Due "+due.shortDate()
 }
}
internal fun JSONObject.tone(c:DccColors,today:LocalDate,normal:Color):Color{
 val d=str("due").jDay()?:return normal
 return when{group=="done"->normal;d<today->c.bad;d<=today.plusDays(2)->c.work;else->normal}
}
internal fun List<JSONObject>.ordered(group:String)=filter{it.group==group}.let{rows->
 if(group=="done")rows.sortedByDescending{it.str("finished")} else rows.sortedWith(compareBy<JSONObject>{it.str("due").ifBlank{"z"}}.thenByDescending{it.str("updated")})
}
@Composable internal fun StatusMark(group:String){
 val c=LocalDccColors.current
 val tint=when(group){"done"->c.personal;"indeterminate"->c.ac;else->c.mu}
 Canvas(Modifier.size(12.dp)){
  if(group=="done")drawCircle(tint) else{
   drawCircle(tint,size.width/2-1.dp.toPx(),style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
   if(group=="indeterminate")drawArc(tint,90f,180f,true)
  }
 }
}
@Composable internal fun StatusButton(t:JSONObject,enabled:Boolean,detail:Boolean=false,click:()->Unit){
 val c=LocalDccColors.current
 Row(Modifier.heightIn(min=if(detail)48.dp else 44.dp).dccPress(CircleShape,enabled,label="Status of "+t.str("key")+": "+t.str("status")+". Change",onClick=click)
  .background(if(t.group=="indeterminate")c.acs else c.sf2).padding(horizontal=12.dp),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
  StatusMark(t.group)
  Text(t.str("status"),Modifier.lineBox(fig(14,600),14f),color=if(t.group=="done")c.personal else c.ink,style=fig(14,600))
  Glyph(R.drawable.dcc_down,14,c.mu)
 }
}
internal val jiraGroups=linkedMapOf("indeterminate" to "In progress","new" to "To do","done" to "Done")
internal fun JSONObject.projectId()=str("site")+":"+optJSONObject("project")?.str("id")
@Composable internal fun TicketList(data:JSONObject,online:Boolean,filter:String,select:(String)->Unit,projects:()->Unit,settings:()->Unit,
 open:(JSONObject)->Unit,create:()->Unit,sync:()->Unit,checking:Boolean,change:(JSONObject)->Unit,accounts:()->Unit,
 now:Instant=Instant.now(),today:LocalDate=LocalDate.now(),top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),saving:String=""){
 val c=LocalDccColors.current
 val prefs=LocalContext.current.getSharedPreferences("dcc-ticket-view",0)
 var hide by rememberSaveable{mutableStateOf(prefs.getBoolean("hide",false))}
 val linked=data.rows("accounts").filter{it.str("synced").isNotEmpty()}
 val tickets=data.rows("tickets")
 val oldest=linked.filterNot{it.optBoolean("failed")}.minOfOrNull{it.str("synced")}.orEmpty()
 val subtitle=when{linked.isEmpty()->if(online)"Checking Jira…" else "Offline";checking->"Checking Jira…";!online->"Offline · last synced "+oldest.elapsed(now);else->"${tickets.count{it.group!="done"}} open · Synced "+oldest.elapsed(now)}
 val keys=listOf("")+linked.flatMap{a->a.rows("projects").map{a.str("site")+":"+it.str("id")}}.distinct().filter{id->tickets.any{it.projectId()==id}}
 val chosen=filter.takeIf{it in keys}.orEmpty()
 val rows=tickets.filter{chosen.isEmpty()||it.projectId()==chosen}
 LazyColumn(Modifier.fillMaxSize().testTag("ticket-list"),contentPadding=PaddingValues(bottom=20.dp)){
  item("header"){
   TabHeader("Tickets",subtitle,settings,create,online&&linked.any{it.optBoolean("writable")&&!it.optBoolean("failed")},top,
    createLabel="New ticket",sync={if(online&&!checking)sync()})
   Spacer(Modifier.height(4.dp))
   Segment(listOf("Projects","Tickets"),1){if(it==0)projects()}
  }
  if(linked.isEmpty()&&data.has("accounts"))item{
   Text("Connect Jira to see your tickets here.",Modifier.padding(vertical=16.dp),c.ink,style=fig(16))
   ActionButton("Connect Jira",click=accounts)
  }else if(linked.isNotEmpty()){
   linked.firstOrNull{it.optBoolean("failed")}?.let{a->item{
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth().background(c.bads,RoundedCornerShape(16.dp)).padding(16.dp,8.dp,8.dp,8.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
     Text(a.str("site")+if(a.str("error")=="token")" hasn’t synced since "+a.str("synced").shortDate()+". Its tickets may be out of date." else " is temporarily unavailable.",Modifier.weight(1f),c.ink,style=fig(14))
     Text("Fix",Modifier.dccPress(CircleShape,onClick=accounts).padding(12.dp),c.bad,style=fig(14,700))
    }
   }}
   item("counts"){
    val counts=listOf("done","indeterminate","new").map{k->rows.count{it.group==k}}
    Row(Modifier.padding(top=16.dp).fillMaxWidth(),Arrangement.spacedBy(4.dp)){
     counts.forEachIndexed{i,n->if(n>0)Box(Modifier.weight(n.toFloat()).height(8.dp).background(listOf(c.personal,c.ac,c.ln)[i],CircleShape))}
    }
    Row(Modifier.padding(top=8.dp).fillMaxWidth(),Arrangement.SpaceBetween){
     listOf("done in 14 days","in progress","to do").forEachIndexed{i,v->Text("${counts[i]} $v",color=c.mu,style=fig(13,numbers=true))}
    }
    BoxWithConstraints(Modifier.padding(top=16.dp).fillMaxWidth()){
     val width=maxOf(78.dp,(maxWidth-6.dp*(keys.size-1))/keys.size)
     Row(Modifier.horizontalScroll(rememberScrollState()),Arrangement.spacedBy(6.dp)){
      keys.forEach{id->
       val subset=tickets.filter{id.isEmpty()||it.projectId()==id}
       val active=chosen==id
       Row(Modifier.widthIn(min=width).heightIn(min=44.dp).dccPress(CircleShape){select(id)}
        .background(if(active)c.acs else Color.Transparent).border(1.5.dp,if(active)c.ac else c.ln,CircleShape).padding(horizontal=10.dp),
        Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally),Alignment.CenterVertically){
        Text(if(id.isEmpty())"All" else subset.first().getJSONObject("project").str("key"),color=c.ink,style=fig(14,600,true))
        Text(subset.count{it.group!="done"}.toString(),color=c.mu,style=fig(14,600,true))
       }
      }
     }
    }
   }
   jiraGroups.forEach{(k,title)->
    val group=rows.ordered(k)
    if(group.isNotEmpty()){
     item(k){
      Row(Modifier.padding(top=28.dp).heightIn(min=44.dp).fillMaxWidth(),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
       Text(title,Modifier.semantics{heading()}.lineBox(DccType.section,21f),color=c.ink,style=DccType.section)
       Text(group.size.toString(),color=c.mu,style=fig(15,numbers=true))
       if(k=="done"){
        Text("in the last 14 days",Modifier.weight(1f),c.mu,style=fig(13))
        Text(if(hide)"Show" else "Hide",Modifier.dccPress(CircleShape){hide=!hide;prefs.edit().putBoolean("hide",hide).apply()}.padding(8.dp),c.ac,style=fig(14,600))
       }
      }
     }
     if(k!="done"||!hide)items(group,key={it.ticketId}){t->
      Column(Modifier.animateItem(null,Motion.move(),null).fillMaxWidth().dccPress(RectangleShape){open(t)}){
       Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.ln))
       Text(t.str("title"),Modifier.padding(top=14.dp,bottom=4.dp).lineBox(fig(16,600),16f),if(k=="done")c.mu else c.ink,style=fig(16,600))
       Row(Modifier.fillMaxWidth().padding(bottom=10.dp),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
        Text(buildAnnotatedString{append(t.str("key"));val label=t.dueLabel(today);if(label.isNotBlank()){append(" · ");withStyle(SpanStyle(color=t.tone(c,today,c.mu))){append(label)}}},Modifier.weight(1f),c.mu,style=fig(13,numbers=true))
        StatusButton(t,online&&saving.isBlank()){change(t)}
       }
      }
     }
    }
   }
  }
 }
}
@Composable internal fun TicketDetail(t:JSONObject,close:()->Unit,online:Boolean,change:()->Unit,
 now:Instant=Instant.now(),today:LocalDate=LocalDate.now(),top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
 input:@Composable ()->Unit={}){
 val c=LocalDccColors.current
 val uri=LocalUriHandler.current
 Column(Modifier.fillMaxSize().background(c.bg).imePadding()){
  Row(Modifier.fillMaxWidth().padding(16.dp,maxOf(32.dp,top+6.dp),16.dp,8.dp),Arrangement.SpaceBetween,Alignment.CenterVertically){
   RoundAction(R.drawable.dcc_back,"Back to tickets",onClick=close)
   Row(Modifier.height(44.dp).dccPress(CircleShape){uri.openUri("https://"+t.str("site")+".atlassian.net/browse/"+t.str("key"))},Arrangement.spacedBy(6.dp),Alignment.CenterVertically){
    Text("Open in Jira",color=c.ac,style=fig(14,600));Glyph(R.drawable.dcc_next,14,c.ac)
   }
  }
  Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp,8.dp,20.dp,24.dp),Arrangement.spacedBy(20.dp)){
   Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text(t.str("key")+" · "+t.str("site"),Modifier.lineBox(fig(14),14f),color=c.mu,style=fig(14,numbers=true))
    Text(t.str("title"),Modifier.lineBox(DccType.title(28,30.8f),24f),color=c.ink,style=DccType.title(28,30.8f))
   }
   StatusButton(t,online,true,change)
   val facts=listOf("Due" to t.str("due").shortDate(),"Priority" to t.str("priority"),"Type" to t.str("type"),"Updated" to t.str("updated").elapsed(now)).filter{it.second.isNotBlank()}
   if(facts.isNotEmpty())Column(verticalArrangement=Arrangement.spacedBy(16.dp)){
    facts.chunked(2).forEach{pair->Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(12.dp)){
     pair.forEach{(k,v)->Column(Modifier.weight(1f),Arrangement.spacedBy(4.dp)){
      Text(k,Modifier.lineBox(fig(13),13f),color=c.mu,style=fig(13));Text(v,Modifier.lineBox(fig(15,600),15f),color=if(k=="Due")t.tone(c,today,c.ink) else c.ink,style=fig(15,600))
     }}
    }}
   }
   if(t.str("description").isNotBlank())Text(t.str("description"),color=c.ink,style=fig(16,line=24f))
   Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
    Text("Comments",color=c.ink,style=fig(15,700))
    input()
    t.rows("comments").forEach{comment->
     val d=comment.str("created")
     Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
      Row{Text(comment.str("author"),color=c.ink,style=fig(14,700));Text(" · "+if(d.jDay()==today.minusDays(1))"Yesterday" else d.shortDate(),color=c.mu,style=fig(14))}
      Text(comment.str("text"),color=c.ink,style=fig(15,line=22.5f))
     }
    }
    if(t.optBoolean("older"))Text("Older comments are in Jira",color=c.mu,style=fig(14))
   }
  }
 }
}
internal data class Transition(val row:JSONObject,val move:JSONObject,val values:Map<String,String> = emptyMap()){
 val missing get()=move.rows("fields").firstOrNull{it.str("id") !in values}
}
@Composable internal fun TicketPage(state:WorkspaceState,model:WorkspaceModel?,projects:()->Unit,settings:()->Unit,initial:String,chooseStatus:Boolean=false,opened:()->Unit){
 val raw=state.snapshots["jira"]
 val prefs=LocalContext.current.getSharedPreferences("dcc-ticket-view",0)
 val data by produceState(JSONObject(),raw){value=withContext(Dispatchers.Default){runCatching{JSONObject(raw?:"{}")}.getOrDefault(JSONObject())}}
 var selected by rememberSaveable{mutableStateOf(initial)}
 var info by remember{mutableStateOf<JSONObject?>(null)}
 var filter by rememberSaveable{mutableStateOf("")}
 var checking by remember{mutableStateOf(false)}
 var creating by rememberSaveable{mutableStateOf(false)}
 var editing by rememberSaveable{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
 var accounts by rememberSaveable{mutableStateOf(false)}
 var sheet by remember{mutableStateOf<JSONObject?>(null)}
 var pending by remember{mutableStateOf<Transition?>(null)}
 var saving by remember{mutableStateOf<JSONObject?>(null)}
 var confirmed by remember{mutableStateOf<JSONObject?>(null)}
 var notice by remember{mutableStateOf<TicketNotice?>(null)}
 val online=state.online&&model!=null
 val scope=rememberCoroutineScope()
 suspend fun reload(){runCatching{model?.jiraRefresh()}}
 LaunchedEffect(online){if(online)reload()}
 LaunchedEffect(notice){if(notice?.failed==false){delay(6000);notice=null}}
 val ticket=data.rows("tickets").find{it.ticketId==selected}
 fun can(t:JSONObject)=data.rows("accounts").any{it.str("site")==t.str("site")&&it.optBoolean("writable")&&!it.optBoolean("failed")}
 suspend fun details(t:JSONObject)=model!!.jira("/details?site="+t.str("site")+"&key="+t.str("key"))
 LaunchedEffect(selected,online,ticket){
  info=null
  if(ticket!=null&&online)info=runCatching{details(ticket)}.getOrNull()
 }
 fun options(t:JSONObject){
  if(!online||saving!=null)return
  sheet=t
  if(can(t))scope.launch{
   try{val result=details(t);if(sheet===t)sheet=result}
   catch(e:Exception){if(sheet===t){sheet=null;notice=TicketNotice("Couldn’t load choices.",failed=true)}}
  }
 }
 LaunchedEffect(ticket,chooseStatus){
  if(chooseStatus && ticket!=null && selected==initial){
   opened()
   if(online)options(ticket)
  }
 }
 fun move(change:Transition){
  if(model==null||saving!=null||!model.state.value.online)return
  sheet=null
  if(change.missing!=null){pending=change;return}
  pending=null
  val (row,m,fields)=change
  val body=JSONObject().put("site",row.str("site")).put("key",row.str("key")).put("transition",m.str("id"))
   .put("statusId",row.str("statusId")).put("fields",JSONObject(fields))
  notice=null
  saving=JSONObject(row.toString()).put("category",m.group).put("status","Saving…")
  scope.launch{
   try{
    val result=model.jira("/status",body)
    val latest=result.getJSONObject("ticket")
    confirmed=latest
    val back=result.rows("moves").firstOrNull{it.str("statusId")==row.str("statusId")&&it.rows("fields").isEmpty()}
    notice=TicketNotice(row.str("key")+" moved to "+latest.str("status"),if(back!=null)"Undo" else ""){
     if(back!=null)move(Transition(latest,back))
    }
   }catch(e:Exception){
    notice=when(e.message){
     "changed"->TicketNotice(row.str("key")+" changed in Jira.",failed=true)
     "field","permission","limited"->TicketNotice("Jira didn’t save that. "+row.str("key")+" is still "+row.str("status")+".","Try again",true){move(change)}
     else->TicketNotice(uncertain,failed=true)
    }
   }finally{reload();saving=null}
  }
 }
 val shown=saving?:confirmed
 val snapshot=remember(data,shown){
  if(shown==null)data else JSONObject().put("accounts",data.optJSONArray("accounts")).put("tickets",JSONArray(data.rows("tickets").map{if(it.ticketId==shown.ticketId)shown else it}))
 }
 LaunchedEffect(raw){confirmed=null}
 Box(Modifier.fillMaxSize()){
  TicketList(snapshot,online,filter,{filter=it},projects,settings,{selected=it.ticketId},{creating=true},{
   if(online)scope.launch{
    checking=true
    data.rows("accounts").filter{it.str("synced").isNotBlank()}.forEach{a->runCatching{model?.jira("",JSONObject().put("site",a.str("site")))}}
    reload();checking=false
   }
  },checking,::options,{accounts=true},saving=saving?.ticketId.orEmpty())
  if(ticket==null)notice?.let{Box(Modifier.align(Alignment.BottomCenter)){TicketNoticeBar(it){notice=null}}}
 }
 if(ticket!=null)EditorOverlay(false,false,{selected="";opened()}){close->
  Box(Modifier.fillMaxSize()){
   TicketDetail(shown?.takeIf{it.ticketId==selected}?:info?.takeIf{it.ticketId==selected}?:ticket,close,online&&saving==null,{options(ticket)}){
    key(selected){
     val draft=remember{model?.commentDrafts?.getOrPut(ticket.ticketId){CommentDraft()}?:CommentDraft()}
     TicketComment(online&&can(ticket),draft){text,id->
     try{
      model!!.jira("/comment",JSONObject().put("site",ticket.str("site")).put("key",ticket.str("key")).put("text",text).put("requestId",id))
      draft.clear()
      info=runCatching{details(ticket)}.getOrNull();true
     }catch(e:Exception){notice=TicketNotice(uncertain,failed=true);false}
    }}
   }
   notice?.let{Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()){TicketNoticeBar(it){notice=null}}}
  }
 }
 sheet?.let{t->EditorOverlay(true,false,{sheet=null}){close->
  StatusSheet(t,close,t.has("moves"),!can(t),{sheet=null;accounts=true},{move(Transition(t,it))})
 }}
 pending?.let{step->step.missing?.let{field->EditorOverlay(true,false,{pending=null}){close->
  ReasonSheet(step.row,field,close,{move(step.copy(values=step.values+(field.str("id") to it)))})
 }}}
 if(creating&&model!=null)EditorOverlay(false,editing,{creating=false;editing=false},busy){close->
  NewTicket(data.writableProjects(),filter.ifBlank{prefs.getString("project","").orEmpty()},close,online,{editing=it},{busy=it},model::jira,{result,project->
   prefs.edit().putString("project",project).apply()
   creating=false;editing=false;filter=""
   val t=result.optJSONObject("ticket")
   if(t!=null){
    selected=t.ticketId
    notice=TicketNotice(t.str("key")+" created and assigned to you")
   }else notice=TicketNotice(result.str("created")+if(result.optBoolean("unassigned"))" was created but not assigned." else " was created. Check assignment in Jira.",failed=true)
   scope.launch{reload()}
  })
 }
 if(accounts&&model!=null)EditorOverlay(false,false,{accounts=false}){close->JiraAccounts(data,model,online,close)}
}
