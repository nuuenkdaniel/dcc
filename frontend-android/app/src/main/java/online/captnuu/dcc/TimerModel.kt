package online.captnuu.dcc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FocusStep(val name:String,val minutes:Int)
data class TimerState(val focus:Int=25,val rest:Int=5,val steps:List<FocusStep> = emptyList(),val index:Int=0,val onBreak:Boolean=false,val remaining:Long=1500,val running:Boolean=false) {
 val label:String get()=if(onBreak)"Break" else steps.getOrNull(index)?.name?:"Focus"
}
class TimerModel(application:android.app.Application):androidx.lifecycle.AndroidViewModel(application) {
 private val mutable=MutableStateFlow(TimerState())
 val state=mutable.asStateFlow()
 private val operations=Channel<TimerStorage.()->TimerState>(Channel.UNLIMITED)
 private val error=MutableStateFlow<String?>(null)
 val notice=error.asStateFlow()
 init {
  // Serialize taps with refreshes so a delayed tick cannot overwrite a pause.
  viewModelScope.launch(Dispatchers.IO){
   val storage=TimerStorage(application)
   for(operation in operations){
    try{mutable.value=storage.operation()}
    catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){error.value="Couldn’t update the timer. Try again."}
   }
  }
  operations.trySend{val current=advance();schedule(current,load().second);current}
 }
 fun refreshDisplay(){operations.trySend{advance()}}
 fun toggle(){operations.trySend{
  val s=advance()
  val next=s.copy(running=!s.running)
  write(next,System.currentTimeMillis()+next.remaining*1000)
  error.value=null
  next
 }}
 private fun TimerStorage.restart(s:TimerState):TimerState{
  val next=s.copy(index=0,onBreak=false,running=false,remaining=(s.steps.firstOrNull()?.minutes?:s.focus)*60L)
  write(next,0)
  error.value=null
  return next
 }
 fun reset(){operations.trySend{restart(load().first)}}
 fun configure(focus:Int,rest:Int,steps:List<FocusStep>){
  operations.trySend{restart(TimerState(focus.coerceIn(1,180),rest.coerceIn(1,60),steps.take(20).map{it.copy(minutes=it.minutes.coerceIn(1,120))}))}
 }
}
fun nextPhase(s:TimerState):TimerState = when {
 s.onBreak -> s.copy(index=0,onBreak=false,running=false,remaining=(s.steps.firstOrNull()?.minutes?:s.focus)*60L)
 s.index+1<s.steps.size -> s.copy(index=s.index+1,remaining=s.steps[s.index+1].minutes*60L)
 else -> s.copy(onBreak=true,remaining=s.rest*60L)
}
