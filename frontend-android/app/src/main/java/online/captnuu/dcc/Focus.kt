package online.captnuu.dcc

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable internal fun FocusBody(timer:TimerState,alerts:TimerAlerts,settings:()->Unit,toggle:()->Unit,reset:()->Unit,
 edit:()->Unit,permissions:()->Unit,top:Dp=WindowInsets.statusBars.asPaddingValues().calculateTopPadding()){
 val c=LocalDccColors.current
 val minutes=timer.steps.sumOf{it.minutes}.takeIf{it>0}?:timer.focus
 val total=(if(timer.onBreak)timer.rest else timer.steps.getOrNull(timer.index)?.minutes?:timer.focus)*60f
 val fraction=remember{mutableFloatStateOf(0f)}
 LaunchedEffect(timer.running,timer.remaining,timer.index,timer.onBreak){
  fraction.floatValue=0f
  if(timer.running&&(coroutineContext[MotionDurationScale]?.scaleFactor?:1f)>0f){
   val first=withFrameNanos{it}
   while(fraction.floatValue<1f)withFrameNanos{fraction.floatValue=((it-first)/1_000_000_000f).coerceAtMost(1f)}
  }
 }
 fun left()=((timer.remaining-fraction.floatValue)/total).coerceIn(0f,1f)
 val accent=if(timer.onBreak)c.personal else c.ac
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=16.dp),horizontalAlignment=Alignment.CenterHorizontally){
  TabHeader("Focus","$minutes minutes",settings,statusInset=top)
  Box(Modifier.size(300.dp,280.dp),Alignment.Center){
   Canvas(Modifier.fillMaxSize()){
    val r=size.minDimension*.465f
    val stroke=Stroke(size.minDimension*14/300,cap=StrokeCap.Round)
    drawCircle(c.sf2,r,style=stroke)
    drawArc(accent,-90f,360f*left(),false,center-Offset(r,r),Size(r*2,r*2),style=stroke)
   }
   Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
    Text(when{timer.onBreak->"Break";timer.steps.isEmpty()->"Focus";else->"Step ${timer.index+1} of ${timer.steps.size}"},style=fig(15,600),color=c.mu)
    val time=String.format(Locale.US,"%02d:%02d",timer.remaining/60,timer.remaining%60)
    val size=minOf(72f,(if(time.length>5)66f else 83f)/LocalDensity.current.fontScale)
    Text(time,style=DccType.timer.copy(fontSize=size.sp,lineHeight=size.sp),color=c.ink,maxLines=1)
    if(timer.onBreak||timer.steps.isNotEmpty())Text(if(timer.onBreak)"Back to it after this" else timer.label,
     Modifier.widthIn(max=196.dp),style=fig(14),color=c.mu,maxLines=1,overflow=TextOverflow.Ellipsis)
   }
  }
  Spacer(Modifier.height(12.dp))
  Row(Modifier.widthIn(max=296.dp).fillMaxWidth(),Arrangement.spacedBy(16.dp),Alignment.CenterVertically){
   Box(Modifier.size(52.dp).dccPress(CircleShape,onClick=reset).background(c.sf2),Alignment.Center){Glyph(R.drawable.dcc_reset,22,c.ink,"Reset")}
   Box(Modifier.weight(1f).height(64.dp).dccPress(CircleShape,onClick=toggle).background(c.ac),Alignment.Center){
    Crossfade(timer.running,animationSpec=Motion.move(),label="Focus button"){running->
     Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
      Glyph(if(running)R.drawable.dcc_pause else R.drawable.dcc_play,20,c.onac)
      Text(if(running)"Pause" else "Start",style=fig(18,700),color=c.onac)
     }
    }
   }
   Box(Modifier.size(52.dp).dccPress(CircleShape,onClick=edit).background(c.sf2),Alignment.Center){Glyph(R.drawable.dcc_edit,22,c.ink,"Timer settings")}
  }
  if(timer.steps.isNotEmpty()){
   Spacer(Modifier.height(12.dp))
   Column(Modifier.fillMaxWidth().background(c.sf,RoundedCornerShape(20.dp)).padding(16.dp),Arrangement.spacedBy(8.dp)){
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
     timer.steps.forEachIndexed{i,step->
      Canvas(Modifier.weight(step.minutes.toFloat()).height(6.dp)){
       drawRoundRect(c.sf2,cornerRadius=CornerRadius(size.height/2))
       val progress=when{timer.onBreak||i<timer.index->1f;i==timer.index->1f-left();else->0f}
       drawRoundRect(c.ac,size=Size(size.width*progress,size.height),cornerRadius=CornerRadius(size.height/2))
      }
     }
    }
    timer.steps.forEachIndexed{i,step->
     val done=timer.onBreak||i<timer.index
     val now=!done&&i==timer.index
     Row(Modifier.heightIn(min=40.dp),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
      Text(step.name,Modifier.weight(1f),style=fig(15,if(now)600 else 400),color=if(done)c.mu else c.ink)
      if(done||now)Text(if(done)"Done" else "Now",color=if(done)c.mu else c.ac,style=fig(13,600))
      Text("${step.minutes} min",style=fig(14),color=c.mu)
     }
    }
   }
  }
  Spacer(Modifier.height(12.dp))
  Row(Modifier.fillMaxWidth().heightIn(min=48.dp).dccPress(CircleShape,onClick=permissions),Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
   Glyph(R.drawable.dcc_bell,20,c.mu)
   Text(when{!alerts.notifications->"Notifications are off";!alerts.precise->"Alerts may arrive late";else->"Timer permissions & alerts"},Modifier.weight(1f),style=fig(14),color=c.mu)
   Text(if(alerts.notifications&&alerts.precise)"Manage" else "Fix",style=fig(15,600),color=c.ac)
  }
 }
}

@Composable internal fun TimerSetup(timer:TimerState,close:()->Unit,dirty:(Boolean)->Unit,save:(Int,Int,List<FocusStep>)->Unit){
 val c=LocalDccColors.current
 val view=LocalView.current
 var focus by remember{mutableIntStateOf(timer.focus)}
 var rest by remember{mutableIntStateOf(timer.rest)}
 var steps by remember{mutableStateOf(timer.steps.mapIndexed{i,s->i to s})}
 var next by remember{mutableIntStateOf(steps.size)}
 var name by remember{mutableStateOf("")}
 var minutes by remember{mutableStateOf("15")}
 var dragging by remember{mutableStateOf<Int?>(null)}
 var delta by remember{mutableFloatStateOf(0f)}
 val rowPx=with(LocalDensity.current){52.dp.toPx()}
 fun move(i:Int,to:Int){
  if(i in steps.indices&&to in steps.indices&&to!=i)steps=steps.toMutableList().apply{add(to,removeAt(i))}
 }
 val items=steps.map{it.second}
 val changed=focus!=timer.focus||rest!=timer.rest||items!=timer.steps||name.isNotBlank()||minutes!="15"
 SideEffect{dirty(changed)}
 SheetBody("Set up your session",close){
  Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
   @Composable fun RowScope.duration(label:String,value:Int,max:Int,change:(Int)->Unit){
    Column(Modifier.weight(1f),Arrangement.spacedBy(6.dp)){
     Label(label)
     Row(Modifier.fillMaxWidth().heightIn(min=52.dp).background(c.sf2,RoundedCornerShape(14.dp)),Arrangement.SpaceBetween,Alignment.CenterVertically){
      Box(Modifier.size(44.dp).dccPress(CircleShape,value>1,label="Decrease $label"){change(value-1)},Alignment.Center){Text("−",style=fig(20),color=c.ink)}
      Text("$value min",Modifier.weight(1f),style=fig(14,600),color=c.ink,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
      Box(Modifier.size(44.dp).dccPress(CircleShape,value<max,label="Increase $label"){change(value+1)},Alignment.Center){Text("+",style=fig(20),color=c.ink)}
     }
    }
   }
   duration("Focus",focus,180){focus=it}
   duration("Break",rest,60){rest=it}
  }
  Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
   Label("Sequence (optional, drag to reorder)")
   val source=steps.indexOfFirst{it.first==dragging}
   val destination=source+(delta/rowPx).roundToInt()
   steps.forEachIndexed{i,(id,step)->key(id){
    // Animate absolute slots so that committing the new order cannot add
    // the drag distance a second time when the row changes its layout index.
    val slot=when{
     source<0 -> i
     i>source && i<=destination -> i-1
     i<source && i>=destination -> i+1
     else -> i
    }
    val shift=animateFloatAsState(if(dragging==id)i*rowPx+delta else slot*rowPx,
     if(dragging==id)snap() else Motion.settle(),label="Move timer")
    Row(Modifier.fillMaxWidth().height(48.dp).zIndex(if(dragging==id)1f else 0f).graphicsLayer{translationY=shift.value-i*rowPx}
     .background(if(dragging==id)c.sf2 else c.sf).semantics{
      customActions=buildList{
       if(i>0)add(CustomAccessibilityAction("Move up"){move(i,i-1);true})
       if(i<steps.lastIndex)add(CustomAccessibilityAction("Move down"){move(i,i+1);true})
      }
     },Arrangement.spacedBy(8.dp),Alignment.CenterVertically){
     Box(Modifier.size(44.dp).draggable(rememberDraggableState{dy->delta=(delta+dy).coerceIn(-i*rowPx,(steps.lastIndex-i)*rowPx)},Orientation.Vertical,
      onDragStarted={dragging=id;delta=0f;view.lightTick()},onDragStopped={
       move(i,i+(delta/rowPx).roundToInt());dragging=null;delta=0f;view.lightTick()
      }),Alignment.Center){Glyph(R.drawable.dcc_grip,20,c.mu,"Reorder ${step.name}")}
     Text(step.name,Modifier.weight(1f),style=fig(15,600),color=c.ink,maxLines=1,overflow=TextOverflow.Ellipsis)
     Text("${step.minutes} min",style=fig(14),color=c.mu)
     Box(Modifier.size(44.dp).dccPress(CircleShape){steps=steps.filterNot{it.first==id}},Alignment.Center){Glyph(R.drawable.dcc_x,18,c.mu,"Remove ${step.name}")}
    }
   }}
  }
  Row(Modifier.fillMaxWidth().background(c.sf2,RoundedCornerShape(14.dp)).padding(horizontal=10.dp),Arrangement.spacedBy(6.dp),Alignment.CenterVertically){
   BasicTextField(name,{name=it},Modifier.weight(1f).semantics{contentDescription="Mini timer name"},keyboardOptions=sentenceKeyboard,singleLine=true,textStyle=fig(15).copy(color=c.ink),
    decorationBox={inner->if(name.isEmpty())Text("Add a step",style=fig(15),color=c.mu);inner()})
   BasicTextField(minutes,{minutes=it.filter(Char::isDigit).take(3)},Modifier.width(36.dp).semantics{contentDescription="Minutes (1–120)"},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,textStyle=fig(15).copy(color=c.ink))
   Text("min",style=fig(14),color=c.mu)
   ActionButton("Add",primary=false,enabled=name.isNotBlank()&&minutes.toIntOrNull() in 1..120&&steps.size<20){
    steps=steps+(next++ to FocusStep(name.trim(),minutes.toInt()));name="";minutes="15"
   }
  }
  Text("Saving resets the current timer.",style=fig(13),color=c.mu)
  ActionButton("Save and reset",Modifier.fillMaxWidth(),enabled=name.isBlank()){save(focus,rest,items)}
 }
}
