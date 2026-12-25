package online.captnuu.dcc

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject

@Composable fun MailControls(state:WorkspaceState,model:WorkspaceModel?,settings:Boolean=false) {
  // Observe binding changes even when signedIn remains true during account restore.
  val fence=if(state.signedIn)model?.hermes?.state?.collectAsStateWithLifecycle()?.value?.let{model?.hermes?.ownerFence()} else null
  val api:(suspend (String,JSONObject?)->JSONObject)?=if(model!=null&&fence!=null){path,body->model.mailSettingsApi(path,body,fence)} else null
  MailSettingsControls(state,fence?.owner,{fence!=null&&model?.hermes?.isCurrent(fence)==true},api,settings)
}
// Small UI-local draft, not a mail store/outbox. Injectable API is also used by
// synthetic lazy-header regressions; production still uses authenticated readback.
@Composable internal fun MailSettingsControls(state:WorkspaceState,owner:String?,isCurrent:()->Boolean,api:(suspend (String,JSONObject?)->JSONObject)?,settings:Boolean=false) {
  key(owner) {
  var draftOwner by rememberSaveable{mutableStateOf(owner)}
  var open by rememberSaveable{mutableStateOf(false)};var rules by rememberSaveable{mutableStateOf("")}
  var loaded by rememberSaveable{mutableStateOf(false)};var dirty by rememberSaveable{mutableStateOf(false)}
  var revision by rememberSaveable{mutableStateOf(0L)}
  var busy by remember{mutableStateOf(false)};var message by rememberSaveable{mutableStateOf("")};val scope=rememberCoroutineScope()
  // Lazy saveable restoration may outlive a session; never adopt another owner's draft.
  if(draftOwner!=owner){draftOwner=owner;open=false;rules="";loaded=false;dirty=false;revision++;message=""}
  val attached=remember{booleanArrayOf(true)}
  DisposableEffect(Unit){onDispose{attached[0]=false}}
  fun current()=attached[0]&&draftOwner==owner&&isCurrent()
  val openRules:()->Unit={open=true;if(!loaded&&!dirty&&api!=null&&!busy&&current()){
    val started=revision;busy=true
    scope.launch{try{
      val fetched=api("/api/v1/mail/preferences",null).getString("rules")
      if(current()&&revision==started&&!dirty){rules=fetched;loaded=true}
    }catch(e:CancellationException){throw e}
    catch(e:Exception){if(current())message=e.message.orEmpty()}
    finally{if(attached[0]&&draftOwner==owner)busy=false}}
  }}
  if(settings)SettingsRow(R.drawable.dcc_mail,"Mail rules","What counts as important",click=openRules) else MotionTextButton(onClick=openRules){Text("Mail rules",style=fig(14,600),color=LocalDccColors.current.ac)}
 if(open)EditorOverlay(true,false,{open=false},busy){close->
  MailRules(state,rules,loaded&&!busy,message,loaded&&!busy&&state.signedIn&&api!=null,close,
   {rules=it.take(4000);dirty=true;revision++}){
   if(api!=null&&current()){
    val submitted=rules;val started=revision;busy=true
    scope.launch{try{
      api("/api/v1/mail/preferences",JSONObject().put("rules",submitted))
      if(!current())return@launch
      check(api("/api/v1/mail/preferences",null).getString("rules")==submitted){"Could not confirm rules"}
      if(current()&&revision==started&&rules==submitted){dirty=false;message="Rules saved."}
    }catch(e:CancellationException){throw e}
    catch(e:Exception){if(current())message=e.message.orEmpty()}
    finally{if(attached[0]&&draftOwner==owner)busy=false}}
   }
   }
  }
 }
}

@Composable internal fun MailRules(state:WorkspaceState,rules:String,enabled:Boolean,message:String,canSave:Boolean,
 close:()->Unit,edit:(String)->Unit,save:()->Unit){
 val c=LocalDccColors.current
 SheetBody("What counts as important?",close,"Used for the brief and the star"){
  DccField("Your rules, in plain words",rules,lines=4,enabled=enabled,change=edit)
  val accounts=remember(state.snapshots["mail"]){workspaceSnapshot(state,"mail").optJSONArray("accounts").objects()}
  if(accounts.isNotEmpty())Column(verticalArrangement=Arrangement.spacedBy(18.dp)){
   Text("Accounts",color=c.ink,style=fig(17,700))
   accounts.forEach{a->
    val name=a.optString("account")
    val last=a.optString("last_success","Not synced")
    val detail=if(!a.isNull("error"))a.optString("error") else mailTime(last)?.format(java.time.format.DateTimeFormatter.ofPattern("'Synced' h:mm a"))?:last
    Row(Modifier.fillMaxWidth().heightIn(min=28.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
     Text(name.replaceFirstChar{it.uppercase()},Modifier.weight(1f),color=c.area(name),style=fig(15,600))
     Text(detail,Modifier.weight(2f),color=if(a.isNull("error"))c.mu else c.bad,style=fig(13))
    }
   }
  }
  if(message.isNotBlank())Text(message,color=c.mu,style=fig(13))
  ActionButton("Save rules",Modifier.fillMaxWidth(),enabled=canSave,click=save)
 }
}
@Composable fun MailAttachments(message:JSONObject,model:WorkspaceModel?) {
 val context=LocalContext.current;val scope=rememberCoroutineScope();var part by rememberSaveable{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var notice by remember{mutableStateOf("")}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->if(uri!=null&&model!=null){busy=true;scope.launch{try{val bytes=model.attachment(message.getString("id"),part);withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri)?.use{it.write(bytes)}?:error("Cannot write selected file")};notice="Attachment saved."}catch(e:Exception){notice=e.message?:"Download failed"}finally{busy=false}}}}
 val c=LocalDccColors.current
 message.optJSONArray("attachments").objects().forEach{a->
  val shape=RoundedCornerShape(18.dp)
  Row(Modifier.fillMaxWidth().dccPress(shape,model!=null&&!busy){
   part=a.getString("part")
   picker.launch(a.optString("name","attachment").substringAfterLast('/').substringAfterLast('\\'))
  }.background(c.sf).padding(14.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
   Glyph(R.drawable.dcc_clip,22,c.ac)
   Column{
    Text(a.optString("name","Download attachment"),style=fig(15,600),color=c.ink)
    Text("Save to phone",style=fig(13),color=c.mu)
   }
  }
 }
 if(busy)LinearProgressIndicator(Modifier.fillMaxWidth().padding(4.dp));if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
}
