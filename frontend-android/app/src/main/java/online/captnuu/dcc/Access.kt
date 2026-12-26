package online.captnuu.dcc

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*

@Composable internal fun AccessPage(state:WorkspaceState,login:(String,String)->Unit,retry:()->Unit,forget:()->Unit,local:()->Unit){
 val c=LocalDccColors.current
 var username by rememberSaveable{mutableStateOf("")}
 var password by remember{mutableStateOf("")}
 val reconnect=state.restorePending&&!state.restoring
 val enabled=!state.busy&&!state.restoring
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(4.dp,24.dp),Arrangement.spacedBy(24.dp,Alignment.CenterVertically)){
  if(reconnect)Box(Modifier.size(64.dp).background(c.sf,RoundedCornerShape(20.dp)),Alignment.Center){Glyph(R.drawable.dcc_cloud,30,c.ac)}
  else Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
   HermesMark(44)
   Text("dcc",color=c.ink,style=DccType.title(32,32f,700))
  }
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text(if(reconnect)"Can’t reach your workspace" else "Your day, mail and projects in one place",color=c.ink,style=DccType.tab)
   Text(if(reconnect)"You’re still signed in on this phone. Check your connection, then try again." else "Sign in to load your workspace.",color=c.mu,style=fig(15))
  }
  if(!reconnect)Column(verticalArrangement=Arrangement.spacedBy(16.dp)){
   DccField("Username",username,keyboard=androidx.compose.foundation.text.KeyboardOptions.Default,enabled=enabled){username=it}
   DccField("Password",password,enabled=enabled,secret=true){password=it}
  }
  Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
   if(reconnect)ActionButton("Try again",Modifier.fillMaxWidth(),enabled=enabled,icon=R.drawable.dcc_refresh,click=retry)
   else ActionButton(if(state.busy)"Signing in…" else "Sign in",Modifier.fillMaxWidth(),enabled=enabled&&username.isNotBlank()&&password.isNotEmpty()){
    login(username,password);password=""
   }
   Label(if(state.restoring)"Checking saved sign-in…" else "dcc.home.captnuu.online")
   if(!state.restoring&&state.notice.isNotBlank()&&state.notice!="Sign in to connect to your workspace.")Label(state.notice)
   ActionButton(if(reconnect)"Use what’s saved here" else "Use without signing in",Modifier.fillMaxWidth(),false,enabled,click=local)
   if(reconnect)MotionTextButton(onClick=forget,enabled=enabled,modifier=Modifier.align(Alignment.CenterHorizontally)){Text("Forget this sign-in",color=c.bad,style=fig(15,600))}
  }
 }
}

@Composable internal fun SettingsRow(icon:Int,title:String,detail:String="",enabled:Boolean=true,click:(()->Unit)?=null){
 val c=LocalDccColors.current
 Row(Modifier.fillMaxWidth().heightIn(min=56.dp).then(if(click==null)Modifier else Modifier.dccPress(RoundedCornerShape(14.dp),enabled,onClick=click)).padding(14.dp,10.dp),
  Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
  Glyph(icon,22,c.ac)
  Column(Modifier.weight(1f)){
   Text(title,color=c.ink,style=fig(15,600))
   if(detail.isNotEmpty())Label(detail)
  }
  if(click!=null)Glyph(R.drawable.dcc_next,18,c.mu)
 }
}

@Composable internal fun SettingsPage(state:WorkspaceState,model:WorkspaceModel?,close:()->Unit,
 alerts:TimerAlerts=timerAlertState(),initialAppearance:String?=null,update:@Composable ()->Unit={UpdateControl()},signOut:()->Unit){
 val c=LocalDccColors.current
 var permissions by remember{mutableStateOf(false)}
 var jiraAccounts by remember{mutableStateOf(false)}
 var managePush by remember{mutableStateOf(false)}
 val canManagePush=state.signedIn || (state.restorePending && model?.push?.bound==true)
 val shape=RoundedCornerShape(20.dp)
 FullPage("Settings",close,back=true){
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Label("Appearance")
   AppearanceControl(initialAppearance)
  }
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Label("Workspace")
   Column(Modifier.fillMaxWidth().background(c.sf,shape)){
    SettingsRow(R.drawable.dcc_shield,if(state.signedIn)"Signed in" else "Local workspace","dcc.home.captnuu.online · "+state.connectionLabel())
    if(state.signedIn)MailControls(state,model,true)
    if(state.signedIn && model!=null)SettingsRow(R.drawable.dcc_list,"Jira accounts"){jiraAccounts=true}
    if(canManagePush && model!=null)SettingsRow(R.drawable.dcc_bell,"Notifications","Morning summary, Jira assignments and quiet hours"){managePush=true}
    SettingsRow(R.drawable.dcc_bell,"Timer alerts",when{!alerts.notifications->"Notifications are off";!alerts.precise->"Precise alarms are off";else->"On"}){permissions=true}
   }
  }
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Label("Data on this phone")
   Column(Modifier.fillMaxWidth().background(c.sf,shape)){
    TaskBackup()
    if(state.legacyDrafts.isNotEmpty())PendingEdits(state,model)
   }
   Text("The session, confirmed workspace cache, mail bodies, and save receipts are encrypted on this phone. Previous device tasks and exported task backups may be plaintext.",style=fig(13),color=c.mu)
  }
  update()
  ActionButton(if(state.signedIn)"Sign out" else "Sign in",Modifier.fillMaxWidth(),false,danger=state.signedIn,click=signOut)
  Text("Price tracker retired. Stored history is preserved.",color=c.mu,style=fig(13))
 }
 if(jiraAccounts&&model!=null&&state.signedIn)EditorOverlay(false,false,{jiraAccounts=false}){done->
  val raw=state.snapshots["jira"]
  val data by produceState(org.json.JSONObject(),raw){value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default){org.json.JSONObject(raw?:"{}")}}
  JiraAccounts(data,model,state.online,done)
 }
 if(managePush && canManagePush && model!=null)EditorOverlay(true,false,{managePush=false}){PushSettings(model.push,it)}
 if(permissions)EditorOverlay(true,false,{permissions=false}){TimerPermissions(alerts,it)}
}
