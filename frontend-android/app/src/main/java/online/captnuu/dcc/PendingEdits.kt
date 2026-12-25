package online.captnuu.dcc
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable fun PendingEdits(state:WorkspaceState,model:WorkspaceModel?){
 var open by remember{mutableStateOf(false)};var discard by remember{mutableStateOf<String?>(null)};var notice by remember{mutableStateOf("")};val scope=rememberCoroutineScope()
 SettingsRow(R.drawable.dcc_edit,"Unsent drafts","${state.legacyDrafts.size} from an older version"){open=true}
 if(open)EditorOverlay(false,false,{open=false}){close->DraftList(state.legacyDrafts,notice,close){discard=it}}
 discard?.let{key->EditorOverlay(true,false,{discard=null}){close->
  SheetBody("Discard unsent edit?",close){
   Text("This removes the retained draft. The server record stays as it is.",style=fig(15))
   ActionButton("Discard",Modifier.fillMaxWidth(),danger=true){scope.launch{try{model?.discardLegacyDraft(key);discard=null}catch(e:Exception){notice=e.message.orEmpty();discard=null}}}
  }
 }}
}

@Composable internal fun DraftList(drafts:List<String>,notice:String,close:()->Unit,discard:(String)->Unit){
 val c=LocalDccColors.current
 FullPage("Unsent drafts",close,back=true){
  Text("These edits were made in an older version and never reached your workspace. Check each one, then save it again or discard it.",style=fig(15),color=c.mu)
  drafts.forEach{raw->
   val entry=remember(raw){JSONObject(raw)}
   val body=entry.getJSONObject("body")
   val data=body.optJSONObject("data")?:body
   val id=entry.getString("key")
   key(id){
    var details by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxWidth().background(c.sf,androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).padding(16.dp),Arrangement.spacedBy(8.dp)){
     Text(data.optString("title"),color=c.ink,style=fig(17,700))
     Label(listOf(body.optString("kind").replaceFirstChar{it.uppercase()},data.optString("date"),entry.optString("error")).filter{it.isNotBlank()}.joinToString(" · "))
     Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
      ActionButton(if(details)"Hide" else "Review",Modifier.weight(1f),false){details=!details}
      ActionButton("Discard",Modifier.weight(1f),false,danger=true){discard(id)}
     }
     androidx.compose.animation.AnimatedVisibility(details,enter=androidx.compose.animation.expandVertically(Motion.move()),exit=androidx.compose.animation.shrinkVertically(Motion.leave())){
      SelectionContainer{Text(body.toString(2),style=fig(14),color=c.ink)}
     }
    }
   }
  }
  if(notice.isNotBlank())Label(notice)
 }
}
