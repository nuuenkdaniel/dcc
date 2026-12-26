package online.captnuu.dcc

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import org.json.JSONObject

internal val mailZone=ZoneId.of("America/New_York")
internal fun mailTime(value:String)=runCatching{Instant.parse(value).atZone(mailZone)}.getOrNull()
internal fun JSONObject.starred()=if(!isNull("override"))optBoolean("override") else optJSONObject("analysis")?.optBoolean("important")==true

@Composable internal fun InboxScreen(state:WorkspaceState,onFeedback:(String,Boolean)->Unit,model:WorkspaceModel?,onRefresh:()->Unit={},onSettings:()->Unit={},onMailModal:(Boolean)->Unit={},
 today:LocalDate=LocalDate.now(mailZone),initialSearch:String="",top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding()){
 val c=LocalDccColors.current
 var search by rememberSaveable{mutableStateOf(initialSearch)}
 var account by rememberSaveable{mutableStateOf("all")}
 var important by rememberSaveable{mutableStateOf(false)}
 var filters by rememberSaveable{mutableStateOf(false)}
 var brief by rememberSaveable{mutableStateOf(true)}
 var reading by rememberSaveable{mutableStateOf<String?>(null)}
 val list=rememberLazyListState()
 val unfiltered=remember(state.snapshots["mail"]){workspaceSnapshot(state,"mail")}
 val mail=remember(state.mailList,unfiltered){state.mailList?.let(::JSONObject)?:unfiltered}
 val all=mail.optJSONArray("messages").objects()
 val active=account!="all"||important
 val messages=all.filter{m->
  val d=m.getJSONObject("data")
  (account=="all"||d.optString("account")==account)&&(d.optString("subject")+" "+d.optString("sender")).contains(search,true)&&(!important||m.starred())
 }
 val highlights=mailHighlights(unfiltered,today)
 fun read(id:String){reading=id;onMailModal(true)}
 fun close(){reading=null;onMailModal(false)}
 reading?.let{id->
  val entry=(all+unfiltered.optJSONArray("briefing").objects()).firstOrNull{it.getJSONObject("data").optString("id")==id}
  var pinned by remember(id,model?.hermes?.ownerFence()?.owner){mutableStateOf(entry)}
  if(entry!=null) SideEffect { pinned=entry }
  (entry?:pinned)?.let {
   val msg=mailMessage(it)
   MailReader(if(entry==null)msg.copy(marked=state.confirmedMarks[id]?:msg.marked) else msg,model,state.busy||id in state.marking,if(state.signedIn)onFeedback else null,importanceFailed=state.importanceFailure==id){close()}
  }
 }
 val card=RoundedCornerShape(20.dp)
 var loaded by remember{mutableStateOf(false)}
 SideEffect { if(all.isNotEmpty())loaded=true }
 val filterVisibility = remember { androidx.compose.animation.core.MutableTransitionState(filters) }
 filterVisibility.targetState = filters
 val animateMail=loaded && !list.isScrollInProgress && search.isEmpty()
 LazyColumn(Modifier.fillMaxSize().testTag("inbox-list"),state=list,verticalArrangement=Arrangement.spacedBy(8.dp)){
  item("inbox-header"){
   TabHeader("Inbox",if(mail.has("total"))"${all.size} of ${mail.optInt("total")} messages on this phone" else "${all.size} messages on this phone",onSettings,statusInset=top)
  }
  item("mail-search"){
   Row(Modifier.fillMaxWidth().background(c.sf2,CircleShape).padding(horizontal=12.dp),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
    Glyph(R.drawable.dcc_search,20,c.mu)
    BasicTextField(search,{search=it;model?.resetMailFilter()},modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("mail-search"),
     textStyle=fig(16).copy(color=c.ink),singleLine=true,cursorBrush=androidx.compose.ui.graphics.SolidColor(c.ac),
     keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={model?.loadMoreMail(search,account,important)}),
     decorationBox={inner->Box(contentAlignment=Alignment.CenterStart){if(search.isEmpty())Text("Search email",style=fig(16),color=c.mu);inner()}})
    if(active||search.isNotBlank())Box(Modifier.size(44.dp).dccPress(CircleShape){search="";account="all";important=false;model?.loadMoreMail("","all",false)},Alignment.Center){Glyph(R.drawable.dcc_x,18,c.ink,"Reset")}
    Box(Modifier.size(44.dp).dccPress(CircleShape){filters=!filters},Alignment.Center){Glyph(R.drawable.dcc_filter,18,if(active)c.ac else c.mu,if(active)"Filters · active" else "Filters")}
   }
  }
  if (filters || filterVisibility.currentState || !filterVisibility.isIdle) item("mail-filters"){
   androidx.compose.animation.AnimatedVisibility(visibleState=filterVisibility,
    enter=androidx.compose.animation.expandVertically(Motion.move()),
    exit=androidx.compose.animation.shrinkVertically(Motion.leave())) {
   Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),Arrangement.spacedBy(6.dp)){
     listOf("all","school","work","personal").forEach{a->
      val selectedAccount=account==a
      Row(Modifier.heightIn(min=44.dp).testTag("mail-account-$a").semantics{selected=selectedAccount}.dccPress(CircleShape){account=a;model?.loadMoreMail(search,a,important)}
       .background(if(selectedAccount)c.acs else c.sf).border(1.dp,if(selectedAccount)c.ac else c.ln,CircleShape).padding(horizontal=12.dp),
       Arrangement.spacedBy(6.dp),Alignment.CenterVertically){
       if(a!="all")Box(Modifier.size(8.dp).background(c.area(a),CircleShape))
       Text(a.replaceFirstChar{it.uppercase()},style=fig(14,600),color=if(selectedAccount)c.ac else c.ink)
      }
     }
    }
    Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically){
     Row(Modifier.heightIn(min=44.dp).semantics{toggleableState=androidx.compose.ui.state.ToggleableState(important)}
      .dccPress(CircleShape,role=Role.Checkbox){important=!important;model?.loadMoreMail(search,account,important)}.background(if(important)c.acs else c.sf).padding(horizontal=12.dp),
      Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
      Glyph(R.drawable.dcc_star,18,c.work)
      Text("Important only",color=c.ink,style=fig(14,600))
     }
     MailControls(state,model)
    }
   }
   }
  }
  if(search.isBlank())item("brief"){
   Column(Modifier.fillMaxWidth().background(c.sf,card).padding(16.dp),Arrangement.spacedBy(12.dp)){
    Row(Modifier.fillMaxWidth().dccPress(card){brief=!brief},Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
     Glyph(if(c.dark)R.drawable.dcc_hermes_mark_dark else R.drawable.dcc_hermes_mark_light,24,c.ink)
     Text("Today’s brief",Modifier.weight(1f),style=fig(17,700),color=c.ink)
     Text("${highlights.size} important",style=fig(13,600),color=c.ac)
    }
    androidx.compose.animation.AnimatedVisibility(brief,enter=androidx.compose.animation.expandVertically(Motion.move()),exit=androidx.compose.animation.shrinkVertically(Motion.leave())){
     Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
      if(highlights.isEmpty())Text("No important email loaded for today.",style=fig(14),color=c.mu)
      highlights.forEachIndexed{index,m->
       if(index>0)HorizontalDivider(thickness=1.dp,color=c.ln)
       val msg=mailMessage(m)
       Column(Modifier.fillMaxWidth().dccPress(RectangleShape){read(msg.id)}){
        Text(msg.summary.ifBlank{msg.subject},style=fig(15),color=c.ink)
        Text(msg.sender,style=fig(13,600),color=c.mu)
       }
      }
     }
    }
   }
  }
  if(messages.isEmpty())item{Text("No matching cached messages. Use Search all mail when online.",style=fig(14),color=c.mu)}
  messages.groupBy{mailTime(it.getJSONObject("data").optString("receivedAt"))?.toLocalDate()}.forEach{(day,entries)->
   item("day-$day"){Text(when(day){today->"Today";today.minusDays(1)->"Yesterday";null->"Messages";else->day.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))},Modifier.padding(top=6.dp),style=fig(17,700),color=c.ink)}
   items(entries,key={it.getJSONObject("data").getString("id")}){m->
    val msg=mailMessage(m)
    val time=mailTime(msg.data.optString("receivedAt"))?.format(DateTimeFormatter.ofPattern(if(day==today)"h:mm a" else "EEE",java.util.Locale.US))
    Column(Modifier.fillMaxWidth().then(if(animateMail)Modifier.animateItem(
     fadeInSpec=Motion.move(),placementSpec=Motion.move(),fadeOutSpec=Motion.leave()) else Modifier).testTag("mail-row-${msg.id}").dccPress(card){read(msg.id)}.background(c.sf).padding(14.dp,10.dp),Arrangement.spacedBy(4.dp)){
     Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
      if(m.starred())Glyph(R.drawable.dcc_star,16,c.work)
      Text(msg.sender,Modifier.weight(1f),style=fig(15,600),color=c.ink,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      Text(msg.account.replaceFirstChar{it.uppercase()},style=fig(13,600),color=c.area(msg.account))
      if(time!=null)Text("· $time",style=fig(13),color=c.mu)
     }
     Text(msg.subject,style=fig(15),color=c.ink)
    }
   }
  }
  if(active||search.isNotBlank())item("search-all"){ActionButton("Search all mail",Modifier.fillMaxWidth(),false,state.signedIn&&!state.busy){model?.loadMoreMail(search,account,important)}}
  if(!mail.isNull("nextCursor"))item("older"){ActionButton("Load older messages",Modifier.fillMaxWidth(),false,state.signedIn&&!state.busy){model?.loadMoreMail()}}
 }
}

@Composable internal fun MessageHeading(msg:MailMessage,close:()->Unit,busy:Boolean,feedback:((String,Boolean)->Unit)?,
 today:LocalDate=LocalDate.now(mailZone)){
 val c=LocalDccColors.current
 Column(Modifier.fillMaxWidth().padding(20.dp,8.dp),Arrangement.spacedBy(12.dp)){
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Box(Modifier.size(44.dp).testTag("mail-reader-close").dccPress(CircleShape,onClick=close).background(c.sf),Alignment.Center){
    Glyph(R.drawable.dcc_back,22,c.ink,"Close message")
   }
   Spacer(Modifier.weight(1f))
   if(feedback!=null)Row(Modifier.heightIn(min=44.dp).dccPress(CircleShape,!busy){feedback(msg.id,!msg.marked)}.padding(horizontal=12.dp),
    Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
    Glyph(R.drawable.dcc_star,18,if(msg.marked)c.work else c.mu,if(msg.marked)"Not important" else "Important")
    Text(if(msg.marked)"Marked important" else "Mark important",style=fig(14,600),color=c.ink)
   }
  }
  Text(msg.subject.ifBlank{"Message"},style=DccType.page,color=c.ink,maxLines=2)
  Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
   Box(Modifier.size(44.dp).background(c.acs,CircleShape),Alignment.Center){Text(msg.sender.take(1).uppercase(),color=c.ac,style=fig(18,700))}
   Column(Modifier.weight(1f)){
    Text(msg.sender,color=c.ink,style=fig(15,600),maxLines=1)
    mailTime(msg.data.optString("receivedAt"))?.let{
     Text(it.format(DateTimeFormatter.ofPattern(if(it.toLocalDate()==today)"'Today,' h:mm a" else "MMM d, yyyy h:mm a")),color=c.mu,style=fig(13))
    }
   }
   Text(msg.account.replaceFirstChar{it.uppercase()},color=c.area(msg.account),style=fig(13,600))
  }
  if(msg.summary.isNotBlank())Text(msg.summary,Modifier.fillMaxWidth().background(c.sf,RoundedCornerShape(18.dp)).padding(14.dp),style=fig(15),color=c.ink,maxLines=3)
 }
}
