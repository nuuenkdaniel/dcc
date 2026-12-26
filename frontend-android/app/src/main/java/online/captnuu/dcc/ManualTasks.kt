package online.captnuu.dcc

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable internal fun ManualTasks(date:String,model:WorkspaceModel?,planner:JSONObject,onComplete:(JSONObject,Boolean)->Unit,reviewFailed:Boolean,reviewed:()->Unit) {
 val context=LocalContext.current
 val state=model?.state?.collectAsStateWithLifecycle()?.value?:WorkspaceState()
 val prefs=remember(context){context.getSharedPreferences("dcc-local-tasks",0)}
 var revision by remember { mutableIntStateOf(0) }
 DisposableEffect(prefs) {
    val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,_ -> revision++ }
    prefs.registerOnSharedPreferenceChangeListener(listener)
    onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
 }
 val records by produceState(TaskRecords(),revision,state.snapshots["task"],state.pending,state.failedWrite) {
    value=withContext(Dispatchers.IO) {
        val old=prefs.all
        readTasks(state,old["sync-base"] as? String,old["tasks"] as? String,old["sync-base-version"] as? Long)
    }
 }
 val confirmed=records.confirmed
 val tasks=records.rows
 val pendingIds=records.pending
 val online=state.online&&state.snapshots.containsKey("task")&&model!=null
 var title by rememberSaveable(date){mutableStateOf("")}
 if(title.isNotBlank())ProtectEditor()
 var error by rememberSaveable{mutableStateOf("")}
 var editing by rememberSaveable{mutableStateOf<String?>(null)}

 fun find(id:String)=confirmed.find{it.optString("id")==id}
 fun save(task:JSONObject):Boolean{
  return try{
   check(online){"Connect to make changes"}
   model!!.saveManualTask(find(task.getString("id")),normalizeTask(task))
   error=""
   true
  }catch(e:Exception){error=e.message?:"Couldn’t sync this task.";false}
 }
 fun addTask(){
  val clean=title.trim()
  if(clean.isBlank())return
  val task=JSONObject().put("id",UUID.randomUUID().toString()).put("title",clean.take(240)).put("notes","").put("date",date).put("completed",false)
  if(save(task))title=""
 }
 var review by rememberSaveable{mutableStateOf(false)}
 val legacy=records.legacy
 val failed=records.failed
 val day=remember(date,records,planner) {
    dayTasks(java.time.LocalDate.parse(date),tasks,pendingIds,planner)
 }
 var stepId by rememberSaveable { mutableStateOf<String?>(null) }
 val actions=planner.optJSONArray("actions").objects().associateBy { it.getJSONObject("data").optString("id") }
 Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
  TaskList(day,title,{title=it},{addTask()},online,toggle={ row ->
    if(row.planned) actions[row.id]?.let { onComplete(it,!row.completed) }
    else find(row.id)?.let { save(JSONObject(it.toString()).put("completed",!row.completed)) }
  },edit={row ->
    if(online&&row.planned) stepId=row.id else if(online)editing=find(row.id)?.toString()
  },offline=(state.restorePending||state.signedIn&&!state.online)&&state.snapshots.isNotEmpty())
  stepId?.let { actions[it] }?.let { entry ->
   val group=day.groups.firstOrNull{group->group.steps.any{it.id==stepId}}
   PlannedEditor(entry,group?.title.orEmpty(),model){stepId=null}
  }
  if(!online&&!state.signedIn&&!state.restorePending)Text("Connect to make changes",style=MaterialTheme.typography.bodySmall)
  LaunchedEffect(reviewFailed,failed?.optString("id")){if(reviewFailed && failed!=null){editing=failed.toString();reviewed()}}
  if(legacy.isNotEmpty()||records.localDeletes>0){
   MotionTextButton(onClick={review=!review}){Text("Review previous device tasks")}
   if(review && records.localDeletes>0) Text("${records.localDeletes} deleted on this device. Server copies are unchanged.")
   if(review)legacy.forEach{task->
    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
     Text(task.optString("title"),modifier=Modifier.weight(1f))
     MotionTextButton(onClick={editing=task.toString()},enabled=online){Text("Review")}
    }
   }
  }
  if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)
  editing?.let { value ->
   val original=rememberSaveable{value}
   val draft=remember(value){JSONObject(value)}
   EditorOverlay(true,value!=original,{editing=null}) { close ->
    TaskSheet(draft.form(),{form->
     editing=JSONObject(value).put("title",form.title).put("notes",form.notes).put("date",form.date).put("important",form.important).toString()
    },close,{remove->
     val submitted=JSONObject(value)
     if(remove)submitted.put("deleted",true)
     if(save(submitted))editing=null
    },online,error=error)
   }
  }
 }
}

private data class TaskRecords(
 val confirmed:List<JSONObject> = emptyList(), val rows:List<JSONObject> = emptyList(),
 val pending:Set<String> = emptySet(), val legacy:List<JSONObject> = emptyList(),
 val localDeletes:Int = 0, val failed:JSONObject? = null
)

private fun readTasks(state:WorkspaceState, baseRaw:String?, localRaw:String?, revision:Long?):TaskRecords {
 val snapshot=state.snapshots["task"]?.let(::JSONObject)
 val confirmed=snapshot?.optJSONObject("data")?.optJSONArray("tasks").objects()
 val pending=state.pending.mapNotNull{raw->JSONObject(raw).takeIf{it.optString("kind")=="task"}?.optJSONObject("body")?.optJSONObject("task")}
 val pendingIds=pending.map{it.optString("id")}.toSet()
 val remote=confirmed.associateBy{it.optString("id")}
 fun parse(raw:String?)=runCatching { JSONArray(raw?:"[]").objects() }.getOrDefault(emptyList())
 val base=parse(baseRaw).associateBy{it.optString("id")}
 val local=parse(localRaw)
 // Only suppress a row when all three records agree except for the local deletion.
 // Do not send deletes, alter the server snapshot or replace the stored drafts.
 val hidden=local.filter { it.optBoolean("deleted") && revision!=null && revision==snapshot?.optLong("version") }
    .filter { task ->
        val id=task.optString("id")
        val original=base[id] ?: return@filter false
        val current=remote[id] ?: return@filter false
        val restored=JSONObject(task.toString()).put("deleted",false)
        id !in pendingIds && containsSubmitted(original,restored) && containsSubmitted(restored,original) &&
            containsSubmitted(original,current) && containsSubmitted(current,original)
    }.map{it.optString("id")}.toSet()
 val legacy=local.filter { task ->
    val id=task.optString("id")
    !task.optBoolean("deleted") && task.toString()!=base[id]?.toString() && !containsSubmitted(remote[id],task)
 }
 val rows=(confirmed+pending).associateBy{it.optString("id")}.filterKeys{it !in hidden}.values.toList()
 val failed=state.failedWrite?.let(::JSONObject)?.takeIf{it.optString("kind")=="task"}?.optJSONObject("body")?.optJSONObject("task")
 return TaskRecords(confirmed,rows,pendingIds,legacy,hidden.size,failed)
}
