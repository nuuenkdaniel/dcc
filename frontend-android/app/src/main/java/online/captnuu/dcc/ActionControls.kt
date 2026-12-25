package online.captnuu.dcc

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate

internal data class TaskForm(val title:String,val notes:String,val date:String,val important:Boolean,
    val completed:Boolean=false,val feedback:String="",val minutes:Int?=null,val study:Boolean=false)

internal fun JSONObject.form(planned:Boolean=false)=TaskForm(optString("title"),optString("notes"),optString("date"),
    optBoolean("important"),optBoolean("completed"),optString("feedback"),if(planned)optInt("minutes")else null,optString("preparationId").isNotBlank())

@Composable internal fun TaskSheet(form:TaskForm,change:(TaskForm)->Unit,close:()->Unit,save:(Boolean)->Unit,
    enabled:Boolean,heading:String="Edit task",subtitle:String="",error:String="",today:LocalDate=LocalDate.now(),
    inset:Dp=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()){
    val context=LocalContext.current
    val c=LocalDccColors.current
    val step=form.minutes!=null
    var removing by remember { mutableStateOf(false) }
    if(removing) DecisionSheet(
        if(step)"Dismiss this step?" else "Delete this task?",
        form.title.ifBlank { if(step)"This step will leave your plan." else "This task will leave your list." },
        if(step)"Keep step" else "Keep task", if(step)"Dismiss" else "Delete task",
        {removing=false}, destructive=true, enabled=enabled
    ){removing=false;save(true)}
    SheetBody(heading,close,subtitle,inset,action=if(!step)null else ({
        Box(Modifier.size(44.dp).dccPress(androidx.compose.foundation.shape.CircleShape){change(form.copy(important=!form.important))},androidx.compose.ui.Alignment.Center){
            Glyph(R.drawable.dcc_star,20,if(form.important)c.work else c.mu,if(form.important)"Remove importance" else "Mark important")
        }
    })){
        if(step){
            ToggleRow("Done",form.completed,"${form.minutes} min planned"){change(form.copy(completed=it))}
            if(form.study&&form.completed)Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                val values=listOf("comfortable","review")
                Choices("How did it go?",listOf("Comfortable","Needs review"),values.indexOf(form.feedback)){change(form.copy(feedback=values[it]))}
                Text("Saved as feedback for the next plan.",color=c.mu,style=fig(13))
            }
        }
        DccField("Title",form.title){change(form.copy(title=it.take(240)))}
        DccField("Notes",form.notes,placeholder="Add a note",lines=2){change(form.copy(notes=it.take(4000)))}
        if(!step){
            val days=listOf(today,today.plusDays(1),today.plusWeeks(1))
            val selected=runCatching{LocalDate.parse(form.date)}.getOrNull()
            val active=days.indexOf(selected)
            Choices("When",listOf("Today","Tomorrow","Next week",if(active<0&&selected!=null)selected.label("MMM d, yyyy") else "Pick a date"),
                if(active<0)3 else active){i->
                if(i<3)change(form.copy(date=days[i].toString()))
                else {
                    val initial=selected?:today
                    DatePickerDialog(context,{_,year,month,day->change(form.copy(date=LocalDate.of(year,month+1,day).toString()))},
                        initial.year,initial.monthValue-1,initial.dayOfMonth).show()
                }
            }
        }
        if(!step)ToggleRow("Important",form.important,if(step)"" else "Stays at the top of the day"){change(form.copy(important=it))}
        if(error.isNotEmpty())Text(error,color=c.bad,style=fig(14))
        Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp)){
            ActionButton(if(step)"Dismiss step" else "Delete",primary=false,enabled=enabled,danger=!step,icon=if(step)null else R.drawable.dcc_trash){removing=true}
            ActionButton("Save",Modifier.weight(1f),enabled=enabled&&form.title.isNotBlank()&&(step||runCatching{LocalDate.parse(form.date)}.isSuccess)){save(false)}
        }
    }
}

@Composable internal fun PlannedEditor(entry:JSONObject,group:String,model:WorkspaceModel?,dismiss:()->Unit){
    val original=rememberSaveable{entry.getJSONObject("data").toString()}
    val version=rememberSaveable{entry.getInt("version")}
    var raw by rememberSaveable{mutableStateOf(original)}
    val data=remember(raw){JSONObject(raw)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    EditorOverlay(true,raw!=original,dismiss,busy){close->
        TaskSheet(data.form(true),{f->
            val next=JSONObject(raw).put("title",f.title).put("notes",f.notes).put("important",f.important).put("completed",f.completed)
            if(f.feedback.isNotEmpty())next.put("feedback",f.feedback)
            raw=next.toString()
        },close,{remove->
            busy=true
            scope.launch {
                try{
                    val edited=JSONObject(raw).put("dismissed",remove)
                    model!!.mutate("/api/v1/planner/entity",JSONObject().put("kind","action").put("version",version).put("data",edited))
                    dismiss()
                }catch(e:Exception){error=e.message.orEmpty()}finally{busy=false}
            }
        },model!=null&&!busy,JSONObject(original).optString("title"),group,error)
    }
}
