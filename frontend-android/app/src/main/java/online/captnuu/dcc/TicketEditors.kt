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

internal data class TicketNotice(val text:String,val action:String="",val failed:Boolean=false,val click:()->Unit={})
@Composable internal fun TicketNoticeBar(notice:TicketNotice,dismiss:()->Unit){
 val c=LocalDccColors.current
 Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp).heightIn(min=52.dp)
  .background(c.ink,RoundedCornerShape(16.dp)).semantics{liveRegion=LiveRegionMode.Polite}
  .padding(start=16.dp,end=8.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
  Text(notice.text,Modifier.weight(1f).dccPress(RectangleShape,label="Dismiss",onClick=dismiss).padding(vertical=8.dp),c.bg,style=fig(15,600))
  if(notice.action.isNotEmpty())Text(notice.action,Modifier.dccPress(CircleShape,onClick=notice.click).padding(12.dp),c.bg,
   style=fig(15,700).copy(textDecoration=androidx.compose.ui.text.style.TextDecoration.Underline))
 }
}

@Composable internal fun StatusSheet(t:JSONObject,close:()->Unit,ready:Boolean,readOnly:Boolean,allow:()->Unit,pick:(JSONObject)->Unit,inset:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()){
 val c=LocalDccColors.current
 val moves=t.rows("moves")
 SheetBody("Change status",close,t.str("key")+" · "+t.str("title"),inset){
  Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
   val order=listOf("new","indeterminate","done")
   (listOf(t)+moves.filter{it.str("statusId")!=t.str("statusId")}).sortedWith(compareBy<JSONObject>{order.indexOf(it.group)}.thenBy{it.str("statusId")}).forEach{option->
    val active=option===t
    Row(Modifier.fillMaxWidth().heightIn(min=44.dp).dccPress(RoundedCornerShape(12.dp),!active&&!readOnly&&ready){pick(option)}
     .background(if(active)c.sf2 else Color.Transparent).padding(horizontal=12.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
     StatusMark(option.group)
     Text(option.str("status"),Modifier.weight(1f),c.ink,style=fig(15,if(active)700 else 500))
     if(active)Glyph(R.drawable.dcc_check,18,c.ac)
    }
   }
   when{
    readOnly->{Text("This account can only read.",color=c.mu,style=fig(13));ActionButton("Allow changes",click=allow)}
    !ready->Text("Loading choices…",color=c.mu,style=fig(13))
    moves.isEmpty()->Text("Jira doesn’t allow a change from here.",color=c.mu,style=fig(13))
   }
  }
 }
}
@Composable internal fun ReasonSheet(t:JSONObject,field:JSONObject,close:()->Unit,pick:(String)->Unit,inset:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()){
 val c=LocalDccColors.current
 val uri=LocalUriHandler.current
 val reason=field.str("id")=="resolution"
 SheetBody(if(reason)"How was it resolved?" else field.str("name"),close,t.str("key")+if(reason)" needs a reason before Jira will close it." else " needs this field.",inset){
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   val options=field.rows("options")
   if(options.isEmpty())ActionButton("Open in Jira"){uri.openUri("https://"+t.str("site")+".atlassian.net/browse/"+t.str("key"))}
   options.forEach{o->Box(Modifier.fillMaxWidth().heightIn(min=48.dp).dccPress(RoundedCornerShape(14.dp)){pick(o.str("id"))}
    .background(c.sf2).padding(horizontal=16.dp),Alignment.CenterStart){Text(o.str("name"),color=c.ink,style=fig(16,600))}}
  }
 }
}
internal class CommentDraft {
 var text by mutableStateOf("")
 var id by mutableStateOf(UUID.randomUUID().toString())
 fun clear(){text="";id=UUID.randomUUID().toString()}
}
@Composable internal fun TicketComment(enabled:Boolean,draft:CommentDraft=remember{CommentDraft()},submit:suspend (String,String)->Boolean){
 val text=draft.text
 var busy by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 val c=LocalDccColors.current
 Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
  BasicTextField(text,{draft.text=it;draft.id=UUID.randomUUID().toString()},Modifier.weight(1f).background(c.sf2,CircleShape).heightIn(min=48.dp).padding(horizontal=16.dp).semantics{contentDescription="Add a comment"},
   keyboardOptions=sentenceKeyboard,enabled=enabled&&!busy,maxLines=5,textStyle=fig(15).copy(color=c.ink),cursorBrush=SolidColor(c.ac),decorationBox={editor->
    Box(contentAlignment=Alignment.CenterStart){if(text.isEmpty())Text("Add a comment",color=c.mu,style=fig(15));editor()}
   })
  Box(Modifier.size(48.dp).dccPress(CircleShape,enabled&&!busy&&text.isNotBlank()){
   busy=true
   scope.launch{try{if(submit(text,draft.id))draft.clear()}finally{busy=false}}
  }.background(c.sf2),Alignment.Center){Glyph(R.drawable.dcc_send,20,if(text.isBlank())c.mu else c.ac,"Post comment to Jira")}
 }
}

internal data class JiraProject(val site:String,val id:String,val key:String){val value get()="$site:$id"}
internal fun JSONObject.writableProjects()=rows("accounts").filter{it.optBoolean("writable")&&!it.optBoolean("failed")}.flatMap{a->
 a.rows("projects").map{JiraProject(a.str("site"),it.str("id"),it.str("key"))}
}
internal const val uncertain="Couldn't confirm. Check the ticket before trying again."
@Composable internal fun NewTicket(projects:List<JiraProject>,selected:String,close:()->Unit,online:Boolean,dirty:(Boolean)->Unit,busy:(Boolean)->Unit,
 call:suspend (String,JSONObject)->JSONObject,created:(JSONObject,String)->Unit,initial:JSONObject?=null,
 top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),bottom:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()){
 val c=LocalDccColors.current
 val context=LocalContext.current
 val uri=LocalUriHandler.current
 val scope=rememberCoroutineScope()
 var project by rememberSaveable{mutableStateOf(selected)}
 val p=projects.find{it.value==project}?:projects.firstOrNull()
 var type by rememberSaveable{mutableStateOf("")}
 var title by rememberSaveable{mutableStateOf("")}
 var values by rememberSaveable{mutableStateOf(android.os.Bundle())}
 val id=rememberSaveable{UUID.randomUUID().toString()}
 var saving by remember{mutableStateOf(false)}
 var message by remember{mutableStateOf("")}
 var meta by remember(p,type,online){mutableStateOf(initial)}
 fun base()=JSONObject().put("site",p?.site).put("project",p?.id).apply{if(type.isNotBlank())put("type",type)}
 LaunchedEffect(p,type,online){
  if(online&&p!=null&&initial==null){
   message=""
   try{meta=call("/form",base())}
   catch(e:Exception){message=if(e.message=="unsupported")"This project needs a field dcc can’t fill in" else "Couldn’t load the Jira form."}
  }
 }
 val fields=meta?.rows("fields").orEmpty()
 fun value(f:JSONObject)=values.getString(f.str("id"))?:f.str("initial")
 fun put(f:JSONObject,v:String){dirty(true);values=android.os.Bundle(values).apply{putString(f.str("id"),v)}}
 val supported=meta!=null&&meta?.optBoolean("unsupported")!=true
 val ready=online&&supported&&!saving&&fields.none{it.optBoolean("required")&&value(it).isBlank()}
 FullPage("New ticket",close,false,top,bottom,footer={
  ActionButton(if(saving)"Creating in Jira…" else "Create ticket",Modifier.fillMaxWidth(),enabled=ready){
   if(title.isBlank()){message="Enter a title.";return@ActionButton}
   val body=base().put("type",meta?.str("type")).put("title",title).put("requestId",id)
    .put("fields",JSONObject().apply{fields.forEach{put(it.str("id"),value(it))}})
   saving=true;busy(true)
   scope.launch{
    try{created(call("/create",body),p!!.value)}
    catch(e:Exception){message=if(e.message=="field")"Check the required fields." else uncertain}
    finally{saving=false;busy(false)}
   }
  }
 }){
  DccField("Title",title,placeholder="What needs doing?",enabled=!saving){title=it;dirty(true)}
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Label("Project")
   BoxWithConstraints(Modifier.fillMaxWidth()){
    val width=maxOf(106.dp,(maxWidth-8.dp*(projects.size-1))/projects.size.coerceAtLeast(1))
    Row(Modifier.horizontalScroll(rememberScrollState()),Arrangement.spacedBy(8.dp)){
     projects.forEach{item->
      val active=item==p
      val shape=RoundedCornerShape(14.dp)
      Column(Modifier.widthIn(min=width).heightIn(min=52.dp).dccPress(shape,!saving){project=item.value;type=""}
       .background(if(active)c.acs else Color.Transparent).border(1.5.dp,if(active)c.ac else c.ln,shape).padding(horizontal=14.dp),Arrangement.Center){
       Text(item.key,color=c.ink,style=fig(15,700,line=18f))
       Text(item.site,color=c.mu,style=fig(12,line=15.6f))
      }
     }
    }
   }
  }
  meta?.let{m->
   val types=m.rows("types")
   Choices("Type",types.map{it.str("name")},types.indexOfFirst{it.str("id")==m.str("type")}){if(!saving)type=types[it].str("id")}
   fields.sortedBy{listOf("description","priority","duedate").indexOf(it.str("id"))}.forEach{f->
    val options=f.rows("options")
    val label=when(f.str("id")){"description"->"Details";"priority"->"Priority";"duedate"->"Due date";else->f.str("name")+" (required by this project)"}
    when{
     options.isNotEmpty()->Choices(label,options.map{it.str("name")},options.indexOfFirst{it.str("id")==value(f)}){if(!saving)put(f,options[it].str("id"))}
     f.str("kind")=="date"->Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
      Label(label)
      Row(Modifier.fillMaxWidth().heightIn(min=48.dp).dccPress(RoundedCornerShape(14.dp),!saving){
       val day=value(f).jDay()?:LocalDate.now()
       val picker=android.app.DatePickerDialog(context,{_,y,m,d->put(f,LocalDate.of(y,m+1,d).toString())},day.year,day.monthValue-1,day.dayOfMonth)
       picker.setButton(android.app.DatePickerDialog.BUTTON_NEUTRAL,"No date"){_,_->put(f,"")};picker.show()
      }.background(c.sf2).padding(horizontal=14.dp),Arrangement.spacedBy(10.dp),Alignment.CenterVertically){
       Glyph(R.drawable.dcc_cal,20,c.ac);Text(value(f).ifBlank{"No date"},color=c.ink,style=fig(15,600))
      }
     }
     else->DccField(label,value(f),placeholder=if(f.optBoolean("required"))"" else "Optional",lines=if(f.str("kind")=="document")3 else 1,enabled=!saving){put(f,it)}
    }
   }
  }
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){Glyph(R.drawable.dcc_check,18,c.personal);Text("Assigned to you",color=c.mu,style=fig(14))}
  if(message.isNotBlank()||meta?.optBoolean("unsupported")==true){
   Text(message.ifBlank{"This project needs a field dcc can’t fill in"},color=c.bad,style=fig(14))
   ActionButton("Open in Jira",primary=false){uri.openUri("https://"+p?.site+".atlassian.net")}
  }
 }
}
