package online.captnuu.dcc

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.JSONObject

@Composable internal fun HermesMark(size:Int){
 val c=LocalDccColors.current
 Icon(androidx.compose.ui.res.painterResource(if(c.dark)R.drawable.dcc_hermes_mark_dark else R.drawable.dcc_hermes_mark_light),null,Modifier.size(size.dp),tint=Color.Unspecified)
}
@Composable internal fun ChatHeader(close:()->Unit,actions:@Composable ()->Unit){
 val c=LocalDccColors.current
 Row(Modifier.fillMaxWidth().padding(16.dp,8.dp),Arrangement.spacedBy(10.dp),Alignment.CenterVertically){
  HermesMark(30)
  Text("Hermes",style=DccType.sheet,color=c.ink,modifier=Modifier.weight(1f))
  actions()
  Box(Modifier.size(48.dp).testTag("hermes-chat-close").dccPress(CircleShape,onClick=close).background(c.sf),Alignment.Center){Glyph(R.drawable.dcc_x,22,c.ink,"Close chat")}
 }
}
@Composable internal fun NewChat(suggest:(String)->Unit){
 val c=LocalDccColors.current
 Column(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp)){
  HermesMark(64)
  Text("What can I help with?",Modifier.padding(vertical=12.dp),style=DccType.title(28,30.8f),color=c.ink)
  listOf("What should I do first today?","Add an event to my calendar","Break a project into steps").forEach{prompt->
   Row(Modifier.fillMaxWidth().heightIn(min=52.dp).dccPress(RoundedCornerShape(16.dp)){suggest(prompt)}.background(c.sf).padding(horizontal=16.dp),
    Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
    Text(prompt,Modifier.weight(1f),style=fig(15,600),color=c.ink)
    Glyph(R.drawable.dcc_next,18,c.mu)
   }
  }
 }
}
@Composable internal fun ChatSend(canSend:Boolean,send:()->Unit){
 val c=LocalDccColors.current
 Box(Modifier.size(48.dp).testTag("hermes-chat-send").dccPress(CircleShape,canSend,onClick=send).background(if(canSend)c.ac else c.sf2),Alignment.Center){
  Glyph(R.drawable.dcc_send,22,if(canSend)c.onac else c.mu,"Send")
 }
}
@Composable internal fun ChatField(value:TextFieldValue,change:(TextFieldValue)->Unit,modifier:Modifier,short:Boolean,answer:Boolean,send:()->Unit){
 val c=LocalDccColors.current
 val label=if(answer)"Answer Hermes" else "Hermes"
 BasicTextField(value,change,modifier=modifier.then(if(short)Modifier.height(48.dp) else Modifier)
  .background(c.sf2,RoundedCornerShape(24.dp)).semantics{contentDescription=label},singleLine=false,maxLines=if(short)1 else 4,
  textStyle=fig(16).copy(color=c.ink),cursorBrush=SolidColor(c.ac),keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
  keyboardActions=KeyboardActions(onSend={send()}),decorationBox={editor->
   Box(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=if(short)0.dp else 8.dp).heightIn(min=if(short)48.dp else 32.dp),Alignment.CenterStart){
    if(value.text.isEmpty())Text(if(answer)label else "Message Hermes",style=fig(16),color=c.mu)
    editor()
   }
  })
}

internal fun chatReceipts(state:HermesState):List<JSONObject> =
 (listOfNotNull(state.receipt)+(state.timeline+state.archive+state.legacyTimeline).asReversed().mapNotNull{it.receipt})
 .distinct().mapNotNull{runCatching{JSONObject(it)}.getOrNull()}.distinctBy{it.optString("key")}

private fun readableField(value:Any?):String{
 val raw=value?.toString()?:"—"
 return mailTime(raw)?.format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))
  ?:runCatching{LocalDate.parse(raw).format(DateTimeFormatter.ofPattern("EEE, MMM d"))}.getOrDefault(raw)
}
private fun targetDetail(target:JSONObject):String{
 val after=target.optJSONObject("after")
 val start=mailTime(after?.optString("start").orEmpty())
 val end=mailTime(after?.optString("end").orEmpty())
 if(start==null)return readableField(target.optString("date"))
 val day=if(start.toLocalDate()==LocalDate.now(mailZone))"Today" else start.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
 val clock=DateTimeFormatter.ofPattern("h:mm a")
 return "$day, "+start.format(clock)+if(end==null)"" else "–"+end.format(if(end.toLocalDate()==start.toLocalDate())clock else DateTimeFormatter.ofPattern("MMM d, h:mm a"))
}

// Provider acceptance is final even if the local calendar cache is behind.
// A stored snapshot_pending flag is not a running network request.
internal fun JSONObject.calendarSaved()=optString("kind")=="calendar-mutation" &&
 optString("state")=="saved" && optString("verification")=="snapshot_pending"

internal fun JSONObject.chatTargetStatus():String=when{
 calendarSaved()->"Saved"
 optString("state")=="applied"&&optString("verification")=="verified"->
  if(optString("action").contains("delete",ignoreCase=true))"Deleted" else "Saved"
 optString("state")=="ok"&&optString("action")=="read"&&optString("verification")=="verified"->""
 optString("state") in setOf("conflict","rejected")->"Not saved"
 else->"Not confirmed"
}

internal fun chatCheckMessage(check:HermesReceiptCheck,receipt:JSONObject?):String {
 val targets=receipt?.optJSONArray("targets").objects()
 if(check==HermesReceiptCheck.PARTIAL && targets.isNotEmpty() && targets.all{it.chatTargetStatus() in setOf("Saved","Deleted")})
  return "The changes shown were saved."
 if(check==HermesReceiptCheck.UNCONFIRMED && targets.isNotEmpty() && targets.all{it.calendarSaved()})
  return "Calendar changes shown were saved. Refresh Calendar to see the latest events."
 return check.message
}

@Composable internal fun ChatTarget(target:JSONObject,log:Boolean=false){
 val c=LocalDccColors.current
 val status=target.chatTargetStatus()
 val deleted=target.optString("action").lowercase().contains("delete")
 val kind=target.optString("kind")
 val before=target.optJSONObject("before")
 val after=target.optJSONObject("after")
 Column(Modifier.fillMaxWidth().background(c.sf,RoundedCornerShape(16.dp)).padding(12.dp),Arrangement.spacedBy(8.dp)){
  Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
   Box(Modifier.size(40.dp).background(c.sf2,RoundedCornerShape(14.dp)),Alignment.Center){
    Glyph(when{deleted->R.drawable.dcc_trash;kind.contains("event")||kind=="calendar-mutation"->R.drawable.dcc_cal;kind.contains("project")->R.drawable.dcc_folder;else->R.drawable.dcc_check},20,c.mu)
   }
   Column(Modifier.weight(1f)){
    Text(if(target.calendarSaved())"Calendar change" else target.optString("title").ifBlank{kind},style=fig(15,600),color=c.ink)
    if(!log&&!target.calendarSaved()&&targetDetail(target).isNotBlank())Text(targetDetail(target),style=fig(13),color=c.mu)
   }
   if(status.isNotEmpty())Text(status,style=fig(13,600),color=if(status=="Saved"||status=="Deleted")c.personal else c.mu)
  }
  if(log){
   val fields=(before?.keys()?.asSequence()?.toList().orEmpty()+after?.keys()?.asSequence()?.toList().orEmpty()).distinct()
   if(fields.isEmpty())Text(listOf(target.optString("action"),targetDetail(target)).filter{it.isNotBlank()}.joinToString(" · "),style=fig(14),color=c.mu)
   fields.forEach{field->
    val from=before?.opt(field)
    val to=after?.opt(field)
    if(from!=to)Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp)){
     Text(field.replaceFirstChar{it.uppercase()},Modifier.weight(1f),style=fig(14),color=c.mu)
     Text("${readableField(from)} → ${readableField(to)}",Modifier.weight(2f),style=fig(14),color=c.ink)
    }
   }
  }
 }
}
@Composable internal fun ChatLog(state:HermesState,close:()->Unit){
 val receipts=remember(state){chatReceipts(state)}
 FullPage("What Hermes changed",close,back=true){
  receipts.forEach{r->
   val targets=r.optJSONArray("targets").objects()
   if(targets.isEmpty())Text(r.optString("line"),style=fig(15),color=LocalDccColors.current.ink)
   targets.forEach{ChatTarget(it,true)}
  }
  (state.legacyTimeline+state.timeline.filter{it.kind=="receipt"}).filter{e->receipts.none{it.optString("key")==e.turnKey}}.forEach{HermesChatBubble(it,state)}
 }
}
@Composable internal fun ChatClear(close:()->Unit,clear:()->Unit){
 SheetBody("Start a new conversation?",close){
  Text("This clears the chat saved on this phone. Your tasks and calendar stay as they are.",style=fig(15),color=LocalDccColors.current.ink)
  Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
   ActionButton("Keep chat",Modifier.weight(1f),false,click=close)
   ActionButton("Clear chat",Modifier.weight(1f),click=clear)
  }
 }
}
@Composable internal fun ChatMenu(state:HermesState,dismiss:(String)->Unit,read:()->Unit,close:()->Unit,clear:()->Unit,recover:()->Unit,log:()->Unit,
 progress:Animatable<Float, androidx.compose.animation.core.AnimationVector1D> = remember { Animatable(0f) },
 closing:Boolean=false){
 val c=LocalDccColors.current
 val scope=rememberCoroutineScope()
 var height by remember{mutableFloatStateOf(1f)}
 LaunchedEffect(Unit){progress.animateTo(1f,Motion.move(Motion.Enter))}
 val drag=rememberDraggableState{dy->scope.launch{progress.snapTo((progress.value-dy/height).coerceIn(0f,1f))}}
 Column(Modifier.fillMaxWidth().onSizeChanged{height=it.height.coerceAtLeast(1).toFloat()}.graphicsLayer{translationY=size.height*(1f-progress.value)}
  .draggable(drag,Orientation.Vertical,enabled=!closing,onDragStopped={if(progress.value<.7f||it>height)dismiss("popup") else progress.animateTo(1f,Motion.settle())})
  .background(c.sf,RoundedCornerShape(topStart=28.dp,topEnd=28.dp))
  .verticalScroll(rememberScrollState()).testTag("hermes-chat-actions-list").padding(20.dp,12.dp),Arrangement.spacedBy(6.dp)){
  Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp,4.dp).background(c.ln,CircleShape))
  Row(verticalAlignment=Alignment.CenterVertically){
   Text("Conversation",Modifier.weight(1f),style=DccType.sheet,color=c.ink)
   RoundAction(R.drawable.dcc_x,"Close menu"){dismiss("popup")}
  }
  @Composable fun option(icon:Int,label:String,reason:String,enabled:Boolean=true,action:()->Unit){
   Row(Modifier.fillMaxWidth().heightIn(min=48.dp).dccPress(RoundedCornerShape(12.dp),enabled&&!closing){dismiss(reason);action()},
    Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
    Glyph(icon,22,c.mu)
    Text(label,style=fig(16,600),color=if(enabled)c.ink else c.mu)
   }
  }
  if(!state.conversationFirst)option(R.drawable.dcc_refresh,"Check receipt","receipt",!state.receiptChecking,read)
  option(R.drawable.dcc_plus,"New conversation","new",state.storageReady&&!state.busy&&state.rootKey==null,clear)
  if(state.legacyTimeline.isNotEmpty()||state.timeline.any{it.kind=="receipt"||it.receipt!=null}||state.receipt!=null||state.archive.any{it.receipt!=null})
   option(R.drawable.dcc_list,"What Hermes changed","legacy",action=log)
  if(state.conversationFirst&&state.submitted!=null)option(R.drawable.dcc_refresh,"Check the last save","receipt",!state.receiptChecking,read)
  if(!state.conversationFirst&&state.rootKey!=null)option(R.drawable.dcc_x,"Close unresolved request","close-request",state.storageReady&&!state.busy,close)
  if(state.canRecoverSeparately)option(R.drawable.dcc_plus,"Start separate local chat","recover",action=recover)
  ActionButton("Cancel",Modifier.fillMaxWidth(),false){dismiss("popup")}
 }
}
