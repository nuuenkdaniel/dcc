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

@Composable internal fun JiraAccounts(data:JSONObject,model:WorkspaceModel?,online:Boolean,close:()->Unit,initial:String="",now:Instant=Instant.now(),
 top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),bottom:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()){
 val c=LocalDccColors.current
 val scope=rememberCoroutineScope()
 val uri=LocalUriHandler.current
 var edit by rememberSaveable{mutableStateOf(initial)}
 var manage by remember{mutableStateOf("")}
 var disconnect by remember{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var message by remember{mutableStateOf("")}
 LaunchedEffect(online){if(online&&model!=null)runCatching{model.jiraRefresh()}.onFailure{message="Jira is temporarily unavailable."}}
 fun change(site:String,body:JSONObject=JSONObject()){
  if(!online||busy||model==null)return
  busy=true;message=""
  scope.launch{
   try{
    val result=model.jira("",body.put("site",site))
    edit="";manage=""
    if(result.has("writable")&&!result.optBoolean("writable"))message="This account can only read."
    model.jiraRefresh()
   }catch(e:Exception){message=when(e.message){"token","permission"->"Check the token and its scopes.";"limited"->"Too many requests. Try again later.";else->"Couldn’t confirm. Check Jira access and try again."}}
   finally{busy=false}
  }
 }
 val sites=data.rows("accounts")
 FullPage("Jira accounts",close,true,top,bottom){
  Column(Modifier.fillMaxWidth().background(c.sf,RoundedCornerShape(20.dp)).padding(20.dp,8.dp)){
   sites.forEachIndexed{i,a->
    if(i>0)Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.ln))
    val site=a.str("site")
    val connected=a.str("synced").isNotBlank()
    val expired=a.str("error")=="token"
    val writable=a.optBoolean("writable")
    val count=data.rows("tickets").count{it.str("site")==site&&it.group!="done"}
    val label=when{!connected->"Connect";expired->"Replace token";!writable->"Allow changes";else->"Manage"}
    Column(Modifier.padding(vertical=14.dp),Arrangement.spacedBy(12.dp)){
     Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
      Box(Modifier.size(12.dp).then(if(a.optBoolean("failed"))Modifier.border(3.dp,c.bad,CircleShape) else Modifier.background(if(connected)c.personal else c.mu,CircleShape)))
      Column{
       Text("$site.atlassian.net",Modifier.lineBox(fig(16,700),16f),color=c.ink,style=fig(16,700))
       val detail=when{
        !connected->"Not connected"
        expired->"Token expired. Showing tickets from "+a.str("synced").shortDate()+"."
        a.optBoolean("failed")->"Jira is temporarily unavailable."
        else->"$count open · synced "+a.str("synced").elapsed(now)+if(writable)"" else " · can read only"
       }
       Text(detail,Modifier.lineBox(fig(14),14f),color=if(expired)c.bad else c.mu,style=fig(14))
      }
     }
     val accent=expired||!connected
     Box(Modifier.heightIn(min=44.dp).dccPress(CircleShape,online&&!busy){if(label=="Manage")manage=site else edit=site}
      .background(if(accent)c.ac else c.sf2).padding(horizontal=16.dp),Alignment.Center){
      Text(label,color=if(accent)c.onac else c.ink,style=fig(14,if(accent)700 else 600))
     }
    }
   }
  }
  sites.find{it.str("site")==edit}?.let{a->key(edit){
   val connected=a.str("synced").isNotBlank()
   var email by remember{mutableStateOf("")}
   var token by remember{mutableStateOf("")}
   Column(Modifier.fillMaxWidth().background(c.sf,RoundedCornerShape(20.dp)).padding(20.dp),Arrangement.spacedBy(16.dp)){
    val title=when{!connected->"Connect ";a.str("error")=="token"||a.optBoolean("writable")->"Replace the token for ";else->"Allow changes for "}
    Text(title+edit,color=c.ink,style=fig(18,700))
    val lines=listOf(buildAnnotatedString{
     withStyle(SpanStyle(color=c.ac,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,textDecoration=androidx.compose.ui.text.style.TextDecoration.Underline)){append("Open Atlassian’s token page")}
     append(" and choose “Create API token with scopes”.")
    },buildAnnotatedString{
     append("Pick Jira, then tick ")
     listOf("read:jira-work","write:jira-work","read:jira-user").forEachIndexed{i,s->
      if(i>0)append(if(i==1)", " else " and ")
      withStyle(SpanStyle(fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)){append(s)}
     };append(".")
    },AnnotatedString("Paste the new token here."))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
     lines.forEachIndexed{i,line->Row{
      Text("${i+1}.",Modifier.width(20.dp),c.ink,style=fig(15,line=22.5f))
      Text(line,if(i==0)Modifier.dccPress(RectangleShape){uri.openUri("https://id.atlassian.com/manage-profile/security/api-tokens")} else Modifier,c.ink,style=fig(15,line=22.5f))
     }}
    }
    if(!connected)DccField("Email",email,keyboard=androidx.compose.foundation.text.KeyboardOptions.Default){email=it}
    DccField("API token",token,placeholder="Paste token",secret=true){token=it}
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
     ActionButton(if(busy)"Checking…" else "Check and save",enabled=online&&!busy){
      if(token.isBlank()||!connected&&email.isBlank())message="Enter the required account details."
      else change(edit,JSONObject().put("token",token).apply{if(!connected)put("email",email)})
     }
     Text("dcc checks that it can read, create and change tickets before replacing the old one.",color=c.mu,style=fig(14,line=21f))
    }
    if(connected&&!a.optBoolean("writable"))ActionButton("Manage",primary=false){manage=edit}
   }
  }}
  if(!online||message.isNotEmpty())Text(if(online)message else "Offline",color=c.mu,style=fig(14))
 }
 if(manage.isNotEmpty())EditorOverlay(true,false,{manage=""}){back->
  SheetBody(manage,back){
   ActionButton("Sync now",Modifier.fillMaxWidth()){change(manage)}
   ActionButton("Replace token",Modifier.fillMaxWidth(),false){edit=manage;manage=""}
   ActionButton("Disconnect",Modifier.fillMaxWidth(),false,danger=true){disconnect=manage;manage=""}
  }
 }
 if(disconnect.isNotEmpty())DecisionSheet("Disconnect Jira","Disconnect $disconnect and remove its imported tickets? DCC projects and manual tasks will stay.","Cancel","Disconnect",{disconnect=""},true){change(disconnect,JSONObject().put("disconnect",true));disconnect=""}
}
