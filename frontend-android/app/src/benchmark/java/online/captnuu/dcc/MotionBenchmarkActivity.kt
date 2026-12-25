package online.captnuu.dcc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

// Offline, separate application id. Exercise production composables with deterministic local data.
class MotionBenchmarkActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  enableEdgeToEdge()
  val messages=JSONArray()
  repeat(45){i->
   val data=JSONObject().put("id","$i").put("sender",listOf("City Library","Engineering team","Registrar’s Office")[i%3])
    .put("subject",listOf("Your hold is ready","Agenda for today’s sync","Transcript request")[i%3])
    .put("account",listOf("personal","work","school")[i%3]).put("receivedAt",java.time.Instant.now().toString())
   messages.put(JSONObject().put("data",data))
  }
  val workspace=WorkspaceState(signedIn=true,online=true,snapshots=mapOf("mail" to JSONObject().put("messages",messages).toString()))
  setContent{
   DccTheme(true){
    var tab by remember{mutableStateOf(Destination.Today)}
    var day by remember{mutableStateOf(LocalDate.of(2026,12,3))}
    var month by remember{mutableStateOf(false)}
    var done by remember{mutableStateOf(setOf<String>())}
    var edit by remember{mutableStateOf<DayTask?>(null)}
    val list=rememberLazyListState()
    Column(Modifier.fillMaxSize().background(LocalDccColors.current.bg)){
     Box(Modifier.weight(1f).padding(horizontal=20.dp)){
      TabBody(tab){active->
       when(active){
        Destination.Today->TodayPage(day,month,emptyMap(),{date->
         if(date.dayOfMonth==3)listOf(Appointment("a","Team sync","9:00","9:30","Work")) else listOf(Appointment("b","Linear algebra","11:00","12:00","School"))
        },list,{},{day=it},{month=it},null,{},{}){date->
         val names=listOf("Return the library book","Pick up the package","Review lecture notes","Write scheduler tests","Send meeting notes","Book the van")
         val tasks=List(24){i->
          val id="$date-$i"
          DayTask(id,names[(i+date.dayOfMonth-3).mod(names.size)],id in done)
         }
         TaskList(DayTasks(tasks,emptyList()),"",{},{},true,{row->done=if(row.completed)done-row.id else done+row.id},{edit=it})
        }
        Destination.Inbox->InboxScreen(workspace,{_,_->},null)
        Destination.Focus->FocusBody(TimerState(),TimerAlerts(true,false),{},{},{},{},{})
        Destination.Projects->ProjectPage(workspace,null,{},{_,_->})
       }
      }
     }
     TabBar(tab,{tab=it}){
      Box(Modifier.padding(start=14.dp,end=14.dp,top=12.dp,bottom=6.dp)){
       var draft by remember{mutableStateOf("")}
       HermesComposer(HermesState(draft=draft,available=true,historyReady=true,chatVersion=1),{draft=it},{},{},{},modifier=Modifier.fillMaxWidth(),docked=true)
      }
     }
    }
    edit?.let{task->
     var form by remember{mutableStateOf(TaskForm(task.title,"",day.toString(),false,task.completed))}
     EditorOverlay(true,form.title!=task.title,{edit=null}){close->TaskSheet(form,{form=it},close,{edit=null},true,today=day)}
    }
   }
  }
 }
}
