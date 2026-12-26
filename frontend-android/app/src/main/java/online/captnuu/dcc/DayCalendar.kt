package online.captnuu.dcc

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun LocalDate.label(pattern:String) = format(DateTimeFormatter.ofPattern(pattern,Locale.ENGLISH))
internal fun DccColors.area(name:String) = when(name.trim().lowercase()) {
    "school" -> school
    "work" -> work
    "personal" -> personal
    "club" -> club
    else -> mu
}

internal data class Appointment(val id:String, val title:String, val start:String, val end:String, val calendar:String,
    val location:String="", val readOnly:Boolean=false, val saving:Boolean=false)

@Composable internal fun Segment(labels:List<String>, current:Int, tag:String?=null, select:(Int)->Unit) {
    val c = LocalDccColors.current
    val index = animateFloatAsState(current.toFloat(), Motion.move(),label="Selection")
    Box(Modifier.fillMaxWidth().height(44.dp).background(c.sf2,CircleShape).padding(4.dp)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(1f/labels.size)
            .graphicsLayer { translationX=size.width*index.value }.background(c.ac,CircleShape))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i,label ->
                val active = current==i
                val color by animateColorAsState(if(active)c.onac else c.mu,Motion.move(Motion.Fast),label="Selection text")
                Box(Modifier.weight(1f).fillMaxHeight().then(if(tag==null)Modifier else Modifier.testTag(tag+label.lowercase())).semantics { selected=active }.dccPress(CircleShape,role=Role.Tab){select(i)},Alignment.Center) {
                    val style=fig(14,if(active)700 else 600)
                    Text(label,Modifier.lineBox(style,14f),color,style=style)
                }
            }
        }
    }
}

@Composable internal fun <T:Comparable<T>> DateShift(value:T, body:@Composable (T)->Unit) {
    val pixels=with(androidx.compose.ui.platform.LocalDensity.current){Motion.DayShift.roundToPx()}
    AnimatedContent(value,transitionSpec={
        val sign=if(targetState>initialState)1 else -1
        val dx=pixels*sign
        (fadeIn(Motion.move())+slideInHorizontally(Motion.move()){dx} togetherWith
            fadeOut(Motion.leave())+slideOutHorizontally(Motion.leave()){-dx}).using(null)
    },label="Date"){body(it)}
}

@Composable internal fun CalendarGrid(day:LocalDate, month:Boolean, dots:Map<LocalDate,List<String>>, today:LocalDate=LocalDate.now(), select:(LocalDate)->Unit) {
    val c=LocalDccColors.current
    val first=if(month)day.withDayOfMonth(1) else day
    val start=first.minusDays(first.dayOfWeek.value-1L)
    val weeks=if(month)(first.dayOfWeek.value-1+first.lengthOfMonth()+6)/7 else 1
    val height=(if(month)50.dp else 64.dp)*androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    val gap=if(month)2.dp else 4.dp
    val radius=RoundedCornerShape(if(month)14.dp else 16.dp)
    val style=fig(12,600)
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        if(month)Row(Modifier.padding(bottom=0.2.dp)) { repeat(7){i->
            Box(Modifier.weight(1f),Alignment.Center) {Text("MTWTFSS"[i].toString(),Modifier.lineBox(style,12f),c.mu,style=style)}
        } }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width=(maxWidth-gap*6)/7
            val x=animateDpAsState((width+gap)*(day.dayOfWeek.value-1),Motion.move(),label="Day column")
            val y=animateDpAsState((height+gap)*((day.toEpochDay()-start.toEpochDay()).toInt()/7),Motion.move(),label="Day row")
            Box(Modifier.size(width,height).graphicsLayer { translationX=x.value.toPx();translationY=y.value.toPx() }.background(c.ac,radius))
            Column(verticalArrangement=Arrangement.spacedBy(gap)) {
                repeat(weeks){week->
                    Row(horizontalArrangement=Arrangement.spacedBy(gap)) {
                        repeat(7){i->
                            val date=start.plusDays(week*7L+i)
                            val active=date==day
                            Column(Modifier.weight(1f).height(height)
                                .then(if(date==today&&!active)Modifier.border(1.5.dp,c.ac,radius) else Modifier)
                                .semantics { selected=active;contentDescription=(if(date==today)"Today, " else "")+date.label("MMMM d") }
                                .dccPress(radius){select(date)},Arrangement.spacedBy(4.dp,Alignment.CenterVertically),Alignment.CenterHorizontally) {
                                if(!month)Text("MTWTFSS"[i].toString(),Modifier.lineBox(style,12f),if(active)c.onac else c.mu,style=style)
                                val number=if(month)fig(16,600,true,16f) else fig(17,700,true,17f)
                                Text(date.dayOfMonth.toString(),Modifier.lineBox(number,if(month)13f else 14f),if(active)c.onac else if(date.month!=day.month&&month)c.mu else c.ink,style=number)
                                Row(Modifier.height(4.dp),Arrangement.spacedBy(3.dp)) {
                                    dots[date].orEmpty().take(3).forEach { Box(Modifier.size(4.dp).background(if(active)c.onac else c.area(it),CircleShape)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun Schedule(title:String, events:List<Appointment>, month:Boolean, create:(()->Unit)?,
    open:(Appointment)->Unit, prepare:(Appointment)->Unit, covered:Boolean=true) {
    val c=LocalDccColors.current
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f).lineBox(fig(17,700),17f),c.ink,style=fig(17,700))
            if(create!=null) Row(Modifier.height(44.dp).dccPress(CircleShape,label="New event",onClick=create).padding(horizontal=8.dp),
                Arrangement.spacedBy(6.dp),Alignment.CenterVertically) {
                Glyph(R.drawable.dcc_plus,18,c.ac)
                Text("Event",Modifier.lineBox(fig(14,700),14f),c.ac,style=fig(14,700))
            }
        }
        if(events.isEmpty())Text(if(covered)"Nothing scheduled." else "Not saved on this phone.",Modifier.lineBox(fig(15),15f),c.mu,style=fig(15))
        events.forEach { event -> key(event.id) {
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp),Arrangement.spacedBy(12.dp),Alignment.CenterVertically) {
                Row(Modifier.weight(1f).dccPress(RoundedCornerShape(12.dp)){open(event)},Arrangement.spacedBy(12.dp),Alignment.CenterVertically) {
                    Column(Modifier.width(76.dp*androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f))) {
                        val time=fig(14,700,true,18.2f)
                        Text(event.start,Modifier.lineBox(time,13f),c.ink,style=time)
                        val until=fig(13,400,true,16.9f)
                        if(event.end.isNotBlank())Text("to ${event.end}",Modifier.lineBox(until,11.5f),c.mu,style=until,softWrap=false)
                    }
                    Box(Modifier.size(4.dp,36.dp).background(c.area(event.calendar),CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(event.title,Modifier.lineBox(fig(15,600),15f),c.ink,style=fig(15,600),maxLines=1,overflow=TextOverflow.Ellipsis)
                        val details=listOfNotNull(event.location,event.calendar,"Read-only".takeIf{event.readOnly},"Saving…".takeIf{event.saving}).filter{it.isNotBlank()}
                        if(details.isNotEmpty())Text(details.joinToString(" · "),Modifier.lineBox(fig(13),13f),c.mu,style=fig(13),maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
                if(!month && event.calendar.equals("school",true))Box(Modifier.height(44.dp).dccPress(CircleShape,!event.saving){prepare(event)}
                    .background(c.acs).padding(horizontal=14.dp),Alignment.Center) {
                    Text("Prepare",Modifier.lineBox(fig(14,600),14f),c.ink,style=fig(14,600))
                }
            }
        } }
    }
}
